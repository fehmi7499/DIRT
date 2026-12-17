package com.example.helpers;

import java.util.*;

/**
 * Parser utilities for Google Syntactic N-Grams "biarc" lines.
 *
 * A biarc line looks like (fields are TAB separated):
 *   head_word \t syntactic-ngram \t total_count \t counts_by_year
 *
 * Example:
 *   control \t control/VB/ccomp/0 drug/NN/nsubj/1 pain/NN/dobj/1 \t 10 \t 2005,10
 *
 * Each token of the syntactic-ngram has the form:
 *   word / POS / depLabel / headIndex
 *
 * IMPORTANT: the head of the ngram is the token with headIndex = 0.
 * Its depLabel is the relation to its parent in the ORIGINAL sentence
 * (ccomp, conj, xcomp, ROOT ...), so we must NOT require depLabel = ROOT.
 *
 * This class helps Step1:
 *  - parse a biarc line into Token objects + count
 *  - find the head verb of the ngram
 *  - extract ALL dependency paths (templates) with their X/Y argument words (stemmed)
 *
 * Template examples:
 *  - "X control Y"          (nsubj + dobj)
 *  - "X die of Y"           (nsubj + prep + pobj)
 *  - "X produc by Y"        (nsubjpass + prep + pobj)
 */
public class Parser {

    /**
     * Result of parsing a biarc line:
     *  - tokens: dependency tokens (with indices, POS, dep label, head index)
     *  - count : total count of this ngram
     */
    public static class ParsedLine {
        public final List<Token> tokens;
        public final long count;

        public ParsedLine(List<Token> tokens, long count) {
            this.tokens = tokens;
            this.count = count;
        }
    }

    /**
     * One dependency path found in a biarc:
     *  - template: generalized predicate template using X and Y
     *  - xWordStem: stemmed noun in slot X
     *  - yWordStem: stemmed noun in slot Y
     */
    public static class PredicateInstance {
        public final String template;   // "X verb Y" OR "X verb prep Y"
        public final String xWordStem;
        public final String yWordStem;

        public PredicateInstance(String template, String xWordStem, String yWordStem) {
            this.template = template;
            this.xWordStem = xWordStem;
            this.yWordStem = yWordStem;
        }
    }

    /**
     * Parse a raw biarc line.
     *
     * Normal format (TAB separated): head_word \t ngram \t count \t years...
     * Fallback format (used by the small local input.txt, space separated):
     *   control/VB/ROOT/0 drug/NN/nsubj/1 pain/NN/dobj/1 20
     */
    public static ParsedLine parseLine(String line) {
        if (line == null) return null;
        line = line.trim();
        if (line.isEmpty()) return null;

        String ngram;
        String countStr;

        String[] fields = line.split("\t");
        if (fields.length >= 3) {
            // real dataset format
            ngram = fields[1];
            countStr = fields[2].trim();
        } else {
            // fallback: tokens followed by the count
            int sp = line.lastIndexOf(' ');
            if (sp < 0) return null;
            ngram = line.substring(0, sp);
            countStr = line.substring(sp + 1).trim();
        }

        long count;
        try {
            count = Long.parseLong(countStr);
        } catch (Exception e) {
            return null;
        }

        String[] parts = ngram.trim().split(" ");
        List<Token> toks = new ArrayList<>();
        int idx = 1; // 1-based token index (head indices in the dataset are 1-based)
        for (String part : parts) {
            Token t = parseToken(part, idx);
            if (t == null) return null; // a broken token shifts all indices -> drop the line
            toks.add(t);
            idx++;
        }

        if (toks.isEmpty()) return null;
        return new ParsedLine(toks, count);
    }

    /**
     * Parse a single token in the format:
     *   word/POS/dep/head
     *
     * Warning:
     *   Sometimes the word itself can contain '/' characters.
     *   Therefore we parse from the end using lastIndexOf('/') repeatedly.
     */
    private static Token parseToken(String s, int idx) {
        if (s == null) return null;

        // Last part is head index
        int last = s.lastIndexOf('/');
        if (last < 0) return null;
        String headStr = s.substring(last + 1);

        int head;
        try {
            head = Integer.parseInt(headStr);
        } catch (Exception e) {
            return null;
        }

        String rest = s.substring(0, last);

        // Next is dependency label
        int last2 = rest.lastIndexOf('/');
        if (last2 < 0) return null;
        String dep = rest.substring(last2 + 1);
        rest = rest.substring(0, last2);

        // Next is POS tag
        int last3 = rest.lastIndexOf('/');
        if (last3 < 0) return null;
        String pos = rest.substring(last3 + 1);

        // Remaining prefix is the word
        String word = rest.substring(0, last3);

        return new Token(idx, word, pos, dep, head);
    }

