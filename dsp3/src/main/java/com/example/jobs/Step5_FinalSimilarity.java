package com.example.jobs;

import com.example.helpers.PorterStemmer;
import com.example.helpers.TestData;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.*;
import org.apache.hadoop.io.*;
import org.apache.hadoop.mapreduce.*;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.input.SequenceFileInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.mapreduce.lib.output.TextOutputFormat;

import java.io.IOException;
import java.net.URI;
import java.util.*;

/**
 * Step5: FinalSimilarity
 *
 * Input:
 *  Step4 output (SequenceFile):
 *     key: a \t b \t S|C \t component      (component = X or Y)
 *     value: contrib (DoubleWritable)
 *
 * Also loads the denominators from denomDir (Step3, SequenceFile):
 *     key: pred \t slot   value: sum of mi(pred,slot,w)
 *
 * Similarity (paper, eq. 2 and eq. 3):
 *   straight: simX = numX / (D(a,X) + D(b,X))   simY = numY / (D(a,Y) + D(b,Y))
 *   cross   : simX = numX / (D(a,X) + D(b,Y))   simY = numY / (D(a,Y) + D(b,X))
 *   S(a,b)  = sqrt( simX * simY )
 *
 * Output (TEXT):
 *   pred1 \t pred2 \t similarity \t label
 *
 * IMPORTANT:
 *  - prints ALL test pairs from positive+negative files (keeps duplicates and orientation).
 *  - if a pair never appears in Step4, it will still be printed with similarity=0.0
 */
public class Step5_FinalSimilarity {

    /** Mapper: key "a b type component" -> key "a b type", value "component contrib" */
    public static class FinalMapper extends Mapper<Text, DoubleWritable, Text, Text> {
        private final Text outKey = new Text();
        private final Text outVal = new Text();

        @Override
        protected void map(Text key, DoubleWritable value, Context ctx) throws IOException, InterruptedException {
            String ks = key.toString();
            int last = ks.lastIndexOf('\t');
            if (last < 0) return;

            outKey.set(ks.substring(0, last));
            outVal.set(ks.substring(last + 1) + "\t" + value.get());
            ctx.write(outKey, outVal);
        }
    }

    public static class FinalReducer extends Reducer<Text, Text, Text, Text> {

        private final PorterStemmer stemmer = new PorterStemmer();

        // denom["pred \t slot"] from Step3
        private final Map<String, Double> denomMap = new HashMap<>();

        // all test pairs (positive+negative) keyed by "a \t b \t type"
        // value keeps duplicates + orientation
        private Map<String, List<TestData.PairInfo>> testPairs = new HashMap<>();

        // which pairs we already printed (those that arrived from Step4)
        private final Set<String> printedPairs = new HashSet<>();

        @Override
        protected void setup(Context ctx) throws IOException {
            Configuration conf = ctx.getConfiguration();

            // 1) load denomMap from Step3 output dir (SequenceFile)
            String denomDir = conf.get("dirt.denom.dir");
            if (denomDir != null) {
                loadDenoms(conf, new Path(denomDir));
            }

            // 2) load test pairs with DUPLICATES (and labels)
            URI[] cache = ctx.getCacheFiles();
            testPairs = TestData.loadPairsWithDuplicates(cache, stemmer);
        }

        private void loadDenoms(Configuration conf, Path denomDir) throws IOException {
            FileSystem fs = denomDir.getFileSystem(conf);
            if (!fs.exists(denomDir)) return;

            FileStatus[] statuses = fs.listStatus(denomDir);
            if (statuses == null) return;

            Text k = new Text();
            DoubleWritable v = new DoubleWritable();

            for (FileStatus st : statuses) {
                String name = st.getPath().getName();
                if (name.startsWith("_") || name.startsWith(".")) continue; // _SUCCESS etc.

                try (SequenceFile.Reader reader =
                             new SequenceFile.Reader(conf, SequenceFile.Reader.file(st.getPath()))) {
                    while (reader.next(k, v)) {
                        denomMap.put(k.toString(), v.get());
                    }
                } catch (Exception ignored) {
                    // tolerate non-seq files if exist
                }
            }
        }

        private double denom(String pred, String slot) {
            return denomMap.getOrDefault(pred + "\t" + slot, 0.0);
        }

        private static String other(String slot) {
            return "X".equals(slot) ? "Y" : "X";
        }

        /** sim of one slot: num / (D(a,slotA) + D(b,slotB)) */
        private double slotSim(double num, String a, String slotA, String b, String slotB) {
            double d = denom(a, slotA) + denom(b, slotB);
            if (d <= 0.0) return 0.0;
            return num / d;
        }

