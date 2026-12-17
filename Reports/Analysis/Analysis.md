# DIRT - Analysis Report

**Author:** Fehmi Sbieh

## Setup

* Small input: 10 biarcs files. Large input: 100 biarcs files.
* Test set: 2481 positive and 99 negative predicate pairs (the test set is very unbalanced: 96% positive).
* All numbers below are produced by the `Evaluate` tool from the final output of each run (`step5_final`):

```
java -cp dsp3/target/dsp2-1.0.0.jar com.example.Evaluate <small score file> <large score file> Reports/Analysis
```

It writes `pr_small.csv`, `pr_large.csv`, `pr_small.svg`, `pr_large.svg` and `results.md` into this folder.

## Choosing the threshold

A pair is classified as "entails" when `similarity >= t`. A similarity of 0 means that the two paths do
not share any slot filler in the corpus, so a 0 score is always classified as "not entails" (t > 0).

With t = 0 every pair would be positive and F1 would be 0.98 only because 96% of the test pairs are
positive - this says nothing about the system, so it is not used. Among the thresholds t > 0 we pick the
one that gives the best F1 on the data.

## F1-Measure

| Input | Threshold | Precision | Recall | F1 | TP | FP | TN | FN |
|---|---|---|---|---|---|---|---|---|
| Small (10 files) | | | | | | | | |
| Large (100 files) | | | | | | | | |

(values from `results.md`)

## Precision-Recall Curve

* Small input: `pr_small.svg` (data in `pr_small.csv`)
* Large input: `pr_large.svg` (data in `pr_large.csv`)

## Error Analysis

5 examples of each category, with the similarity of the small and the large run, are listed in
`results.md` (copy them here).

### True Positives

### False Positives

### True Negatives

### False Negatives

### Comparison small vs. large

### Common errors and behaviours

Points to check when looking at the examples:

* **Coverage of the small input:** the biarcs files are sorted by the head word, so the first 10 files
  contain only verbs that start with the first letters of the alphabet. Most test pairs therefore get 0 in
  the small run, and the large run covers many more verbs.
* **Antonyms and opposite relations** (`X prevent Y` / `X produce Y`, `X dilate Y` / `X constrict Y`):
  they appear with the same nouns, so the distributional hypothesis gives them a high score (false positives).
* **Sparse paths:** rare paths (long prepositional paths, rare verbs) share few words with other paths,
  so true rules get 0 or a very low score (false negatives).
* **Geometric mean:** if one of the two slots has no shared word the whole similarity is 0, even when the
  other slot matches well.
* **Irregular verbs:** the Porter stemmer only removes suffixes; irregular forms that are not in the small
  table (e.g. `spread`, past forms of rare verbs) are not unified with the base form used in the test set.
