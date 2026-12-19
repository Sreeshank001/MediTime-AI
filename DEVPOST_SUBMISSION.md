# MediTime AI

**Healthcare & Environmental**

## Inspiration
A family can be short of one medicine while another sits unused. A changed prescription makes both questions harder. We wanted the family to see which quantities still match the plan before buying more.

## What it does
MediTime AI shows the first scheduled dose that tracked stock cannot cover and estimates what could remain when a matching batch expires. When a prescription and the cabinet disagree, it flags the discrepancy. Users review scanned fields before updating reminders. Insights explains patterns in unanswered alerts.

## How we built it
We adapted our earlier MediTime AI project for Slay Hacks. We reused its offline scanner, family profiles, alarms and local classifier. This edition adds the overview, schedule-based projections, cabinet checks and comparable-day evidence. We used Kotlin, Jetpack Compose, Material 3, Hilt, Room, DataStore, CameraX, bundled Google ML Kit, ZXing, AlarmManager, JUnit and Robolectric. OpenAI Codex assisted design, coding, review, testing and writing. Our demo uses React, Remotion, Manrope, ElevenLabs Adam, FFmpeg and synthetic examples created with Pillow.

## Challenges and lessons
An average daily rate misses gaps between scheduled days. We reused the scheduler and tested sparse courses, partial quantities and snoozed reminders. Cabinet counts can disagree with tracked stock. Withholding an estimate in that case gives the user a concrete record to check. An unanswered reminder also has multiple explanations, so we show evidence without inferring that a dose was missed.

## Limits
This is a prototype with fictional examples. We have not measured actual waste reduction or clinical outcomes.