        @Override
        protected void reduce(Text pairKeyTxt, Iterable<Text> vals, Context ctx)
                throws IOException, InterruptedException {

            String pairKey = pairKeyTxt.toString();

            // only pairs in test set
            List<TestData.PairInfo> infos = testPairs.get(pairKey);
            if (infos == null || infos.isEmpty()) return;

            // a \t b \t type
            String[] k = pairKey.split("\t", -1);
            if (k.length != 3) return;
            String a = k[0], b = k[1], type = k[2];

            // sum numerator contributions per component
            double numX = 0.0, numY = 0.0;
            for (Text t : vals) {
                String[] p = t.toString().split("\t", -1);
                if (p.length != 2) continue;
                double c;
                try { c = Double.parseDouble(p[1]); } catch (Exception e) { continue; }
                if ("X".equals(p[0])) numX += c;
                else if ("Y".equals(p[0])) numY += c;
            }

            double simX, simY;
            if (TestData.STRAIGHT.equals(type)) {
                simX = slotSim(numX, a, "X", b, "X");
                simY = slotSim(numY, a, "Y", b, "Y");
            } else {
                simX = slotSim(numX, a, "X", b, other("X"));
                simY = slotSim(numY, a, "Y", b, other("Y"));
            }

            // paper eq. 3: geometric mean of the two slot similarities
            double sim = Math.sqrt(simX * simY);

            printedPairs.add(pairKey);

            // print ALL duplicates (preserve direction)
            for (TestData.PairInfo info : infos) {
                // key: "p1\tp2", value: "sim\tlabel"  => output has 4 columns
                ctx.write(new Text(info.p1 + "\t" + info.p2),
                          new Text(sim + "\t" + info.label));
            }
        }

        /**
         * Print missing test pairs with similarity=0.0.
         * Works even with multiple reducers: each reducer prints only the keys that hash to it.
         */
        @Override
        protected void cleanup(Context ctx) throws IOException, InterruptedException {
            Configuration conf = ctx.getConfiguration();
            int numReduces = conf.getInt("mapreduce.job.reduces", 1);

            int myReduceId = 0;
            try {
                myReduceId = ctx.getTaskAttemptID().getTaskID().getId(); // 0..numReduces-1
            } catch (Exception ignored) {}

            for (Map.Entry<String, List<TestData.PairInfo>> e : testPairs.entrySet()) {
                String pairKey = e.getKey();
                if (printedPairs.contains(pairKey)) continue;

                // partition responsibility if reducers > 1 (default HashPartitioner behavior)
                if (numReduces > 1) {
                    int bucket = (pairKey.hashCode() & Integer.MAX_VALUE) % numReduces;
                    if (bucket != myReduceId) continue;
                }

                List<TestData.PairInfo> infos = e.getValue();
                if (infos == null) continue;

                for (TestData.PairInfo info : infos) {
                    ctx.write(new Text(info.p1 + "\t" + info.p2),
                              new Text("0.0\t" + info.label));
                }
            }
        }
    }

    public static Job buildJob(Configuration conf,
                               Path step4Input,
                               Path denomDir,
                               Path output,
                               Path positive,
                               Path negative,
                               int reducers) throws Exception {

        Job job = Job.getInstance(conf, "Step5-FinalSimilarity");
        job.setJarByClass(Step5_FinalSimilarity.class);

        job.getConfiguration().set("dirt.denom.dir", denomDir.toString());

        // input: SequenceFile from Step4
        job.setInputFormatClass(SequenceFileInputFormat.class);
        FileInputFormat.addInputPath(job, step4Input);

        job.setMapperClass(FinalMapper.class);
        job.setReducerClass(FinalReducer.class);
        job.setNumReduceTasks(1);

        job.setMapOutputKeyClass(Text.class);
        job.setMapOutputValueClass(Text.class);

        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(Text.class);

        job.setOutputFormatClass(TextOutputFormat.class);
        FileOutputFormat.setOutputPath(job, output);

        // cache files for labels
        FileSystem fsPos = positive.getFileSystem(conf);
        FileSystem fsNeg = negative.getFileSystem(conf);
        Path fullPositivePath = fsPos.makeQualified(positive);
        Path fullNegativePath = fsNeg.makeQualified(negative);

        job.getConfiguration().setBoolean("mapreduce.job.cache.symlink.create", true);
        job.addCacheFile(new URI(fullPositivePath.toString() + "#positive.txt"));
        job.addCacheFile(new URI(fullNegativePath.toString() + "#negative.txt"));

        return job;
    }
}
