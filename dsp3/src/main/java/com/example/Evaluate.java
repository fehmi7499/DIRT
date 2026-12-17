package com.example;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.*;

/**
 * Evaluate: local tool (no Hadoop) for the analysis report.
 *
 * Reads the final output of the pipeline (step5_final) for the small and the large run:
 *   pred1 \t pred2 \t similarity \t label
 *
 * Writes to outDir:
 *   pr_small.csv / pr_large.csv   - threshold, precision, recall, f1
 *   pr_small.svg / pr_large.svg   - Precision-Recall curve
 *   results.md                    - best threshold + F1 per size, and 5 examples of
 *                                   TP / FP / TN / FN with the small and large scores
 *
 * Decision rule: a pair is predicted "entails" if similarity >= t.
 * Only thresholds t > 0 are used: a score of 0 means "no shared evidence",
 * so it is always predicted negative.
 *
 * Choosing t: the test set is ~96% positive, so the best F1 of the positive class
 * is (almost) always reached by predicting everything positive. We therefore choose
 * t by the best macro-F1 (average of the F1 of the positive and of the negative class),
 * and report the F1 of the positive class at that t. The max-F1 threshold is reported too.
 *
 * Usage:
 *   java -cp dsp2-1.0.0.jar com.example.Evaluate <smallScoreFile> <largeScoreFile> <outDir>
 */
public class Evaluate {

    static class Item {
        final String p1, p2;
        final double score;
        final int label;
        Item(String p1, String p2, double score, int label) {
            this.p1 = p1; this.p2 = p2; this.score = score; this.label = label;
        }
        String key() { return p1 + "\t" + p2; }
    }

    static class Point {
        final double t, precision, recall, f1, f1Neg, macroF1;
        final int tp, fp, tn, fn;
        Point(double t, int tp, int fp, int tn, int fn) {
            this.t = t; this.tp = tp; this.fp = fp; this.tn = tn; this.fn = fn;
            this.precision = (tp + fp) == 0 ? 1.0 : (double) tp / (tp + fp);
            this.recall = (tp + fn) == 0 ? 0.0 : (double) tp / (tp + fn);
            this.f1 = (precision + recall) == 0 ? 0.0 : 2 * precision * recall / (precision + recall);
            // F1 of the negative class
            double pN = (tn + fn) == 0 ? 1.0 : (double) tn / (tn + fn);
            double rN = (tn + fp) == 0 ? 0.0 : (double) tn / (tn + fp);
            this.f1Neg = (pN + rN) == 0 ? 0.0 : 2 * pN * rN / (pN + rN);
            this.macroF1 = (f1 + f1Neg) / 2;
        }
    }

