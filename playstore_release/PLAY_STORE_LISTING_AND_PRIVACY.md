# Google Play Store Release Package & Listing Guide

## 1. Upload Files & Credentials
- **Package ID (`applicationId`):** `com.crossmath.brain.puzzle`
- **Version:** `1.0.0` (`versionCode = 1`)
- **Signed App Bundle (`.aab`):** `app/build/outputs/bundle/release/app-release.aab` (copied to `playstore_release/CrossMath-v1.0.0-release.aab` after build)
- **Upload Keystore:** `playstore_release/crossmath-upload-key.jks`
  - **Alias:** `crossmath_upload`
  - **Password:** `CrossMath@2026` *(Keep a secure backup of this `.jks` file; Google Play requires the same upload key for future updates.)*

---

## 2. Store Listing Metadata (ASO Optimized)

### English (`en-US` / `en-IN`)
- **App Name (22 / 30 chars):**
  `CrossMath: Math Puzzle`
- **Short Description (78 / 80 chars):**
  `1,050+ offline math & logic puzzles! BODMAS, Cross Equations, Cages & Daily.`
- **Full Description:**
  ```text
  Train your brain anytime, anywhere with CrossMath: Math Puzzle — a fast, 100% offline math & logic puzzle game (~4 MB) packed with 1,050+ handcrafted levels!

  Whether you are a student mastering BODMAS / PEMDAS or a puzzle lover looking for daily mental workouts, CrossMath blends 5 unique puzzle styles into one clean, distraction-free experience:

  5 UNIQUE PUZZLE MODES
  • Cross Equations: Fill interlocking number grids using exact BODMAS / PEMDAS order of operations.
  • Pattern Sigil: Spot the hidden math rule from two worked examples and solve the mystery '?'.
  • Balance Cages: Mini Sudoku-meets-arithmetic logic cages (1–N per row & column).
  • Chain Relay: Follow step-by-step arithmetic paths from Start to Target.
  • Conduit Hybrid: Solve grid equations that feed directly into linked Clue Nodes!

  PLAY YOUR WAY
  • Campaign Worlds: 10 themed worlds with 1,050+ progressive levels & Boss milestones.
  • Daily Challenge: A fresh puzzle every day with Streaks & Streak Freezes.
  • Mastery Endless Run: Test your accuracy with errors hidden until submit.
  • 3-Minute Blitz: Fast-paced score attack.
  • Weak-Spot Practice (Zen): Untimed drills targeting your trickiest math topics.

  BUILT FOR EVERYONE
  • Available in English, हिन्दी (Hindi), and ગુજરાતી (Gujarati).
  • 4-Step Smart Hints (Step 1 is always free).
  • Dark Mode, Large Text accessibility, and tactile chimes.
  • 100% Offline & Privacy-First: Zero tracking, zero forced sign-in.
  ```

### Hindi (`hi-IN`)
- **App Name (22 / 30 chars):**
  `CrossMath: गणित पहेली`
- **Short Description (74 / 80 chars):**
  `1,050+ ऑफ़लाइन गणित पहेलियाँ! BODMAS, क्रॉस ग्रिड, दैनिक चैलेंज और प्रैक्टिस।`

### Gujarati (`gu-IN`)
- **App Name (23 / 30 chars):**
  `CrossMath: ગણિત કોયડા`
- **Short Description (76 / 80 chars):**
  `1,050+ ઓફલાઇન ગણિત કોયડાઓ! BODMAS, ક્રોસ ગ્રિડ, દૈનિક ચેલેન્જ અને પ્રેક્ટિસ.`

---

## 3. Category, Tags & Contact
- **Category:** Game → Puzzle (or Educational)
- **Tags:** Math puzzle, Crossmath, Logic puzzle, Brain training, Offline game, BODMAS
- **Content Rating:** Everyone / PEGI 3 (No violence, no gambling, no user-generated content)

---

## 4. Google Play Data Safety Form Answers
- **Does your app collect or share any of the required user data types?** → **No**
- All level progress, streaks, badges, and daily history are stored **100% locally** on the user's device via SQLite (`glyphgrid_local.db`) and `SharedPreferences`.
- *(Note: When you later integrate AdMob SDK, update Data Safety to declare Advertising ID / Device ID collected by Google Mobile Ads SDK.)*

---

## 5. Privacy Policy (Ready to Host on GitHub Pages / Google Sites)
```text
Privacy Policy for CrossMath: Math Puzzle

Last updated: December 21, 2026

CrossMath: Math Puzzle ("the App") is built with an offline-first, privacy-first design.

1. Data Collection
We do NOT collect, store, or transmit any personal information (such as your name, email address, phone number, location, or contacts) to external servers.

2. Local Storage
All game progress, puzzle states, streak calendars, settings, and preferences are stored locally on your device using Android's standard SQLite database and SharedPreferences. You can clear all local progress anytime from Settings -> Reset Progress.

3. Permissions
- POST_NOTIFICATIONS (Optional): Used only if you enable the opt-in Daily Practice Reminder.
- RECEIVE_BOOT_COMPLETED: Used only to restore your opt-in Daily Practice Reminder after your device restarts.

4. Children's Privacy
The App contains no personal data collection and is safe for all ages.

5. Contact
For questions, contact: sooryavanshi598@gmail.com
```

---

## 6. Release Notes (`v1.0.0`)
```text
• Launch release of CrossMath: Math Puzzle!
• 1,050+ offline levels across 5 puzzle modes + Daily Challenge, Mastery, 3m Blitz & Weak-Spot Practice.
• Full support for English, हिन्दी (Hindi), and ગુજરાતી (Gujarati).
• BODMAS / PEMDAS visual bars, 4-step Smart Hints, Dark Mode & Large Text accessibility.
```
