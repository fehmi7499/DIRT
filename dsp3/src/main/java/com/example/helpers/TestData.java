package com.example.helpers;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.hadoop.fs.Path;

/**
 * Loads the test set (positive-preds.txt / negative-preds.txt).
 *
 * A test line looks like:
 *   X differ from Y \t Y resemble X
 *
 * Every predicate is normalized to the canonical form "X <verbStem> ... Y"
 * (the same form Step1 produces). A template written as "Y ... X" is
 * REVERSED: its X slot is the canonical Y slot and vice versa.
 *
 * Pair types (paper, section 3.3 - slots must be matched correctly):
 *   S (straight): both templates have the same orientation
 *                 -> compare X with X and Y with Y
 *   C (cross)   : exactly one template is reversed
 *                 -> compare X of one with Y of the other
 */
public class TestData {

    public static final String SEP = "\t";

    public static final String STRAIGHT = "S";
    public static final String CROSS = "C";

    /** One normalized predicate of a test line. */
    public static class Pred {
        public final String canon;     // "X verb ... Y"
        public final boolean reversed; // true if it was written "Y verb ... X"
        public Pred(String canon, boolean reversed) {
            this.canon = canon;
            this.reversed = reversed;
        }
        /** how it is printed in the output (keeps the original direction) */
        public String display() {
            if (!reversed) return canon;
            return "Y" + canon.substring(1, canon.length() - 1) + "X";
        }
    }

    public static class PairInfo {
        public final String p1;      // display form (original direction)
        public final String p2;
        public final String pairKey; // a \t b \t S|C   (a <= b, canonical forms)
        public final int label;      // 1 positive, 0 negative
        public PairInfo(String p1, String p2, String pairKey, int label) {
            this.p1 = p1;
            this.p2 = p2;
            this.pairKey = pairKey;
            this.label = label;
        }
    }

    public static class PairParsed {
        public final Pred p1, p2;
        public PairParsed(Pred p1, Pred p2) { this.p1 = p1; this.p2 = p2; }
    }

    /** key for a pair of canonical predicates + pair type (order independent) */
    public static String pairKey(String a, String b, String type) {
        if (a.compareTo(b) <= 0) return a + SEP + b + SEP + type;
        return b + SEP + a + SEP + type;
    }

    public static String pairKey(PairParsed pp) {
        String type = (pp.p1.reversed == pp.p2.reversed) ? STRAIGHT : CROSS;
        return pairKey(pp.p1.canon, pp.p2.canon, type);
    }

    /**
     * Auxiliary verbs are filtered by their dependency label: when "is", "has",
     * "will"... act as auxiliaries the parser attaches them with aux / auxpass / cop.
     * We keep "be" / "have" when they are the main verb, because the test set
     * contains such templates (e.g. "X be in Y", "X have Y").
     */
    public static boolean isAuxiliary(Token verb) {
        if (verb == null) return false;
        return "aux".equals(verb.dep) || "auxpass".equals(verb.dep) || "cop".equals(verb.dep);
    }

    /** All canonical predicates of the test set */
    public static Set<String> loadTestPredicates(URI[] cacheFiles, PorterStemmer stemmer) throws IOException {
        Set<String> preds = new HashSet<>();
        if (cacheFiles == null) return preds;

        for (URI uri : cacheFiles) {
            int label = labelFromUri(uri);
            if (label == -1) continue;

            try (BufferedReader br = openCached(uri)) {
                String line;
                while ((line = br.readLine()) != null) {
                    PairParsed pp = parsePairLine(line, stemmer);
                    if (pp == null) continue;
                    preds.add(pp.p1.canon);
                    preds.add(pp.p2.canon);
                }
            }
        }
        return preds;
    }

    /** All pair keys of the test set (used by Step4 to decide what to emit) */
    public static Set<String> loadPairKeys(URI[] cacheFiles, PorterStemmer stemmer) throws IOException {
        return loadPairsWithDuplicates(cacheFiles, stemmer).keySet();
    }

    /**
     * All test lines grouped by pairKey.
     * Keeps duplicates and the original direction for printing.
     */
    public static Map<String, List<PairInfo>> loadPairsWithDuplicates(URI[] cacheFiles, PorterStemmer stemmer) throws IOException {
        Map<String, List<PairInfo>> map = new HashMap<>();
        if (cacheFiles == null) return map;

        for (URI uri : cacheFiles) {
            int label = labelFromUri(uri);
            if (label == -1) continue;

            try (BufferedReader br = openCached(uri)) {
                String line;
                while ((line = br.readLine()) != null) {
                    PairParsed pp = parsePairLine(line, stemmer);
                    if (pp == null) continue;

                    String key = pairKey(pp);
                    map.computeIfAbsent(key, k -> new ArrayList<>())
                       .add(new PairInfo(pp.p1.display(), pp.p2.display(), key, label));
                }
            }
        }
        return map;
    }

    /** Parse "pred1 \t pred2" (tab separated test line) */
    public static PairParsed parsePairLine(String line, PorterStemmer stemmer) {
        if (line == null) return null;
        line = line.replace("\r", "").trim();
        if (line.isEmpty()) return null;

        String[] f = line.split("\t");
        if (f.length < 2) return null;

        Pred p1 = normalizePredicate(f[0], stemmer);
        Pred p2 = normalizePredicate(f[1], stemmer);
        if (p1 == null || p2 == null) return null;
        return new PairParsed(p1, p2);
    }

    /**
     * "X verb (...) Y"  -> canon "X verbStem (...) Y", reversed = false
     * "Y verb (...) X"  -> canon "X verbStem (...) Y", reversed = true
     */
    public static Pred normalizePredicate(String pred, PorterStemmer stemmer) {
        pred = pred.trim().replaceAll("\\s+", " ");
        String[] t = pred.split(" ");
        if (t.length < 3) return null;

        String first = t[0];
        String last = t[t.length - 1];

        boolean reversed;
        if (first.equals("X") && last.equals("Y")) reversed = false;
        else if (first.equals("Y") && last.equals("X")) reversed = true;
        else return null;

        StringBuilder sb = new StringBuilder();
        sb.append("X ");

        // stem verb (token[1])
        sb.append(stemmer.stem(t[1].toLowerCase()));

        // remaining tokens (prepositions)
        for (int i = 2; i < t.length - 1; i++) {
            sb.append(" ").append(t[i].toLowerCase());
        }
        sb.append(" Y");

        return new Pred(sb.toString(), reversed);
    }

    /** Determine label from cache URI name */
    private static int labelFromUri(URI uri) {
        String name = new Path(uri.getPath()).getName();
        if (uri.getFragment() != null) name = uri.getFragment();

        String low = name.toLowerCase();
        if (low.contains("positive")) return 1;
        if (low.contains("negative")) return 0;
        return -1;
    }

    /**
     * In DistributedCache, files appear locally with their fragment name if you used:
     * job.addCacheFile(new URI(path + "#positive.txt"));
     */
    private static BufferedReader openCached(URI uri) throws IOException {
        if (uri.getFragment() != null) {
            return new BufferedReader(new FileReader(uri.getFragment()));
        }
        return new BufferedReader(new FileReader(new File(uri.getPath())));
    }
}
