# DIRT - Analysis Report

**Author:** Fehmi Sbieh

## Setup

* Input: Google Syntactic N-Grams, English **biarcs** (`biarcs.XX-of-99.gz`).
  * Small: 10 files (`00`-`09`), 5.6 GB gzip, 175,910,922 biarc lines.
  * Large: all 99 files (`00`-`98`, the dataset has 99 files), 59 GB gzip, 1,783,018,535 biarc lines.
* Cluster: Amazon EMR 7.12.0, m5.xlarge. Small: 1 master + 3 core (≈ 6 min for the 5 jobs). Large: 1 master + 7 core (≈ 18 min).
* Test set: 2481 positive and 99 negative pairs (96% positive).
* System outputs: `outputs/small/similarity.tsv`, `outputs/large/similarity.tsv` (`pred1 \t pred2 \t similarity \t label`), and `mi(p,slot,w)` for the whole corpus (`step2_mi`: 1,757,950 lines for small, 21,510,600 for large).
* All the numbers below were produced by `com.example.Evaluate` (`results.md`, `pr_*.csv`, `pr_*.svg` in this folder).

| | Small | Large |
|---|---|---|
| Extracted paths (Step1 `PATHS` counter) | 4,837,628 | 58,682,829 |
| MI values (path-slot-word) | 1,757,950 | 21,510,600 |
| Test predicates found in the corpus | 37 | 273 |
| Test pairs with similarity > 0 | 75 / 2580 | 2580 / 2580 |

## Choosing the threshold

A pair is classified as "entails" when `similarity >= t`; a similarity of 0 (no shared slot filler) is always "not entails".

Because 96% of the test pairs are positive, the threshold that maximizes the F1 of the positive class is the
one that predicts (almost) everything positive - on the large input it gives F1 = 0.980 with TN = 0, which
only reflects the label distribution. We therefore choose the threshold that maximizes the **macro-F1**
(average of the F1 of the positive and the negative class), so that the threshold has to separate the
classes, and report the F1 of the positive class at that threshold.

## F1-Measure

| Input | Threshold | Precision | Recall | **F1** | F1 (neg.) | macro-F1 | TP | FP | TN | FN |
|---|---|---|---|---|---|---|---|---|---|---|
| Small (10 files) | 0.0170 | 1.0000 | 0.0302 | **0.0587** | 0.0760 | 0.0674 | 75 | 0 | 99 | 2406 |
| Large (99 files) | 0.0194 | 0.9615 | 0.9774 | **0.9694** | 0.0255 | 0.4974 | 2425 | 97 | 2 | 56 |

For comparison, the max-F1 threshold: small - the same as above; large - t = 0.0042, P = 0.9616, R = 1.0, F1 = 0.9804 (TP = 2481, FP = 99, TN = 0, FN = 0).

## Precision-Recall Curve

* Small input: [pr_small.svg](pr_small.svg) (data: `pr_small.csv`)
* Large input: [pr_large.svg](pr_large.svg) (data: `pr_large.csv`)

**Small:** only 75 pairs have a score > 0 and all of them are positive, so the curve stays at precision 1.0
and reaches only recall 0.03.

**Large:** the curve is almost flat around precision ≈ 0.96 for all recall values - the same as the share of
positives in the test set. Positive and negative pairs get scores from the same range
(mean similarity 0.1137 for positive pairs, 0.1114 for negative pairs), so no threshold separates them well.

## Error Analysis

Examples at the chosen threshold of each run (score small | score large). Every pair appears twice in the
output (both directions of the test lines), so the lists show different pairs where possible.

### Small input (t = 0.0170)

**True Positives**
- `X associ with Y` vs `Y associ with X` | 0.4421 | 0.4175
- `X accompani by Y` vs `Y accompani by X` | 0.3681 | 0.3486
- `X affect by Y` vs `Y affect X` | 0.2988 | 0.2806
- `X altern with Y` vs `Y altern with X` | 0.2841 | 0.2816
- `X associ with Y` vs `X accompani by Y` | 0.2546 | 0.2336

**False Positives** - none (every pair with a score > 0 is positive).

**True Negatives** (all 99 negatives get 0 in the small run)
- `X get Y` vs `X die from Y` | 0.0000 | 0.0193
- `X differ from Y` vs `X confound with Y` | 0.0000 | 0.1022
- `X be in Y` vs `Y find in X` | 0.0000 | 0.0535
- `X be in Y` vs `X contain Y` | 0.0000 | 0.0481
- `X convert to Y` vs `Y convert to X` | 0.0000 | 0.3529

