# DIRT - Extraction of Lexico-syntactic Similarities (MapReduce)

**Author:** Fehmi Sbieh

Implementation of DIRT (Lin & Pantel) on Hadoop MapReduce / Amazon EMR, over the Biarcs dataset of
Google Syntactic N-Grams.

## Structure

| Path | Content |
|---|---|
| `dsp3/` | The Hadoop job: `DirtDriver` + Step1..Step5, helpers (parser, Porter stemmer, test set loader), `Evaluate` |
| `dsp3/positive-preds.txt`, `dsp3/negative-preds.txt` | Test set |
| `runner/` | Starts the EMR cluster and runs the job (`runaws.java`); `inputs.txt` lists the 100 input files |
| `Reports/Design.md` | Design report |
| `Reports/Analysis/` | Analysis report, Precision-Recall curves |

## Build

```
cd dsp3   && mvn package     # -> dsp3/target/dsp2-1.0.0.jar
cd runner && mvn package     # -> runner/target/runner-1.0.jar   (needs JDK 11+)
```

## Run on EMR

1. Upload `dsp2-1.0.0.jar` and the two test files to `s3://fehmi-dsp-2026/`.
2. Run (small = the first 10 lines of `runner/inputs.txt`, large = all 100, comma separated):

```
java -jar runner/target/runner-1.0.jar \
  s3://fehmi-dsp-2026/jars/dsp2-1.0.0.jar \
  <input paths, comma separated> \
  s3://fehmi-dsp-2026/output/run_small/ \
  s3://fehmi-dsp-2026/test/positive-preds.txt \
  s3://fehmi-dsp-2026/test/negative-preds.txt \
  <reducers> [instanceCount]
```

Outputs in the work directory:

* `step2_mi/` - `mi(p,slot,w)` for every path-slot-word in the corpus
* `step5_final/` - `pred1 \t pred2 \t similarity \t label` for every test pair

## Evaluate

```
java -cp dsp3/target/dsp2-1.0.0.jar com.example.Evaluate <small step5_final file> <large step5_final file> Reports/Analysis
```
