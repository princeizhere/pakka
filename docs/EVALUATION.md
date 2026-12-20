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
| P0: 3 bundled samples | Galaxy A36, Android 17 | 3 of 3 correct verdicts; all 5 fields right on each; median check 129 ms, slowest 355 ms (On-device AI lab, 20 Dec) |
| P1: amount-in-words accuracy, ML Kit vs ML Kit + Gemma, 50 cheques (target +10 pp) | — | pending |
| P1: median VLM step (target < 3 s) | — | pending |
| P2: spoken amounts, 5 voices × 10, airplane mode (target ≥ 95%) | — | pending |
| P3: overlay drift on a hand-held sheet (target < 5 mm), CPU while guiding (target < 40%) | — | pending (the camera chip shows fps, ms and CPU live) |
| P4: Fill and Check on both slip types; Keystore + biometric unlock | — | pending |
| P5: benchmark, same words-line task (On-device AI lab → eval/benchmark.md) | Galaxy A36, no model installed | ML Kit OCR: median 37 ms over 5 runs, first run 248 ms, battery 37.1 °C start and end, thermal "Cool" (20 Dec). Gemma GPU/CPU and NPU rows: pending, need the sideloaded models |

## Device checks

Measured on a Samsung Galaxy A36 (SM-A366E, Android 17), 18 Dec 2026. `./gradlew :app:connectedStandardDebugAndroidTest`
runs 10 tests, all passing. The images are generated specimens with handwriting fonts, so this shows the pipeline
works end to end. It says nothing about accuracy on real handwriting.

| Test | Result |
|---|---|
| Correct cheque, mismatch, stale and unsigned, deposit slip, swapped account digits | right verdict on 5 of 5 |
| Empty frame | no verdict: the app says it can't see a cheque |
| Tracking a tilted cheque: largest corner error, as a share of cheque width | 1.11% |
| Same, with a hand over one corner | 1.11% |
| Same, while the cheque moves across 9 frames | 4.29% at worst |
| Tilted photo, flattened and checked | amount, date and verdict correct |
| Time for one sample check, capture step to verdict (3 cheques, one run each) | 390 to 577 ms |
| In-app photo of the cheque area | 1987×903 px |
| 60 s of random input on the release build (286 taps, swipes and Backs) | no crash or freeze |

The same pipeline and tracking tests also passed on an Android 15 x86_64 emulator on 17 Dec 2026.

## Host-side checks (no device)

`./gradlew :app:testStandardDebugUnitTest` (89 tests) covers the amount parsers, cheque and slip
rules, account matching, layout detector, words fusion, endpointer, homography and smoothing,
audit chain, scoring, spoken-Hindi number text and the masked share text. These tests use synthetic OCR boxes, not real handwriting, so they show the logic is
right, not that OCR is accurate.

The bundled voice was also checked on a laptop: 18 real app lines went through `HindiSpeech`, the Supertonic 3
voice (speaker 1, 5 steps) and the IndicConformer Hindi recogniser. Every amount, date and account digit came
back correct. Lines that mix in English words score lower only because the recogniser writes them in Devanagari.
