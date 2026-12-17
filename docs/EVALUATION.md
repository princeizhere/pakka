# Evaluation

Only numbers measured on a named physical device go in the results tables. Rows marked
"pending" have not been measured yet.

## How to run

1. Write test cheques on real CTS leaves or printed specimens. Use dummy names and amounts.
   Plant errors on some, for example figures 47,580 against words "forty seven thousand eight hundred fifty".
2. Photograph each one flat, in normal room light. Name the files `c01.jpg`, `c02.jpg` and so on.
3. Write `truth.csv`:

   ```csv
   file,date,payee,words_amount,figures_amount,signed
   c01.jpg,15-12-2026,Ramesh Traders,47850,47850,yes
   c02.jpg,15-12-2026,Ramesh Traders,47850,47580,yes
   c03.jpg,10-08-2026,Sunita Devi,12000,12000,no
   ```

   Leave `date` or `payee` empty if the field was left blank on paper.
4. Push the files and run:

   ```sh
   adb shell mkdir -p /sdcard/Android/data/app.pakka/files/eval
   adb push c*.jpg truth.csv /sdcard/Android/data/app.pakka/files/eval/
   adb shell am start -n app.pakka/.MainActivity --ez eval true   # or long-press the Pakka logo
   # tap "Run evaluation", then:
   adb pull /sdcard/Android/data/app.pakka/files/eval/report.md
   ```

The runner always includes the 3 bundled samples, then every row of `truth.csv`. Each image
goes through the same agent as the app (OCR, layout detector, parser, rules). Scoring is in
`app/src/main/java/app/pakka/eval/EvalScoring.kt` and covered by unit tests:

| Field | Correct when |
|---|---|
| Date | The parsed date equals the truth date (or both are empty) |
| Payee | Similarity to the truth payee is at least 0.8 (or both are empty) |
| Words | The parsed amount in words equals `words_amount` |
| Figures | The parsed figures equal `figures_amount` |
| Signature | Detected ink agrees with `signed` |

A planted words≠figures error is **caught** when the verdict contains `WORDS_FIGURES_MISMATCH`
or `WORDS_FIGURES_MAYBE_MISMATCH`.

## Results

| Test | Device | Result |
|---|---|---|
| P0: field mapping, 10 handwritten cheques (target 9/10) | — | pending: needs a device |
| P0: planted mismatches caught (target all) | — | pending |
| P0: 3 bundled samples | — | pending |
| P1: amount-in-words accuracy, ML Kit vs ML Kit + Gemma, 50 cheques (target +10 pp) | — | pending |
| P1: median VLM step (target < 3 s) | — | pending |
| P2: spoken amounts, 5 voices × 10, airplane mode (target ≥ 95%) | — | pending |
| P3: overlay drift on a hand-held sheet (target < 5 mm), CPU while guiding (target < 40%) | — | pending (the camera chip shows fps, ms and CPU live) |
| P4: Fill and Check on both slip types; Keystore + biometric unlock | — | pending |
| P5: benchmark, GPU vs CPU vs NPU, same words-line task (On-device AI lab → eval/benchmark.md) | — | pending |

## Emulator checks

`./gradlew :app:connectedStandardDebugAndroidTest` runs 9 tests. Last run: 17 Dec 2026, Android 15 x86_64
emulator, all passing. The images are generated specimens with handwriting fonts, so this shows the pipeline
works end to end. It says nothing about accuracy on real handwriting or speed on a phone.

| Test | Result |
|---|---|
| Correct cheque, mismatch, stale and unsigned, deposit slip, swapped account digits | right verdict on 5 of 5 |
| Tracking a tilted cheque: largest corner error, as a share of cheque width | 0.61% |
| Same, with a hand over one corner | 0.61% |
| Same, while the cheque moves across 9 frames | 3.93% at worst |
| Tilted photo, flattened and checked | amount, date and verdict correct |

## Host-side checks (no device)

`./gradlew :app:testStandardDebugUnitTest` (70 tests) covers the amount parsers, cheque and slip
rules, account matching, layout detector, words fusion, endpointer, homography and smoothing,
audit chain and scoring. These tests use synthetic OCR boxes, not real handwriting, so they show the logic is
right, not that OCR is accurate.
