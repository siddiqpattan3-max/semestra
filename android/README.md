# Engineerly / Discipline for Android

Version 2.28 (`versionCode 38`, package `com.scrollguard.focus`) is an engineering-first study and focus app for Android 8+. The visible brand is Engineerly; earlier names were ScrollGuard and Discipline. Build with `gradle :app:assembleDebug`; the debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Updating the same package preserves the existing local profile.

## Main areas

- **Engineering (primary home):** today's timetable, next lab and deadline prompts, subjects, syllabus, library and useful links. Two launcher-only widgets are available from the home-screen widget picker. **Today's classes** switches to tomorrow after the last class ends; on a holiday it holds that date, names the holiday and shows the next actual class day. **Today's study tasks** lists unfinished overdue work first and then tasks due today, hides completed/future tasks, refreshes immediately when tasks change, and opens the Planner when tapped.
- **Discipline (second area):** focus timer, progress, strict sessions, app protection, scroll awareness and study schedules. The focus dashboard comes first; the smaller academic summary follows it.
- **Engineering:** choose state, institution, stream, scheme, and semester; then browse subjects, syllabi, references, official attendance, an editable/importable timetable, personal books and notes, useful links, and a configurable HTTPS study catalog. A reviewed college setup code/link can configure the profile, timetable, holidays and service endpoints. The supplied VTU AIML semester 3 timetable is prefilled only for its matching profile. The three zero-byte PDFs in the supplied semester-3 folder were not bundled.
- **Planner (opened from a button, not a bottom tab):** subject-linked tasks and exams with due dates, priorities, checklists and repeat options; named weekly study windows, a seven-day calendar and holidays; simple manual spaced-review cards. The supplied VTU AIML semester 3 profile imports the photographed Sep–Dec 2026 college-calendar holidays once: red Fridays, marked first/third Saturdays and the named holidays. Sundays, test days and green event days remain class days. Imported dates are editable under **Calendar & holidays → Manage saved holidays**. Earlier single schedules and tasks are migrated locally.
- **Insights:** focus minutes by subject, detected short-video/blocked-action estimates, and local progress. Counts are not a reliable viewing history.
- **Settings:** academic profile, schedule and protection settings, accessibility/usage access, detector-rule updates, optional focus Do Not Disturb, Quick Settings tile instructions, diagnostics, setup help, and portable backup/restore. Schedules can optionally require Wi-Fi or a named Wi-Fi. The backup includes private offline library files and selected local settings. It excludes the local phone number, login state, API endpoints and runtime locks. Make older document-provider links offline before exporting a complete backup. Restore saves `before-restore.zip` as a rollback archive in app-private storage.

Manual attendance percentages were deliberately removed. **Official attendance** opens an installed college attendance app, an HTTPS attendance portal, or both. Only the selected package name/HTTPS address is stored; Engineerly never stores the college password, scrapes the portal or invents attendance percentages.

The library copies selected PDF, Office, text, image and EPUB files to private app storage (up to 100 MB each). Imported files can be categorized by subject and tags, marked as favorites, searched, and opened offline. The built-in PDF reader keeps page position and supports bookmarks and subject-linked page notes. Reading positions and bookmarks survive portable backup/restore, including remapped private file addresses. Removing an imported item also removes its private copy when no other item references it; it never deletes the original source document. Local text notes can be edited in the app; invalid input keeps the editor open so a draft is not lost. No personal file is uploaded automatically.

The optional AI screen sends a question to an owner-configured HTTPS endpoint only when Ask is tapped. It has no embedded model or key, and it cannot give answers until a working backend is connected. The request includes the question, academic profile, a citation request, library metadata and bounded local text-note content. PDF page citations still require server-side extraction/indexing; the app does not pretend that metadata alone grounds an answer.

## Blocking and power use

User-enabled Android Accessibility is required for selective Reels/Shorts/Spotlight blocking. Instagram, YouTube (including the configured ReVanced package), and Snapchat have per-app Shorts-only or whole-app rules. A focus phase or active study schedule can block selected other apps while allowing user-selected important apps. Shorts opened from the home feed are considered when the viewer can be recognized. Instagram Search/Explore can optionally allow one Reel and return on a detected viewer swipe. A non-interactive overlay can show estimated unblocked viewer swipes. Usage Access is optional for daily app time and launch-count limits. Validated HTTPS detector rules can add resource IDs after social-app layout changes without downloading executable code.

Android and the social apps expose accessibility events after the UI changes. Therefore an unwanted video may appear briefly, the next video may appear before Back runs, or a new app layout may escape detection. The app cannot guarantee tamper-proof, zero-frame blocking, and it cannot turn Accessibility back on if Android disables it. Normal feed content should not trigger a whole-app exit in Shorts-only mode. Actual device behavior must be checked on the current phone and current social-app versions.

Strict Focus captures its lock setting when a timed session starts: Stop, Pause and manual app breaks remain disabled even if the saved preference changes, and a strict Pomodoro keeps the focus allowlist enforced during its automatic breaks. A confirmation explains the lock before starting. This is deliberate self-control friction, not device administration: on a personal phone, Android must still let the owner disable Accessibility, force-stop or uninstall Discipline. True uninstall prevention and kiosk lock require a college-managed device-owner/DPC deployment and are not implemented in this personal-device build.