**False Negatives**
- `X result in Y` vs `X produc Y` | 0.0000 | 0.2069
- `X us for Y` vs `X recommend for Y` | 0.0000 | 0.1637
- `X treat with Y` vs `Y decreas X` | 0.0000 | 0.1108
- `X hydrolyz Y` vs `Y hydrolyz by X` | 0.0000 | 0.5726
- `X caus Y` vs `Y caus by X` | 0.0000 | 0.4606

### Large input (t = 0.0194)

**True Positives**
- `X hydrolyz Y` vs `Y hydrolyz by X` | 0.0000 | 0.5726
- `X secret by Y` vs `Y secret X` | 0.0000 | 0.4952
- `X caus Y` vs `Y caus by X` | 0.0000 | 0.4606
- `X associ with Y` vs `Y associ with X` | 0.4421 | 0.4175
- `X convert into Y` vs `X convert to Y` | 0.0000 | 0.2914

**False Positives**
- `X convert to Y` vs `Y convert to X` | 0.0000 | 0.3529
- `X expos to Y` vs `X protect from Y` | 0.0000 | 0.2392
- `X resembl Y` vs `X differ from Y` | 0.0000 | 0.2143
- `X character by Y` vs `Y distinguish from X` | 0.0000 | 0.2035
- `X constrict Y` vs `X dilat Y` | 0.0000 | 0.1966

**True Negatives** (only 2 exist at this threshold)
- `X get Y` vs `X die from Y` | 0.0000 | 0.0193
- `X have Y` vs `X die of Y` | 0.0000 | 0.0189

**False Negatives**
- `X die from Y` vs `X get Y` | 0.0000 | 0.0193
- `X prescrib for Y` vs `X bring Y` | 0.0000 | 0.0192
- `X need for Y` vs `X be in Y` | 0.0000 | 0.0189
- `X administ for Y` vs `X be in Y` | 0.0000 | 0.0066
- `X ejacul Y` vs `X have Y` | 0.0000 | 0.0042

### Comparison small vs. large

* **Coverage.** The biarcs files are sorted by the head word, so the 10 small files contain only verbs
  that start with "a" or "b" (accompany, associate, affect, alternate, attend, be ...). Only 37 test predicates appear
  in the small corpus, and only 75 pairs (all positive) get a score > 0. In the large corpus 273 predicates
  appear and every test pair gets a score > 0.
* **Stability.** Pairs that have a score in both runs keep almost the same value (e.g. `X associ with Y` /
  `Y associ with X`: 0.4421 → 0.4175, `X affect by Y` / `Y affect X`: 0.2988 → 0.2806). More data
  slightly lowers the scores, because the paths get more (and more diverse) slot fillers.
* **Separation.** More data increases recall a lot, but it does not help to separate positives from
  negatives: the negative pairs also get scores > 0, in the same range as the positive pairs.

### Common errors and behaviours

1. **Opposite / contrasting relations (most false positives).** `X expose to Y` vs `X protect from Y`,
   `X dilate Y` vs `X constrict Y`, `X resemble Y` vs `X differ from Y`. Both paths occur with the same nouns
   (drugs, diseases, organs), so by the distributional hypothesis they are similar. DIRT finds *related*
   paths, not only paths with the same meaning.
2. **Direction (entailment is not symmetric).** DIRT similarity is symmetric, but the test set is directional:
   `X die from Y` → `X get Y` is positive while `X get Y` → `X die from Y` is negative - both get exactly
   0.0193, so one of them is always an error. The same for `X convert to Y` vs `Y convert to X` (0.3529),
   a reversed relation with the same fillers.
3. **Active / passive and reversed slots work well (top true positives).** `X cause Y` / `Y cause by X`,
   `X secrete Y` / `Y secrete by X`, `X hydrolyze Y` / `Y hydrolyze by X` get the highest scores, thanks to
   matching slot X of one path with slot Y of the other (cross pairs).
4. **Very general paths (false negatives).** Paths like `X be in Y`, `X have Y`, `X bring Y`, `X need for Y`
   have thousands of different fillers, so their denominator is large and the similarity to a specific
   path is small (`X be in Y` vs `X need for Y`: 0.0189), even for correct rules.
5. **Rare paths.** Paths of rare verbs (`X ejaculate Y`) have few fillers and share very few of them
   (0.0042).
6. **Small corpus = zeros.** In the small run the main error is FN with score 0: the predicate does not
   appear at all in the first 10 files.
