# DIRT - Extraction of Lexico-syntactic Similarities (MapReduce)

**Author:** Fehmi Sbieh

Implementation of DIRT (Lin & Pantel) on Hadoop MapReduce / Amazon EMR, over the Biarcs dataset of
Google Syntactic N-Grams.

## Structure

| Path | Content |
|---|---|
| `dsp3/` | The Hadoop job: `DirtDriver` + Step1..Step5, helpers (parser, Porter stemmer, test set loader), `Evaluate` |
| `dsp3/positive-preds.txt`, `dsp3/negative-preds.txt` | Test set |
| `runner/` | Starts the EMR cluster and runs the job (`runaws.java`); `inputs.txt` lists the 99 input files; `steps_*.json` are the EMR steps used for the runs |
| `Reports/Design.md` | Design report |
| `Reports/Analysis/` | Analysis report, Precision-Recall curves, `results.md` (output of `Evaluate`) |
| `outputs/small/similarity.tsv`, `outputs/large/similarity.tsv` | Similarity of every test pair (10 files / 99 files) |

The `mi(p,slot,w)` output (`step2_mi`, 53 MB for small, 644 MB for large) is too big for GitHub; it is kept
in `s3://fehmi-dsp-2026/dirt/out-small/step2_mi/` and `s3://fehmi-dsp-2026/dirt/out-large/step2_mi/`.

## Build

```
cd dsp3   && mvn package     # -> dsp3/target/dsp2-1.0.0.jar
cd runner && mvn package     # -> runner/target/runner-1.0.jar   (needs JDK 11+)
```

## Run on EMR

The input files are copied from Google (`http://commondatastorage.googleapis.com/books/syntactic-ngrams/eng/biarcs.XX-of-99.gz`)
to `s3://fehmi-dsp-2026/dirt/biarcs/` by the first EMR step, then the job runs as the second step.
The runs were started with the AWS CLI (the same steps the runner creates):

```
aws s3 cp dsp3/target/dsp2-1.0.0.jar s3://fehmi-dsp-2026/dirt/jars/
aws s3 cp dsp3/positive-preds.txt s3://fehmi-dsp-2026/dirt/test/
aws s3 cp dsp3/negative-preds.txt s3://fehmi-dsp-2026/dirt/test/

aws emr create-cluster --name DIRT-small-10 --release-label emr-7.12.0 --applications Name=Hadoop \
  --instance-type m5.xlarge --instance-count 4 --service-role EMR_DefaultRole \
  --ec2-attributes InstanceProfile=EMR_EC2_DefaultRole --log-uri s3://fehmi-dsp-2026/logs/ \
  --steps file://runner/steps_small.json --auto-terminate

# large: --name DIRT-large-99 --instance-count 8 --steps file://runner/steps_large.json
```

Or with the runner (small = the first 10 lines of `runner/inputs.txt`, large = all 99, comma separated):

```
java -jar runner/target/runner-1.0.jar \
  s3://fehmi-dsp-2026/dirt/jars/dsp2-1.0.0.jar \
  <input paths, comma separated> \
  s3://fehmi-dsp-2026/dirt/out-small/ \
  s3://fehmi-dsp-2026/dirt/test/positive-preds.txt \
  s3://fehmi-dsp-2026/dirt/test/negative-preds.txt \
  <reducers> [instanceCount]
```

Outputs in the work directory:

* `step2_mi/` - `mi(p,slot,w)` for every path-slot-word in the corpus
* `step5_final/` - `pred1 \t pred2 \t similarity \t label` for every test pair

## Evaluate

```
java -cp dsp3/target/dsp2-1.0.0.jar com.example.Evaluate <small step5_final file> <large step5_final file> Reports/Analysis
```
