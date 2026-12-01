# Game Recorder — IR_Khatary

Android screen recorder for gameplay.

## Features
- Android MediaProjection screen capture to MP4 (H.264).
- Optional microphone audio (AAC).
- 15/24/30/60 FPS selection and configurable video bitrate.
- Floating overlay controls for pause/resume and stop.
- Persian/English UI, light/dark theme, social links.
- Recordings are stored under the app-specific Movies/GameRecorder directory.

## Build
GitHub Actions builds a debug APK on pushes to `main` or manual dispatch. Download it from the workflow run's Artifacts section.

## Important platform notes
Android requires the user to approve every screen-capture session. Floating controls require the Android "Display over other apps" permission. Microphone capture records microphone input; internal game audio capture is not included in this initial version. Actual 60 FPS availability depends on the device and Android compositor.
