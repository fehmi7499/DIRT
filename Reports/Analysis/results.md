## small input

- pairs: 2580, with similarity > 0: 75
- chosen threshold (best macro-F1): 0.0170
- precision: 1.0000, recall: 0.0302, **F1: 0.0587**, F1(negative): 0.0760, macro-F1: 0.0674
- TP=75, FP=0, TN=99, FN=2406
- for comparison, max F1 threshold: 0.0170 -> P=1.0000, R=0.0302, F1=0.0587 (TP=75, FP=0, TN=99, FN=2406)

**TP** (score small | score large)

- `X associ with Y` vs `Y associ with X` | 0.4421 | 0.4175
- `X accompani by Y` vs `Y accompani by X` | 0.3681 | 0.3486
- `X affect by Y` vs `Y affect X` | 0.2988 | 0.2806
- `X affect Y` vs `Y affect by X` | 0.2988 | 0.2806
- `X altern with Y` vs `Y altern with X` | 0.2841 | 0.2816

**FP** (score small | score large)

- (none)

**TN** (score small | score large)

- `X get Y` vs `X die from Y` | 0.0000 | 0.0193
- `X differ from Y` vs `X confound with Y` | 0.0000 | 0.1022
- `X be in Y` vs `Y find in X` | 0.0000 | 0.0535
- `X find in Y` vs `Y be in X` | 0.0000 | 0.0535
- `X be in Y` vs `X contain Y` | 0.0000 | 0.0481

**FN** (score small | score large)

- `X result in Y` vs `X produc Y` | 0.0000 | 0.2069
- `X produc Y` vs `X result in Y` | 0.0000 | 0.2069
- `X us for Y` vs `X recommend for Y` | 0.0000 | 0.1637
- `X recommend for Y` vs `X us for Y` | 0.0000 | 0.1637
- `X treat with Y` vs `Y decreas X` | 0.0000 | 0.1108

## large input

- pairs: 2580, with similarity > 0: 2580
- chosen threshold (best macro-F1): 0.0194
- precision: 0.9615, recall: 0.9774, **F1: 0.9694**, F1(negative): 0.0255, macro-F1: 0.4974
- TP=2425, FP=97, TN=2, FN=56
- for comparison, max F1 threshold: 0.0042 -> P=0.9616, R=1.0000, F1=0.9804 (TP=2481, FP=99, TN=0, FN=0)

**TP** (score small | score large)

- `X hydrolyz Y` vs `Y hydrolyz by X` | 0.0000 | 0.5726
- `X hydrolyz by Y` vs `Y hydrolyz X` | 0.0000 | 0.5726
- `X secret by Y` vs `Y secret X` | 0.0000 | 0.4952
- `X secret Y` vs `Y secret by X` | 0.0000 | 0.4952
- `X caus Y` vs `Y caus by X` | 0.0000 | 0.4606

**FP** (score small | score large)

- `X convert to Y` vs `Y convert to X` | 0.0000 | 0.3529
- `X expos to Y` vs `X protect from Y` | 0.0000 | 0.2392
- `X protect from Y` vs `X expos to Y` | 0.0000 | 0.2392
- `X resembl Y` vs `X differ from Y` | 0.0000 | 0.2143
- `X character by Y` vs `Y distinguish from X` | 0.0000 | 0.2035

**TN** (score small | score large)

- `X get Y` vs `X die from Y` | 0.0000 | 0.0193
- `X have Y` vs `X die of Y` | 0.0000 | 0.0189

**FN** (score small | score large)

- `X die from Y` vs `X get Y` | 0.0000 | 0.0193
- `X prescrib for Y` vs `X bring Y` | 0.0000 | 0.0192
- `X bring Y` vs `X prescrib for Y` | 0.0000 | 0.0192
- `X need for Y` vs `X be in Y` | 0.0000 | 0.0189
- `X be in Y` vs `X need for Y` | 0.0000 | 0.0189

