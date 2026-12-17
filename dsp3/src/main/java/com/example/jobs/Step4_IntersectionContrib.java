package com.example.jobs;

import com.example.helpers.PorterStemmer;
import com.example.helpers.TestData;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;

import org.apache.hadoop.io.DoubleWritable;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;

import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;

import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.input.TextInputFormat;

import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.mapreduce.lib.output.SequenceFileOutputFormat;

import java.io.IOException;
import java.net.URI;
import java.util.*;

/**
 * Step4: IntersectionContrib
 *
 * Input (TEXT): MI lines from Step2_ComputeMI output:
 *   pred \t slot \t word \t mi
 *
 * Mapper: keeps only test predicates and positive MI, groups by the WORD:
 *   key   = word
 *   value = pred \t slot \t mi
 *
 * Reducer: for every two (pred,slot) entries that share the same word and form
 *          a test pair, emits the numerator contribution mi1 + mi2 of ONE slot
 *          similarity (paper, eq. 2):
 *   - straight pair (S): (a,X)&(b,X) -> component X,  (a,Y)&(b,Y) -> component Y
 *   - cross pair    (C): (a,X)&(b,Y) -> component X,  (a,Y)&(b,X) -> component Y
 *   (component = the slot of the first predicate a, where a <= b)
 *
 * Output (SequenceFile):
 *   key: a \t b \t S|C \t component
 *   value: contrib (DoubleWritable)
 */
public class Step4_IntersectionContrib {

    /** Mapper: reads TEXT lines from MI output */
    public static class ContribMapper extends Mapper<LongWritable, Text, Text, Text> {
        private final Text outKey = new Text();
        private final Text outVal = new Text();

        private final PorterStemmer stemmer = new PorterStemmer();
        private Set<String> testPreds;

        @Override
        protected void setup(Context ctx) throws IOException {
            URI[] files = ctx.getCacheFiles();
            testPreds = TestData.loadTestPredicates(files, stemmer);
        }

        private static String lastNonEmpty(String[] arr) {
            for (int i = arr.length - 1; i >= 0; i--) {
                String s = arr[i];
                if (s != null) {
                    s = s.trim();
                    if (!s.isEmpty()) return s;
                }
            }
            return null;
        }

        @Override
        protected void map(LongWritable key, Text value, Context ctx) throws IOException, InterruptedException {
            String line = value.toString();
            if (line == null) return;

            // tolerate CRLF
            if (line.indexOf('\r') >= 0) line = line.replace("\r", "");

            // skip empty lines
            if (line.trim().isEmpty()) return;

            // pred \t slot \t word \t mi  (may have trailing tabs)
            String[] parts = line.split("\t", -1);
            if (parts.length < 4) return;

            String pred = parts[0].trim();
            String slot = parts[1].trim();
            String word = parts[2].trim();

            if (pred.isEmpty() || slot.isEmpty() || word.isEmpty()) return;

            // only test predicates can be part of a test pair
            if (!testPreds.contains(pred)) return;

            String miStr = lastNonEmpty(parts);
            if (miStr == null) return;

            double mi;
            try { mi = Double.parseDouble(miStr); }
            catch (Exception e) { return; }

            // T(p,s) = words with positive MI
            if (mi <= 0) return;

            // group by the word only, so X of one predicate can meet Y of another
            outKey.set(word);
            outVal.set(pred + "\t" + slot + "\t" + mi);
            ctx.write(outKey, outVal);
        }
    }

    public static class ContribReducer extends Reducer<Text, Text, Text, DoubleWritable> {
        private final DoubleWritable outVal = new DoubleWritable();
        private final Text outKey = new Text();

        private final PorterStemmer stemmer = new PorterStemmer();
        private Set<String> allowedPairs;

        @Override
        protected void setup(Context ctx) throws IOException {
            URI[] cache = ctx.getCacheFiles();
            allowedPairs = TestData.loadPairKeys(cache, stemmer);
        }

        private void emit(Context ctx, String key, String component, double contrib)
                throws IOException, InterruptedException {
            outKey.set(key + "\t" + component);
            outVal.set(contrib);
            ctx.write(outKey, outVal);
        }

        @Override
        protected void reduce(Text wordKey, Iterable<Text> vals, Context ctx)
                throws IOException, InterruptedException {

            List<String> preds = new ArrayList<>();
            List<String> slots = new ArrayList<>();
            List<Double> mis = new ArrayList<>();

            for (Text t : vals) {
                String[] p = t.toString().split("\t", -1);
                if (p.length != 3) continue;

                double mi;
                try { mi = Double.parseDouble(p[2]); }
                catch (Exception e) { continue; }

                preds.add(p[0]);
                slots.add(p[1]);
                mis.add(mi);
            }

            int n = preds.size();
            if (n < 2) return;

            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    // order the two entries so that predicate a <= predicate b
                    int ia = i, ib = j;
                    if (preds.get(i).compareTo(preds.get(j)) > 0) { ia = j; ib = i; }

                    String a = preds.get(ia);
                    String b = preds.get(ib);
                    String slotA = slots.get(ia);
                    String slotB = slots.get(ib);

                    // contribution for this shared word
                    double contrib = mis.get(i) + mis.get(j);

                    if (slotA.equals(slotB)) {
                        // straight pair: X-X or Y-Y
                        String key = TestData.pairKey(a, b, TestData.STRAIGHT);
                        if (allowedPairs.contains(key)) emit(ctx, key, slotA, contrib);
                    } else {
                        // cross pair: X-Y or Y-X
                        String key = TestData.pairKey(a, b, TestData.CROSS);
                        if (!allowedPairs.contains(key)) continue;
                        emit(ctx, key, slotA, contrib);
                        // same predicate on both sides (e.g. "X convert to Y" vs "Y convert to X"):
                        // both components are the same set, so emit the other one too
                        if (a.equals(b)) emit(ctx, key, slotB, contrib);
                    }
                }
            }
        }
    }

    public static Job buildJob(Configuration conf,
                               Path miInput,
                               Path output,
                               Path positive,
                               Path negative,
                               int reducers) throws Exception {

        Job job = Job.getInstance(conf, "Step4-IntersectionContrib");
        job.setJarByClass(Step4_IntersectionContrib.class);

        job.setMapperClass(ContribMapper.class);
        job.setReducerClass(ContribReducer.class);
        job.setNumReduceTasks(reducers);

        // Input = TEXT (MI output)
        job.setInputFormatClass(TextInputFormat.class);

        // Output = SequenceFile (used by Step5/FinalSimilarity)
        job.setOutputFormatClass(SequenceFileOutputFormat.class);

        job.setMapOutputKeyClass(Text.class);
        job.setMapOutputValueClass(Text.class);

        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(DoubleWritable.class);

        // cache test files (pairs are built from positive+negative)
        FileSystem fsPos = positive.getFileSystem(conf);
        FileSystem fsNeg = negative.getFileSystem(conf);

        Path fullPositivePath = fsPos.makeQualified(positive);
        Path fullNegativePath = fsNeg.makeQualified(negative);

        job.getConfiguration().setBoolean("mapreduce.job.cache.symlink.create", true);
        job.addCacheFile(new URI(fullPositivePath.toString() + "#positive.txt"));
        job.addCacheFile(new URI(fullNegativePath.toString() + "#negative.txt"));

        FileInputFormat.addInputPath(job, miInput);
        FileOutputFormat.setOutputPath(job, output);

        return job;
    }
}
