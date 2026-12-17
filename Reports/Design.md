# DIRT - Design Report

**Author:** Fehmi Sbieh

## Overview

The system implements DIRT (Lin & Pantel, *Discovery of Inference Rules from Text*) as a chain of
5 Hadoop MapReduce jobs, run on Amazon EMR by a small runner program.

```
biarcs (Google Syntactic N-Grams)
   |
 Step1  Extract paths + counts      -> C(p,s,w), C(p,s), C(s,w), C(s)
   |
 Step2  Mutual information          -> mi(p,s,w) for EVERY path-slot-word   (system output #2)
   |
   +--> Step3  Denominators          -> sum of mi(p,s,w) per (p,s)          (test predicates)
   |
   +--> Step4  Shared-word contributions -> numerator parts per test pair and slot
                 |
               Step5  Final similarity -> sim(p1,p2) for every test pair     (system output #1)
```

* **Runner** (`runner/runaws.java`): starts an EMR cluster (m5.xlarge), runs `DirtDriver` as one step,
  waits, and downloads the logs and the final output from S3 (`s3://fehmi-dsp-2026/`).
* **DirtDriver**: `<input(s)> <workDir> <positive> <negative> <reducers>` - runs Step1..Step5 in order.
* **Evaluate** (local, no Hadoop): computes F1, Precision-Recall curves and the error-analysis tables.

## Main decisions (following the paper and the assignment notes)

| Topic | Decision |
|---|---|
| Head of the path | The token with head index 0 of the biarc, and its POS must be a verb (`VB*`). Its dependency label is **not** required to be `ROOT` (in the biarcs it is the relation to the original sentence, e.g. `ccomp`, `conj`). |
| Auxiliary verbs | A verb used as an auxiliary is attached with `aux` / `auxpass` / `cop` - these are filtered. `be` / `have` as a main verb are kept, because the test set contains templates like `X be in Y`, `X have Y`. |
| Slots | X = `nsubj` / `nsubjpass` of the verb, Y = `dobj` of the verb, or `prep(IN/TO) -> pobj`. Both slot fillers must be nouns (`NN*`). |
| Prepositions | Stanford parser keeps prepositions as nodes, so the preposition is part of the path: `X die of Y`. |
| Several paths per biarc | Every (subject, object) and (subject, prep-object) combination is a separate path. |
| Stemming | Porter stemmer for verbs and nouns, plus a small table of irregular verbs that a suffix stemmer cannot unify (`is/was/were -> be`, `found -> find`, `given -> give` ...). The same normalization is applied to the test set. |
| Reversed templates | A test template written `Y verb X` is stored as the canonical `X verb Y` with a *reversed* flag. If exactly one template of a pair is reversed, the pair is a *cross* pair: slot X of one path is compared with slot Y of the other. |
| MI | `mi(p,s,w) = log( C(p,s,w) * C(*,s,*) / ( C(p,s,*) * C(*,s,w) ) )` (paper, eq. 1). |
| Similarity | Per slot (paper, eq. 2): `sim(s1,s2) = sum over shared w of (mi1 + mi2) / (sum mi of slot1 + sum mi of slot2)`, only words with mi > 0. Path similarity (eq. 3): `S(p1,p2) = sqrt( simX * simY )`. |

## Components

Notation: *N* = number of biarc lines, *P* = number of extracted paths (each biarc gives 0..few paths),
*T* = number of distinct templates, *W* = number of distinct slot-words, *Q* = number of test predicates (~700), *K* = number of test pairs (2580 lines).

### Step 1 - Extract paths and counts

* **Input:** biarc text lines `head \t ngram \t count \t years...`
* **Mapper:** parses the ngram, finds the head verb, extracts all paths. For every path and every slot (X, Y) it emits 4 records, all with value = the ngram count:

| Key (Text) | Value (LongWritable) | Meaning |
|---|---|---|
| `PSW \t p \t s \t w` | count | C(p,s,w) |
| `PS \t p \t s` | count | C(p,s,*) |
| `SW \t s \t w` | count | C(*,s,w) |
| `SLOT \t s` | count | C(*,s,*) |