The service responds to accessibility events and screen/clock transitions instead of polling constantly. It uses no persistent foreground service or wake lock. The focus timer updates once per second only while a session is active. Widget and reminder alarms are infrequent and inexact to save power; Android may delay them. On Android 13+, reminders also need notification permission. Some phones require allowing background operation or restricted Accessibility settings manually.

## Offline course pack and links

The included VTU AIML semester 1/2 pack has 30 validated PDFs (syllabi, model papers, notes and manuals), with source mapping in `app/src/main/assets/study/catalog.json`. The bundled reader renders one PDF page at a time. Other course profiles may use the HTTPS catalog or personal subjects. VTU links include [scheme and syllabus](https://vtu.ac.in/en/b-e-scheme-syllabus/), [model question papers](https://vtu.ac.in/en/model-question-paper-b-e-b-tech-b-arch/), [exam notices](https://vtu.ac.in/en/category/examination/), [results](https://results.vtu.ac.in/), and the independent [VTU Adda](https://vtuadda.com/).

The default public catalog is `https://discipline-vtu-study-portal.siddiqpattan4.chatgpt.site/api/catalog`. A different HTTPS URL can be saved in Settings. Refresh is manual. A response has `subjects` (`code`, `name`, optional `syllabusUrl`, `materials`) and `links` arrays. The owner manages uploads through the website; catalog and uploaded-file links are publicly readable. There is no user account sync or cloud backup of private library files.

## Verification

Run `gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` from this directory. The unit tests cover schedule migration/boundaries, tasks and repeats, holidays, review intervals, focus subject credit, backup, widget rollover, editor validation, and screen creation. See `qa/verification.md` for the latest test record and device-test status, and `qa/feature-coverage.md` for implemented features and remaining gaps.

## Handoff: original requirements and decisions

This section is intentionally detailed so another AI can continue without asking the user to repeat the project history.

### Product requirements

1. Android app like Regain: block endless short-form video while keeping normal social-media use available.
2. Cover Instagram Reels, YouTube Shorts and Snapchat Spotlight, including short videos opened from a home feed.
3. Add study/focus mode, schedules, tasks, usage timers, low-battery behavior and selected important side apps.
4. Focus mode is a separate timed page. Strict sessions disable Stop, Pause and manual breaks while keeping the allowlist enforced through automatic breaks.
5. Accessibility setup appears initially/when needed and remains available from Settings. The user must still be able to disable Accessibility or uninstall on a personal phone.
6. Login UI should support phone number, password and Skip; real backend authentication remains future work.
7. Engineering Study must ask state, university/college, stream and year/semester, save the profile and allow changes in Settings.
8. Start with VTU: subjects, syllabus, books, notes, model papers, exam-result links and useful third-party links such as VTU Adda.
9. Upload/import books and notes, categorize them by subject, organize them offline, and provide an AI question screen backed by a configurable server.
10. Show today’s timetable, tomorrow’s labs, lab-record/signature reminders and subject-specific deadlines.
11. Provide two Android launcher widgets: today’s classes and today’s unfinished study tasks. Widget setup belongs in Android’s home-screen picker, not inside the app.
12. Use the supplied AIML Semester 3 timetable and academic-calendar images. Do not show timetable entries on saved holidays; show a useful holiday state in the widget. Remove “Project” entries as requested.
13. Use the college’s attendance app/website instead of a manual tracker. Never store college credentials or fabricate percentages.
14. Build a future college discussion/material-sharing room with authenticated backend access.
15. Present the product like a large branded organization: systematic dashboard, consistent design tokens, readable cards, clear navigation, useful empty states and limited scroll.

### Prompt chronology

- The project started as an HTML prototype request, with an explicit instruction not to build an APK yet; later the user asked for native APK builds.
- The user asked for a Regain-like Android focus app with short-video blocking, study mode, schedules, tasks, usage timer and low battery use.
- Instagram, YouTube and Snapchat became the fixed target apps. Home-feed Reels/Shorts/Spotlight were explicitly included.
- The interface was changed from long scroll to slide-style pages. Focus mode became a separate page with a timer and selected side apps.
- Login was requested at launch with phone/password/Skip; backend login was deferred.
- A left-side Engineering Study area was requested for syllabus, materials, uploadable books/notes, subject organization and university links. The current implementation uses Engineering sections and Settings, with the same data model.
- The folder `D:\collage\New folder (2)` and `1year eng\sem 3` were supplied for classification. Validated course assets were bundled; zero-byte semester-3 PDFs were excluded.
- The supplied AIML Semester 3 timetable image became the reviewed timetable profile. “Project” entries were removed.
- Academic-calendar images became saved Sep–Dec 2026 holiday dates. Marked Fridays, first/third Saturdays and named holidays were imported; Sundays, test days and green event days remain class days unless explicitly marked.
- The class widget was corrected to switch after the last class rather than waiting for midnight. On holidays it shows the holiday and next actual class information instead of timetable entries.
- A second widget was added for unfinished tasks due today/overdue.
- A Sites/InfinityFree-backed public catalog/upload portal was requested. The current public catalog is `https://discipline-vtu-study-portal.siddiqpattan4.chatgpt.site/api/catalog`; catalog and uploaded-file links are public by design in this release. Private library files are not cloud-synced.
- Attendance was first considered as a manual tracker, then rejected. The manual `AttendanceTracker` class and its test were removed. The current “Official attendance” screen lets the user choose the installed college app and/or paste its HTTPS portal.
- The college was inferred as AITM Bhatkal, Karnataka, VTU-affiliated. The public AITM site is linked, but no attendance-login URL was verified, so no unverified portal is hardcoded.
- Strict focus was repeatedly requested. The session captures its strictness when started, locks Stop/Pause/manual breaks, and keeps the allowlist through automatic breaks. It is self-control friction, not device administration.
- The user repeatedly reported Accessibility being off, USB disconnects and missed blocking. Android can disable the service after updates/reinstalls; live checks require reconnecting/unlocking and re-enabling Accessibility.
- Wireless debugging was attempted with IP/port and temporary pairing codes. Old pairing codes must not be reused.
- Whole-app blocking versus Shorts-only blocking, Snapchat misses and YouTube Shorts misses were reported. Detector behavior is heuristic because social-app layouts change; reproduce on the current app versions and update validated detector rules.
- The home screen was later judged unattractive. Version 2.28 is the current branded-dashboard baseline, with compact course header, visible workspace tabs, stronger actions and clearer class card.
- The latest user request was to move the project to another AI/app. This README is the project handoff.

### Known limits

- Accessibility detection cannot guarantee zero-frame blocking, perfect recognition across every social-app layout or tamper-proof behavior.
- A video may appear briefly, a changed layout may escape recognition, or Back may run after the next item begins. Normal feeds should not trigger whole-app exit in Shorts-only mode; use logs and current-device reproduction for regressions.
- Usage Access is optional. Android 13+ reminders need notification permission. Some OEMs require background/auto-start exceptions.
- Do not store college passwords, scrape attendance, claim metadata-only AI answers are grounded, or silently upload personal books.
- Public catalog links are intentional for this release. Add authenticated storage and per-college permissions before hosting sensitive documents.
- True uninstall prevention/kiosk mode needs a managed-device/device-owner/DPC deployment and is not part of this personal-phone build.

## Important files

- `app/src/main/java/com/scrollguard/focus/MainActivity.java` — main slide UI, dashboard, Engineering, Focus and Settings.
- `app/src/main/java/com/scrollguard/focus/WorkspaceScreens.java` — Planner, calendar, insights, backup, Official attendance, diagnostics and help.
- `app/src/main/java/com/scrollguard/focus/GuardService.java` — Accessibility service and protection lifecycle.
- `app/src/main/java/com/scrollguard/focus/DetectorRules.java` — validated remote detector rules.
- `app/src/main/java/com/scrollguard/focus/EngineeringPlanner.java` — academic profile, subjects, timetable and reminders.
- `app/src/main/java/com/scrollguard/focus/WorkspaceData.java` — tasks and holidays.
- `app/src/main/java/com/scrollguard/focus/TodayClassesWidget.java` — class widget, rollover and holiday logic.
- `app/src/main/java/com/scrollguard/focus/TodayTasksWidget.java` — study-task widget.
- `app/src/main/java/com/scrollguard/focus/WorkspaceBackup.java` — portable ZIP backup/restore.
- `app/src/main/assets/study/catalog.json` — bundled catalog metadata.
- `app/src/test/java/com/scrollguard/focus/WorkspaceTest.java` — unit/UI coverage and home preview generation.
- `app/build.gradle` — `versionCode 38`, `versionName '2.28'`.
- `../discipline-study-site/` — public catalog/upload portal source/package.

## Build, install and live-test

From `D:\out projects\deciplain\android`:

```powershell
gradle.bat testDebugUnitTest lintDebug assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

USB install:

```powershell
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Wireless install:

```powershell
adb pair PHONE_IP:PAIRING_PORT
# enter the one-time code displayed by Android
adb connect PHONE_IP:ADB_PORT
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

After installation, verify Engineering profile selection, today/tomorrow/holiday widgets, task-widget refresh, Instagram Search/Explore and home-feed blocking, YouTube Shorts, Snapchat Spotlight, strict-focus allowlist/lock, Official attendance launch, and backup/restore. Test today, the next class day, a saved holiday and a date/time rollover.

## Safe continuation prompts

- “Inspect the current Android project and improve one screen at a time; preserve package ID, preference keys, backup format and widget provider IDs.”
- “Connect this exact AITM attendance app/URL as a profile-specific Official attendance shortcut; never store credentials.”
- “Run the live phone matrix for Instagram, YouTube and Snapchat and fix only reproducible detector failures.”
- “Add authenticated college discussion rooms to the website/backend while keeping public catalog links separate from private library files.”
- “Prepare a signed release build only after live Accessibility, widget, holiday and strict-focus checks pass.”
