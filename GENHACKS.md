# GenHacks edition · verification and decisions

The Android app is a separate adaptation of the earlier MediTime AI project. [Project history](CONTRIBUTIONS.md) identifies inherited work. This edition uses separate standard and fictional-demo application IDs. No database migration or network service is required.

## Reproduce

Run the commands separately. Copy the APK after each build because Gradle shares an output path. Use a disposable device for the judge build. The journey test resets its demo records.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
.\gradlew.bat assembleDebug assembleDebugAndroidTest -Pjudge=true
.\gradlew.bat connectedDebugAndroidTest -Pjudge=true
```

## Local results

| Check | Observed |
|---|---|
| Standard debug | 55 host tests passed, including 7 supply tests. Cold launch confirmed on the Pixel emulator. |
| Lint | 0 errors and 21 warnings. See app/build/reports/lint-results-debug.html after building. |
| Demo debug | 14 instrumentation tests passed in airplane mode on an Android 11 Pixel 5 emulator, including the repeat walkthrough and alarm test. |
| Synthetic print examples | 177 of 205 expected fields matched across 30 cases. 6 incorrect and 22 missing. This is a synthetic benchmark. |

The walkthrough verified that a Veluna batch with nine tablets projected five left in this particular evening run. When the reviewed strength changed, the mismatch appeared and the estimate disappeared. The demo dates and quantities depend on local time. The screenshots show one session with fictional data. This is emulator evidence only.

## Implementation and review

Supply.kt extends the same schedule generator used by alarms. It reserves open doses, skips resolved occurrences and prevents duplicate local days after time-zone rebuilds. Elapsed schedules can still have multiple doses in one day. The first shortfall is based on quantity alone. A separate expiry check highlights batches for review. Never assume stock is usable beyond its printed date.

The overview is scoped to one profile. Household records may appear as expiry reminders but are excluded from personal surplus calculations. Estimates are computed off the UI thread, never written to inventory and capped at 365 days ahead. Supporting multiple batches or reconciling independent stock ledgers automatically is outside this implementation.

Independent review identified strength conflicts, same-day duplication after time-zone changes, completed courses and repeat walkthrough state. These were addressed before verification. Insights compares historical counts with a local logistic regression estimate. The counts describe past observations and cannot explain causation.

## Submission

Choose Healthcare & Environmental if eligible. The original project predates this adaptation. Confirm the original start date against the [event rules](https://genhacks-open.devpost.com/rules) before entering. [Source code](https://github.com/Sreeshank001/MediTime-AI) · [Watch the GenHacks demo on YouTube](https://youtu.be/wvfndJNj6M0)