    static List<Item> load(String file) throws IOException {
        List<Item> items = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] f = line.replace("\r", "").split("\t");
                if (f.length < 4) continue;
                try {
                    items.add(new Item(f[0], f[1], Double.parseDouble(f[2]), Integer.parseInt(f[3].trim())));
                } catch (Exception ignored) {}
            }
        }
        return items;
    }

    static Point evalAt(List<Item> items, double t) {
        int tp = 0, fp = 0, tn = 0, fn = 0;
        for (Item it : items) {
            boolean pred = it.score > 0 && it.score >= t;
            if (pred && it.label == 1) tp++;
            else if (pred) fp++;
            else if (it.label == 1) fn++;
            else tn++;
        }
        return new Point(t, tp, fp, tn, fn);
    }

    /** one point for every distinct positive score, from high threshold to low */
    static List<Point> prCurve(List<Item> items) {
        TreeSet<Double> ts = new TreeSet<>(Collections.reverseOrder());
        for (Item it : items) if (it.score > 0) ts.add(it.score);

        List<Point> pts = new ArrayList<>();
        for (double t : ts) pts.add(evalAt(items, t));
        return pts;
    }

    static Point bestF1(List<Point> pts) {
        Point best = null;
        for (Point p : pts) if (best == null || p.f1 > best.f1) best = p;
        return best;
    }

    static Point bestMacro(List<Point> pts) {
        Point best = null;
        for (Point p : pts) if (best == null || p.macroF1 > best.macroF1) best = p;
        return best;
    }

    static void writeCsv(List<Point> pts, File f) throws IOException {
        try (PrintWriter pw = new PrintWriter(f, "UTF-8")) {
            pw.println("threshold,precision,recall,f1,macro_f1");
            for (Point p : pts) pw.println(p.t + "," + p.precision + "," + p.recall + "," + p.f1 + "," + p.macroF1);
        }
    }

    static void writeSvg(List<Point> pts, String title, File f) throws IOException {
        int w = 500, h = 380, left = 60, right = 480, top = 30, bottom = 330;
        try (PrintWriter pw = new PrintWriter(f, "UTF-8")) {
            pw.println("<svg xmlns='http://www.w3.org/2000/svg' width='" + w + "' height='" + h + "'>");
            pw.println("<rect width='100%' height='100%' fill='white'/>");
            for (int i = 0; i <= 4; i++) {
                double v = i / 4.0;
                double y = bottom - v * (bottom - top);
                double x = left + v * (right - left);
                pw.println("<line x1='" + left + "' y1='" + y + "' x2='" + right + "' y2='" + y + "' stroke='#ddd'/>");
                pw.println("<line x1='" + x + "' y1='" + top + "' x2='" + x + "' y2='" + bottom + "' stroke='#ddd'/>");
                pw.println("<text x='" + (left - 8) + "' y='" + (y + 4) + "' font-size='10' text-anchor='end'>" + v + "</text>");
                pw.println("<text x='" + x + "' y='" + (bottom + 15) + "' font-size='10' text-anchor='middle'>" + v + "</text>");
            }
            pw.println("<line x1='" + left + "' y1='" + bottom + "' x2='" + left + "' y2='" + top + "' stroke='#333'/>");
            pw.println("<line x1='" + left + "' y1='" + bottom + "' x2='" + right + "' y2='" + bottom + "' stroke='#333'/>");
            pw.println("<text x='" + (w / 2) + "' y='" + (h - 8) + "' font-size='12' text-anchor='middle'>Recall</text>");
            pw.println("<text x='15' y='" + (h / 2) + "' font-size='12' text-anchor='middle' transform='rotate(-90 15 " + (h / 2) + ")'>Precision</text>");
            pw.println("<text x='" + (w / 2) + "' y='18' font-size='13' text-anchor='middle'>" + title + "</text>");

            StringBuilder poly = new StringBuilder();
            for (Point p : pts) {
                double x = left + p.recall * (right - left);
                double y = bottom - p.precision * (bottom - top);
                poly.append(String.format(Locale.US, "%.1f,%.1f ", x, y));
            }
            pw.println("<polyline points='" + poly.toString().trim() + "' fill='none' stroke='#1f77b4' stroke-width='2'/>");
            pw.println("</svg>");
        }
    }

    static String category(Item it, double t) {
        boolean pred = it.score > 0 && it.score >= t;
        if (pred) return it.label == 1 ? "TP" : "FP";
        return it.label == 1 ? "FN" : "TN";
    }

    static String fmt(double d) { return String.format(Locale.US, "%.4f", d); }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("Usage: Evaluate <smallScoreFile> <largeScoreFile> <outDir>");
            System.exit(1);
        }

        List<Item> small = load(args[0]);
        List<Item> large = load(args[1]);
        File outDir = new File(args[2]);
        outDir.mkdirs();

        Map<String, Double> smallByKey = new HashMap<>();
        Map<String, Double> largeByKey = new HashMap<>();
        for (Item it : small) smallByKey.put(it.key(), it.score);
        for (Item it : large) largeByKey.put(it.key(), it.score);

        StringBuilder md = new StringBuilder();

        String[] names = {"small", "large"};
        List<List<Item>> runs = Arrays.asList(small, large);

        for (int r = 0; r < 2; r++) {
            List<Item> items = runs.get(r);
            List<Point> pts = prCurve(items);
            writeCsv(pts, new File(outDir, "pr_" + names[r] + ".csv"));
            writeSvg(pts, "Precision-Recall (" + names[r] + ")", new File(outDir, "pr_" + names[r] + ".svg"));

            int nonZero = 0;
            for (Item it : items) if (it.score > 0) nonZero++;

            md.append("## ").append(names[r]).append(" input\n\n");
            md.append("- pairs: ").append(items.size()).append(", with similarity > 0: ").append(nonZero).append("\n");

            Point b = bestMacro(pts);
            if (b == null) {
                md.append("- no positive scores - F1 cannot be computed\n\n");
                continue;
            }
            md.append("- chosen threshold (best macro-F1): ").append(fmt(b.t)).append("\n");
            md.append("- precision: ").append(fmt(b.precision))
              .append(", recall: ").append(fmt(b.recall))
              .append(", **F1: ").append(fmt(b.f1)).append("**")
              .append(", F1(negative): ").append(fmt(b.f1Neg))
              .append(", macro-F1: ").append(fmt(b.macroF1)).append("\n");
            md.append("- TP=").append(b.tp).append(", FP=").append(b.fp)
              .append(", TN=").append(b.tn).append(", FN=").append(b.fn).append("\n");
            Point m = bestF1(pts);
            md.append("- for comparison, max F1 threshold: ").append(fmt(m.t))
              .append(" -> P=").append(fmt(m.precision)).append(", R=").append(fmt(m.recall))
              .append(", F1=").append(fmt(m.f1))
              .append(" (TP=").append(m.tp).append(", FP=").append(m.fp)
              .append(", TN=").append(m.tn).append(", FN=").append(m.fn).append(")\n\n");

            // error analysis: 5 examples per category, sorted by score (highest first)
            List<Item> sorted = new ArrayList<>(items);
            sorted.sort((x, y) -> Double.compare(y.score, x.score));
            for (String cat : new String[]{"TP", "FP", "TN", "FN"}) {
                md.append("**").append(cat).append("** (score small | score large)\n\n");
                int cnt = 0;
                Set<String> seen = new HashSet<>();
                for (Item it : sorted) {
                    if (!category(it, b.t).equals(cat)) continue;
                    if (!seen.add(it.key())) continue;
                    md.append("- `").append(it.p1).append("` vs `").append(it.p2).append("` | ")
                      .append(fmt(smallByKey.getOrDefault(it.key(), 0.0))).append(" | ")
                      .append(fmt(largeByKey.getOrDefault(it.key(), 0.0))).append("\n");
                    if (++cnt == 5) break;
                }
                if (cnt == 0) md.append("- (none)\n");
                md.append("\n");
            }
        }

        try (PrintWriter pw = new PrintWriter(new File(outDir, "results.md"), "UTF-8")) {
            pw.print(md);
        }
        System.out.print(md);
    }
}
