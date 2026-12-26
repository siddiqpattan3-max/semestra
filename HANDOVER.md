# Semestra Handover Guide (VS Code + Kilo Code Continuation)

This file summarizes the architecture, current state, verification commands, known issues, and next steps so work can continue seamlessly in VS Code (including Kilo Code).

## 1. Repository & Branch State
- **Remote**: `https://github.com/siddiqpattan3-max/semestra.git` (`main`)
- **Latest Android version**: `versionCode 81`, `versionName 2.71` (`android/app/build.gradle`)
- **Uninitialized submodule folders**: `discipline-study-site/` and `scrollguard/` are separate archived/sibling folders and are not part of the active Semestra build.

## 2. Local Services, Ports & Data Paths
| Component | Command | Port |
|---|---|---|
| Semestra Desktop | `python desktop/semestra_desktop.py` (add `--no-browser` for headless) | `127.0.0.1:47821` |
| Admin Console | `python -m http.server 47825 --bind 127.0.0.1 --directory admin-web` | `127.0.0.1:47825` |
| Task Widget | `python desktop/task_widget.py` | `127.0.0.1:47829` (wake socket) |
| ADB Server | `adb nodaemon server` | `127.0.0.1:5037` |

- **Note on `pythonw.exe` + `http.server`**: Do **not** run `pythonw.exe -m http.server 47825` because `http.server` logs to `sys.stderr` which is `None` under `pythonw` and drops HTTP requests. Use `python.exe` (or redirect stderr).
- **Local PC State Directory**: `%LOCALAPPDATA%\Semestra\`
  - `workspace.json` — local tasks, schedules, alarms, habits, GPA, focus stats, tombstones (`deleted_ids`)
  - `workspace.pre_sync_backup.json` — automatic pre-pull safety backup created before cloud overwrite/merge
  - `session.json` — current Supabase session for Desktop (ignored by git)
  - `desktop_config.json` — theme/wallpaper/sync settings
  - `local_token.txt` — CSRF token (`X-Semestra-Token`) required by `/api/*`
  - `semestra_wallpaper.png` — rendered desktop wallpaper
- **Windows Auto-Wallpaper Task**: `\SemestraAutoWallpaper` (runs every 30 min via `auto_refresh.vbs`; note Power Management is `Stop On Battery Mode, No Start On Batteries`).

## 3. Sync & Data-Safety Architecture
- **Pre-login task preservation (PC)**: `_sync_after_login()` in `desktop/semestra_desktop.py` checks `_has_local_workspace_data(ws)` / `_local_dirty` across `/api/auth/login`, `/api/auth/register`, `/api/auth/session`, and `/api/auth/otp-verify`. When local data exists, it runs `pull_from_cloud(merge_local=True)` + `push_to_cloud()` instead of overwriting local data.
- **Tombstones (bidirectional)**:
  - PC `/api/workspace/save` preserves prior `deleted_ids`, unions incoming `deleted_ids` + newly removed IDs (capped at 400).
  - Android records tombstones in `sync_deleted_ids_v1` on task deletion (`WorkspaceScreens.java`), alarm deletion (`StudyAlarms.delete`), and habit deletion (`DisciplineHabits.remove`).
  - `SupabaseClient.mergeArraysById()` honors tombstones, keeps local precedence on ID collisions, and preserves local no-ID items (deduplicated).
- **Silent conflict merge (Android)**: `SupabaseClient.syncAllSilentIfSignedIn()` merges `tasks_json`, `cards_json`, `alarms_json`, `habits_json`, `schedules_json`, `gpa_subjects_json`, `timetable`, and `focus_stats_json` when `cloudTs != localTs`.
- **Focus history schema**: Both Android (`FocusEngine.dailyHistoryMap`) and PC (`focus_stats_json.history`) use a `{ "YYYY-MM-DD": minutes }` map; `pull_from_cloud()` also normalizes legacy list payloads so neither platform clobbers the other.

## 4. Supabase Backend Status
- **Migrations**: `001` through `011_audit_fixes.sql` have been executed in Supabase SQL Editor.
- **Auth Redirect URL**: `http://127.0.0.1:47821/auth/callback` is configured under **Authentication -> URL Configuration**.
- **Known platform limit**: Supabase **Magic Link / OTP** email template editing (`{{ .Token }}`) is locked on the **Free** plan without custom SMTP, so email sign-in sends a clickable sign-in link (`{{ .ConfirmationURL }}`) which redirects to `/auth/callback` (or can be pasted into the Desktop OTP/Link box).

## 5. Build & Test Commands
```powershell
# Python unit tests (8 tests: sync, login preservation, tombstones, focus history, overdue, wallpaper PNG)
python -m unittest discover -s desktop -v

# JS syntax checks
node --check desktop/web/app.js
node --check admin-web/app.js

# Android Robolectric unit tests + Debug APK
cd android
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
gradle :app:testDebugUnitTest :app:assembleDebug --no-daemon

# Release APK (requires signing keystore configured in android/app/build.gradle if publishing)
gradle :app:assembleRelease --no-daemon
```

## 6. Pending Blockers & Exact Next Steps for VS Code + Kilo Code
1. **Phone ADB Install & Live Verification**: Connect phone via USB (accept **Allow USB debugging**) or Wireless Debugging (`adb connect <IP>:<PORT>`), then run `adb install -r android/app/build/outputs/apk/debug/app-debug.apk` and spot-check Today, Habits/Routine, Alarms, Progress, Focus, Planner, and deletion sync.
2. **Desktop Sign-In Verification**: Confirm Desktop (`http://127.0.0.1:47821/`) is signed into your intended Supabase account so cloud sync matches your phone.
3. **Optional 6-digit Email OTP**: Only editable after configuring Custom SMTP, a Send Email Auth Hook, or Pro plan in Supabase Dashboard.
4. **Release Signing Keystore**: Configure a private release keystore outside git and reference it in `android/app/build.gradle` before running `assembleRelease`.
