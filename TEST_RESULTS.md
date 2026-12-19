# Historical verification for the earlier edition

See [current GenHacks results](GENHACKS.md). The records below predate these changes.

# Verification record

## Submission polish · 19 December 2026
The regular debug build passed 48 host tests including full-date, month-only, invalid and ambiguous expiry cases. Android lint reported 0 errors and 40 warnings. Regular onboarding opened separately on the Pixel 5 emulator.

The judge build passed 14 instrumented tests in airplane mode (125.791 seconds). The walkthrough captured the welcome page, prescription review, saved and proposed strengths, carton mismatch and Insights. Alarm playback delay was 625 ms. Across 30 synthetic scans, 183 fields were found and 177 matched out of 205 expected, with seven inconclusive cases. Mean scan time was 1.55 seconds during a concurrent build. These results do not establish clinical accuracy. Screenshots reflect this build. The previous video predates the polish.


## Evaluation protocol
The installed test target is the existing Google Pixel 5 AVD, Android 11 API 30, at 1080 × 2340, in read-only mode with airplane mode enabled. All examples are fictional. The app uses device time. Hardware camera focus, physical speaker audibility, background restrictions on newer devices, and native-speaker review remain open.

## Document benchmark
The first offline run scored 177 correct values out of 183 populated predictions against 205 nonempty expected fields. Micro precision was 96.72% and recall 86.34%. Seven of 30 first rows did not pass the schedule completeness gate. Mean recognition and parsing time was 405.65 ms after bitmap decoding. This is exact field matching, case insensitive, for seven fields on the first medicine only. Invalid predictions count against precision. No claim is made about all rows, actual handwriting or real photographs. The 30 templates include programmatic rotations and blur. The first demo launch via adb took 3,600 ms cold.

## Reminder benchmark
Each deterministic eight-week scenario used a six-week training period and a later two-week holdout. The comparator predicts the training mean. Lower Brier score is better.

| Scenario | Brier | Baseline | TN | FP | FN | TP |
|---|---:|---:|---:|---:|---:|---:|
| Morning | 0.1260 | 0.1817 | 26 | 6 | 2 | 8 |
| Evening | 0.1314 | 0.1820 | 26 | 6 | 2 | 8 |

At a test threshold of 0.5, precision is 57.1%, recall 80.0% and F1 66.7% in both cases. The UI applies a separate relative threshold. Host inference averaged 560 and 258 ns in a 1,000-iteration microbenchmark, excluding model fitting. This is a synthetic signal recovery check on the build PC. No clinical conclusions, population accuracy or causal interpretations are justified.

## Defects found
An initial cold-start test shared onboarding preferences. Isolated its Compose content. The first Android test build needed an additional transitive dependency. A previous route collision opened the QR reader and a subsequent back-stack issue restored Medicines. Separated the scanner route and simplified tab navigation. Independently reviewed ambiguous dose handling, package evidence and schedule duration.

## Final integrated results
The regular debug build passed all 48 host tests. Lint returned zero errors and 40 warnings. Both APKs installed and launched. The regular build cold launch took 5,647 ms during concurrent build activity. A repeat offline evaluation on the demo yielded the same 177 correct fields with 669.75 ms mean recognition and parsing time. The updated demo passed all 14 instrumented tests including the explicit review, save, carton mismatch and Insights journey. The test alarm started the player 257 ms after its due time with host audio disabled. No speaker-volume claim is made.

ROC-AUC was 0.7875 for morning and 0.728125 for evening. Seven independently changed structured fields and one unchanged pair passed eight comparison assertions. This is rule coverage, not a real-world prescription matching accuracy estimate. Images in screenshots are app-view captures in the instrumented synthetic demo. No release signing or public upload was performed.