* **Combiner:** sum (most of the PS / SW / SLOT records are merged already in the mapper side).
* **Reducer:** sum. Writes everything to `part-r-*` (SequenceFile) and, in addition, the small PS and SLOT records to a side output `totals-r-*` (MultipleOutputs).
* **Number of pairs:** map output = 8 x P records (before the combiner). Reducer output = distinct keys = |PSW| + 2T + |SW| + 2.
* **Size:** key ~ 20-40 bytes, value 8 bytes.
* **Memory:** constant per record (streaming sums).

### Step 2 - Mutual information (for the whole corpus)

* **Input:** Step1 SequenceFile output.
* **Setup:** mappers and reducers load only the `totals-r-*` files: C(p,s) for all T templates (2T entries, ~60 bytes each -> about 6 MB for 100,000 templates) and C(X), C(Y).
* **Mapper:** reduce-side join on the feature (slot, word):

| Key | Value |
|---|---|
| `s \t w` | `S \t C(s,w)` (from SW records) |
| `s \t w` | `P \t p \t C(p,s,w) \t C(p,s)` (from PSW records) |

* **Reducer:** gets C(s,w) and all the paths that have word w in slot s, and writes one line per (p,s,w): `p \t s \t w \t mi`.
* **Number of pairs:** |SW| + |PSW|; output = |PSW| lines (one MI value per path-slot-word).
* **Memory:** the C(p,s) table (above) + in the reducer the list of paths of one (s,w) group (largest for very frequent nouns; a few thousand entries).

### Step 3 - Denominators

* **Input:** Step2 text output. **Mapper:** keeps test predicates (Q of them, loaded from the test files in the distributed cache) and mi > 0. Key `p \t s`, value mi (DoubleWritable).
* **Combiner + Reducer:** sum -> `p \t s -> sum of mi(p,s,w)`.
* **Number of pairs:** output = 2Q records (~1,400), tiny. **Memory:** the test predicates set (~700 strings).

### Step 4 - Shared-word contributions (numerators)

* **Input:** Step2 text output.
* **Mapper:** keeps test predicates and mi > 0. Key = the word `w` (not the slot, so that X of one path can meet Y of another); value `p \t s \t mi`.
* **Reducer:** for every two entries of the same word that form a test pair (pair keys loaded from the cache):
  * same slot -> straight pair `S`, component = that slot;
  * different slots -> cross pair `C`, component = slot of the first predicate.
  Emits key `p1 \t p2 \t S|C \t component`, value `mi1 + mi2`.
* **Number of pairs:** mapper output = number of (test path, slot, word) with mi > 0. Reducer output is bounded by (shared words) x (test pairs).
* **Memory:** the set of test pair keys (2580 strings) + the list of entries of one word (at most 2Q = ~1,400).

### Step 5 - Final similarity

* **Input:** Step4 output. **Mapper:** key `p1 \t p2 \t type`, value `component \t contrib`.
* **Reducer (1 reducer):** loads the denominators of Step3 (~1,400 values) and the test pairs; sums numX, numY and computes

  * straight: `simX = numX / (D(p1,X) + D(p2,X))`, `simY = numY / (D(p1,Y) + D(p2,Y))`
  * cross: `simX = numX / (D(p1,X) + D(p2,Y))`, `simY = numY / (D(p1,Y) + D(p2,X))`
  * `sim = sqrt(simX * simY)`

  Writes every test line (with its original direction and label): `p1 \t p2 \t sim \t label`. Pairs with no shared word are written with 0.
* **Memory:** denominators + test pairs - a few hundred KB.

## Measured sizes

The real numbers of key-value pairs and bytes are taken from the Hadoop counters of each job in the EMR logs
(`Map output records`, `Map output bytes`, `Reduce output records`, `Combine input/output records`).

| Step | Map output records (small / large) | Map output bytes (small / large) | Reduce output records (small / large) |
|---|---|---|---|
| Step1 | | | |
| Step2 | | | |
| Step3 | | | |
| Step4 | | | |
| Step5 | | | |
