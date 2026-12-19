# MediTime AI · GenHacks edition

**Plan refills, spot possible waste and review prescription changes offline.** Android 8.0+ · Healthcare & Environmental

[Watch the GenHacks demo on YouTube](https://youtu.be/wvfndJNj6M0) · 2 min 17 sec · [Try the GenHacks demo in your browser](https://appetize.io/app/b_te5bxbcqqxewtalai7rdeosru4)

[![MediTime AI on Android with the daily medication schedule](docs/gallery/01-MediTime-AI.png)](docs/gallery/01-MediTime-AI.png)

Select **Tap to Start** in Appetize, then **Start family demo** in MediTime AI. The demo runs on a Pixel 7 with Android 13. No sign-in or APK download is required. Use only fictional data.

Lakshmi has two Taviron tablets left and nine Veluna tablets in her cabinet. Which supply needs attention first? MediTime walks through her schedule, shows when stock falls short and estimates what might remain at expiry. If a new prescription changes the strength, the old stock needs another look.

## Feature gallery

Select any image to view it at full size.

| Refill forecast | Possible waste |
|:---:|:---:|
| [![Two Taviron tablets remain and the first shortage is forecast for December 22](docs/gallery/02-Refill-Forecast.png)](docs/gallery/02-Refill-Forecast.png) | [![Five of nine Veluna tablets may remain at expiry](docs/gallery/03-Possible-Waste.png)](docs/gallery/03-Possible-Waste.png) |
| **Offline scanning** | **Prescription review** |
| [![Review the strength, quantity and time extracted from the printed prescription](docs/gallery/04-Offline-Scanning.png)](docs/gallery/04-Offline-Scanning.png) | [![Compare the saved 10 mg strength with the proposed 20 mg strength](docs/gallery/05-Prescription-Review.png)](docs/gallery/05-Prescription-Review.png) |
| **Cabinet check** | **Reminder insights** |
| [![The app pauses the forecast when the cabinet and plan disagree](docs/gallery/06-Cabinet-Check.png)](docs/gallery/06-Cabinet-Check.png) | [![34 of 56 evening reminders went unanswered in the fictional example](docs/gallery/07-Explainable-AI.png)](docs/gallery/07-Explainable-AI.png) |

## Try the demo

Use the [demo build](#build-from-source) on a dedicated test device. It creates real local alarms. Airplane mode works. All sample medicines and records are fictional.

1. Select **Start family demo → Medication overview**. Find the first uncovered Taviron dose. Scroll to Veluna and compare the nine tablets on hand with the projected remainder.
2. Go back to **Scan → Updated → Veluna**. Verify the fields against the printed sample. Leave the unclear line unresolved.
3. Choose **Review replacement → Confirm**. Return to **Today → Medication overview**. The 10 mg cabinet record conflicts with the updated 20 mg plan, so projections for Veluna pause.
4. Open **Scan → Packaging → Package** and compare the Veluna label with the saved medicine. This scan is a separate sample carton.
5. Open **Insights → Why this window?** and compare evening check-ins with the full history. To repeat, use **Today → Fictional demo · Reset and privacy → Reset demo**. This replaces the fictional records.

## What the numbers mean

- **Refill alerts** appear in Today and the overview for shortages within seven days. The calculation uses open events and extends the alarm schedule through the next 365 days. It supports multiple times, selected weekdays, intervals, fractional amounts and course end dates. These are in-app alerts.
- **Possible waste** is the projected balance after scheduled doses through the recorded expiry date. Match one personal tablet batch by name, strength, units and quantity. Cabinet and tracked balances are separate ledgers. Update both after changes. Ambiguous matches pause the forecast.
- **Unanswered reminders** count records marked Missed in the last seven calendar days. Insights explains the model estimate with observed counts for the highlighted period, comparable days and all times. Missing logs cannot establish whether someone took a dose.

This prototype has no clinical validation. Estimates assume pending doses follow the plan. They never change inventory or reminders. Do not change a dose to use surplus. Discuss discrepancies with a pharmacist or prescriber.

<details>
<summary>View the original phone screenshots</summary>

| A refill coming up | Possible surplus | A change to investigate |
|---|---|---|
| ![Medication overview with Taviron shortage](docs/images/demo-overview.png) | ![Veluna estimate before expiry](docs/images/demo-waste.png) | ![Forecast paused after a strength change](docs/images/demo-check.png) |

| Review the change | Check the package | Inspect the evidence |
|---|---|---|
| ![Compare 10 and 20 mg](docs/images/demo-compare.png) | ![Label mismatch](docs/images/demo-mismatch.png) | ![Evidence behind the forecast](docs/images/demo-insights.png) |

</details>

[Demo script](DEMO_SCRIPT.md) · [Features](FEATURES.md) · [Limitations](KNOWN_LIMITATIONS.md)

## How it works offline

The Android app processes documents and reminder history on the device. It requires no cloud account, API key, or internet permission.

| Component | What it does |
|---|---|
| CameraX and bundled Google ML Kit | Capture images and recognize printed text locally. The demo focuses on printed English. |
| Kotlin parsing and comparison rules | Extract editable fields, compare saved values, and flag discrepancies. These rules cannot verify drug identity or authenticity. |
| Room, DataStore and AlarmManager | Store records and preferences locally, then schedule Android reminders after confirmation. |
| On-device logistic regression | Learn patterns from one profile’s reminder history, including time of day and weekday versus weekend. The model cannot change a schedule. |
| Jetpack Compose, Material 3 and Hilt | Render the interface and connect screens to application services. |

[Architecture](ARCHITECTURE.md) · [AI implementation](AI_IMPLEMENTATION.md) · [Model card](MODEL_CARD.md) · [Safety boundaries](AI_SAFETY.md)

## Build from source

Open the repository root in Android Studio. Install Android SDK Platform 35 and Build Tools 34.0.0, then select JDK 17 or 21. The first Gradle build needs internet access to download dependencies.

Run **one** of the following from the repository root with a test device connected. On macOS or Linux, use `./gradlew` in place of `.\gradlew.bat`.

| Edition | Windows PowerShell | Application ID |
|---|---|---|
| Demo with fictional records | `.\gradlew.bat -Pjudge=true installDebug` | `dev.meditime.genhacks.demo` |
| Standard | `.\gradlew.bat installDebug` | `dev.meditime.genhacks` |

Both editions can coexist on a device. To build an APK without installing, replace `installDebug` with `assembleDebug`. Both builds write to `app/build/outputs/apk/debug/app-debug.apk`, so copy the first APK before building the other edition.

## Test results

See [GenHacks verification](GENHACKS.md) and [contributions](CONTRIBUTIONS.md). The [earlier MediTime AI implementation](https://github.com/Sreeshank/MediTime-AI) predates this adaptation. The original benchmark and test results are historical.
