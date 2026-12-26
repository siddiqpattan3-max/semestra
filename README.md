# Semestra

Cross-device engineering companion for VTU/college students — Android app, Windows Desktop companion, floating Quick-Task Widget, live Desktop/Phone Wallpaper Engine, Admin Console, and Supabase + Tigris backend.

## Components
- **Android App (`android/`)**: Java Android app (`com.scrollguard.focus`, `minSdk 26`, `targetSdk 35`, `versionName 2.71`, `versionCode 81`) with Today hub, Planner/Exams, VTU Timetable, Study Focus (Pomodoro/Stopwatch/Soundscapes/App Shield), Routine & Sleep Tracker, Strict Puzzle Alarms, SGPA & CIE, Attendance/Results portals, Cloud PDFs, Community & DMs, and home-screen widgets.
- **PC Desktop Companion (`desktop/semestra_desktop.py`)**: Local Python + Edge/browser web app on `http://127.0.0.1:47821` with bidirectional Supabase cloud sync, local AI assistant, and Wallpaper Studio.
- **Floating Task Widget (`desktop/task_widget.py`)**: Always-accessible Tkinter Quick-Task Widget (`127.0.0.1:47829` single-instance wake) that syncs with `workspace.json` / Desktop `47821` and updates the live wallpaper.
- **Wallpaper Engine (`desktop/wallpaper_engine.py`)**: Renders 3-column PC desktop wallpaper (Personal Tasks, Future Tasks & Exams, Today's Schedule + Tasks) and 1080×2400 phone wallpaper export, plus Windows scheduled task `\SemestraAutoWallpaper`.
- **Admin Console (`admin-web/`)**: Static web admin portal served locally on `http://127.0.0.1:47825` for user management, contribution approvals, Tigris PDF management, community/feed/story moderation, and campus life items.
- **Supabase Backend (`supabase/`)**: PostgreSQL migrations `001`–`011` and Edge Functions (`create-upload`, `complete-upload`, `download-document`, `delete-document`).

## Quick Start (Windows / VS Code)

### 1. Run Desktop Companion, Task Widget & Admin Console
```powershell
# Desktop Companion (http://127.0.0.1:47821)
python desktop/semestra_desktop.py

# Floating Task Widget
python desktop/task_widget.py

# Admin Console (http://127.0.0.1:47825)
python -m http.server 47825 --bind 127.0.0.1 --directory admin-web
```
Or use `desktop/Launch Semestra Desktop.bat` and `desktop/Launch Semestra Widget.bat`.

### 2. Run Automated Tests
```powershell
# Desktop, Widget & Wallpaper Python tests (8 tests)
python -m unittest discover -s desktop -v

# Frontend JS syntax checks
node --check desktop/web/app.js
node --check admin-web/app.js

# Android Robolectric unit tests & Debug APK build
cd android
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
gradle :app:testDebugUnitTest :app:assembleDebug --no-daemon
```

### 3. Install Debug APK on Android via ADB
```powershell
adb devices -l
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```