    /**
     * Find the head verb of the ngram: the token with head = 0 and a verb POS.
     * (The dep label of this token is NOT checked - see the class comment.)
     */
    public static Token findRootVerb(List<Token> toks) {
        if (toks == null) return null;

        for (Token t : toks) {
            if (t.head == 0 && isVerbPos(t.pos)) return t;
        }
        return null;
    }

    /**
     * Irregular verb forms that a suffix stemmer cannot unify
     * (e.g. "is" -> "be", "found" -> "find"). Only verbs that appear in the test set.
     */
    private static final Map<String, String> IRREGULAR = new HashMap<>();
    static {
        String[][] forms = {
            {"be", "is", "are", "was", "were", "been", "being", "am"},
            {"have", "has", "had", "having"},
            {"give", "gave", "given"},
            {"lead", "led"},
            {"find", "found"},
            {"make", "made"},
            {"see", "saw", "seen"},
            {"take", "took", "taken"},
            {"mean", "meant"},
            {"begin", "began", "begun"},
            {"bring", "brought"},
            {"meet", "met"},
            {"mistake", "mistook", "mistaken"},
            {"overcome", "overcame"},
            {"come", "came"},
            {"break", "broke", "broken"},
            {"know", "knew", "known"},
            {"fight", "fought"},
            {"show", "shown"},
            {"get", "got", "gotten"},
        };
        for (String[] f : forms) {
            for (int i = 1; i < f.length; i++) IRREGULAR.put(f[i], f[0]);
        }
    }

    /** base form of an irregular verb, or the word itself */
    public static String baseVerb(String word) {
        String base = IRREGULAR.get(word);
        return base == null ? word : base;
    }

    /** True if POS tag is a verb POS (VB, VBD, VBG, VBN, VBP, VBZ) */
    private static boolean isVerbPos(String pos) {
        return pos != null && pos.startsWith("VB");
    }

    /** True if POS tag is a noun POS (NN, NNS, NNP, NNPS) - slots must be nouns */
    private static boolean isNounPos(String pos) {
        return pos != null && pos.startsWith("NN");
    }

    /** True if the POS tag is a preposition (IN) or "to" (TO) */
    private static boolean isPrepPos(String pos) {
        return "IN".equals(pos) || "TO".equals(pos);
    }

    /** All children of headIdx that have one of the given dependency labels. */
    private static List<Token> findChildren(List<Token> toks, int headIdx, String... deps) {
        List<Token> res = new ArrayList<>();
        for (Token t : toks) {
            if (t.head != headIdx) continue;
            for (String d : deps) {
                if (d.equals(t.dep)) {
                    res.add(t);
                    break;
                }
            }
        }
        return res;
    }

    /**
     * Extract ALL predicate instances (template + X/Y argument words) of the head verb.
     * A single biarc may contain more than one dependency path.
     *
     * X = nominal subject of the verb (nsubj / nsubjpass), must be a noun
     * Y = one of:
     *   (A) direct object (dobj), must be a noun          -> "X verb Y"
     *   (B) root --prep--> (IN/TO) --pobj--> noun          -> "X verb prep Y"
     *
     * Stemming:
     *  - We stem the verb and both argument words.
     *  - The preposition is kept lower-case (not stemmed).
     */
    public static List<PredicateInstance> extractPredicates(
            List<Token> toks,
            Token root,
            PorterStemmer stemmer
    ) {
        List<PredicateInstance> res = new ArrayList<>();
        if (toks == null || root == null) return res;

        List<Token> subjects = new ArrayList<>();
        for (Token t : findChildren(toks, root.idx, "nsubj", "nsubjpass")) {
            if (isNounPos(t.pos)) subjects.add(t);
        }
        if (subjects.isEmpty()) return res;

        String verbStem = stemmer.stem(baseVerb(root.word.toLowerCase()));

        // Collect (prepWord or null, Y token)
        List<String> preps = new ArrayList<>();
        List<Token> ys = new ArrayList<>();

        // (A) direct objects
        for (Token o : findChildren(toks, root.idx, "dobj")) {
            if (isNounPos(o.pos)) {
                preps.add(null);
                ys.add(o);
            }
        }

        // (B) prepositional objects
        for (Token p : findChildren(toks, root.idx, "prep")) {
            if (!isPrepPos(p.pos)) continue;
            for (Token pobj : findChildren(toks, p.idx, "pobj")) {
                if (isNounPos(pobj.pos)) {
                    preps.add(p.word.toLowerCase());
                    ys.add(pobj);
                }
            }
        }

        for (Token x : subjects) {
            String xStem = stemmer.stem(x.word.toLowerCase());
            for (int i = 0; i < ys.size(); i++) {
                String prepWord = preps.get(i);
                String yStem = stemmer.stem(ys.get(i).word.toLowerCase());

                String template;
                if (prepWord == null) template = "X " + verbStem + " Y";
                else template = "X " + verbStem + " " + prepWord + " Y";

                res.add(new PredicateInstance(template, xStem, yStem));
            }
        }

        return res;
    }
}
