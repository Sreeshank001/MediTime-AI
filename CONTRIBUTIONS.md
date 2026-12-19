# Project history and tools

This GenHacks adaptation builds on MediTime 2.1 and the [MediTime AI project prepared for Slay Hacks](https://github.com/Sreeshank/MediTime-AI). Profiles, alarms, OCR, prescription comparison, local logistic regression, cabinet records, stock tracking, sample data and the weekly view already existed.

This edition adds a schedule-based refill forecast, matching-batch surplus estimates, a combined overview, model evidence for comparable days and a new fictional walkthrough. OpenAI Codex assisted implementation, design, testing, review and writing. The walkthrough uses Remotion, React, Manrope, Microsoft Zira speech synthesis and FFmpeg. It presents real emulator captures in sequence. Pillow generated the original synthetic prescription inputs.

The Android app uses Kotlin, AndroidX, Compose, Material 3, Hilt, Room, DataStore, CameraX, ML Kit text recognition, ZXing and Android system services. See app/build.gradle.kts for dependencies including JUnit and Robolectric. No hosted inference service is required.