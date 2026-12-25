# Discipline verification history

## Version 2.24, 21 November 2026 — engineering-first product hierarchy

- Engineering Hub is now the default launch destination and first navigation tab. Discipline is the second main area for focus, blocking and digital wellbeing; Insights remains third. The app name and icon are unchanged.
- The Discipline page now leads with its focus dashboard and places the compact academic summary beneath it. Back navigation, swipe order, onboarding completion and workspace return paths now resolve to Engineering as the product home; Quick Settings focus entry still opens Discipline directly.
- Updated the product identity to “Engineering Success Platform” while keeping the Discipline brand. Live phone checks confirmed both primary screens, selection states and layouts.
- Automated verification passed 27 Robolectric tests with zero failures/errors; APK assembly and lint passed with zero lint errors. Version 2.24/code 34 was installed in place on the Vivo V2060 without clearing its saved data.
- Debug APK: 20,732,406 bytes, SHA-256 `1ABB1F895C8F7DB57897F50B561661DC863200BF27726351013266276FA4CA1A`.

## Version 2.23, 21 November 2026 — organization-grade visual system

- Reworked the app shell into a consistent Student Success Platform identity: new launcher mark, compact product app bar, visible protection state, contextual page labels, stronger page hierarchy, unified surface/elevation tokens and a polished dark navigation system.
- Rebuilt Engineering navigation as accessible horizontally scrollable section chips instead of five compressed equal-width buttons. Engineering and focus heroes now use branded gradient surfaces; onboarding, widgets, cards, buttons, settings footer and diagnostic identity use the same visual language.
- Followed current Android guidance on consistent components, clear hierarchy, touch targets and adaptive horizontal content. Existing functional navigation and safety behavior were preserved.
- Automated verification passed 27 Robolectric tests with zero failures/errors; APK assembly and lint completed with zero lint errors. Version 2.23/code 33 was installed in place on the Vivo V2060, preserving its profile and data. Live Today and Engineering Hub screens were visually inspected with no clipping or fatal exception in the checked log window.
- Debug APK: 20,929,958 bytes, SHA-256 `0D4E0D272B7A1621AB2BB051D62946F35F6BEF5BCE4B99419BEA2FDE195481D2`.

## Version 2.22, 21 November 2026 — college rollout and focus controls

- Added optional focus-session Do Not Disturb with explicit Android policy access and automatic restoration, including restart/stale-session recovery; a launcher-safe Quick Settings tile; daily app launch-count limits; and Wi-Fi-conditioned study schedules.
- Added profile-scoped attendance tracking with percentage, safe-miss and target calculations; reviewed timetable CSV/JSON import; college setup codes/deep links for profile, timetable, holiday and endpoint configuration; and a Setup & help checklist.
- Added validated HTTPS detector-rule updates for social-app layout maintenance. AI requests now include bounded local text-note content and library source metadata while clearly requiring backend PDF indexing for page-level citations.
- Automated verification passed 27 Robolectric tests with zero failures/errors. Fresh standalone runs passed 19 viewer-classification and 15 short-video-session checks. APK assembly passed; lint reports zero errors and 64 warnings.
- Debug APK: 20,927,532 bytes, version 2.22/code 32, SHA-256 `D80CEFC0FC20CAC2AB760EE9C3F8ACEE0BBC84675B1471FB1F519A0F4EA5CB76`. Physical-device installation and smoke-test status is recorded at handoff; automated detector checks are not proof of every current social-app route.
- Installed 2.22/code 32 in place over wireless ADB on the Vivo V2060; Android retained the original first-install date and existing academic profile. Live screenshots confirmed the holiday-aware Today card, new Settings entries, Engineering library actions and Attendance screen. The process stayed alive and no matching fatal exception appeared in the checked log window. Accessibility and Usage Access were off/default after installation, so social blocking and usage/launch limits were not claimed as live-tested in this pass.

## Version 2.21, 21 November 2026 — immutable Strict Focus

- Strictness is now captured when a timed session starts. Turning off the saved preference cannot unlock that running session; Stop, Pause and manual app breaks remain disabled until its timer completes. Strict Pomodoro sessions also retain the selected-app allowlist during automatic breaks.
- Added a start confirmation that clearly states what is locked and keeps emergency calls, selected important apps and essential Android safety screens available. It also states the safety boundary: an ordinary personal-device app cannot prevent its owner from disabling or uninstalling it.
- Automated verification passed 24 Robolectric tests with zero failures/errors, including strict-session immutability, natural cleanup and strict Pomodoro-break enforcement. APK assembly completed. Lint generated a report with zero errors and 62 warnings; Gradle then timed out writing its separate optional problems report.
- Version 2.21/code 31 was installed in place over wireless ADB on the Vivo V2060; the saved academic profile remained present. Settings rendered the new strict-session explanation and the 2.21 footer correctly, the app process remained alive, and no matching fatal exception appeared in the checked log window. A clean-launch QA force-stop caused this Vivo to turn the Accessibility service off, so strict allowlist enforcement was not claimed as live-tested and must be manually re-enabled before blocking works again.
- Final debug APK: 20.9 MB, SHA-256 `555B9A10683CC344DE6690BA95A7CD70B2AC322F168D74256458F3E46EE9EA88`.

## Version 2.20, 21 November 2026 — study-task widget

- Added a separate launcher-only **Today's study tasks** widget. It shows unfinished overdue tasks first and tasks due today, marks overdue/high-priority rows, excludes completed and future work, supports resizing, and opens the Planner when tapped. Task edits, completion/reopening, deletion, profile changes, restore, midnight, date/time changes and the low-power periodic fallback all refresh it.
- Automated verification passed: 22 Robolectric tests with zero failures/errors, including task-widget filtering; `:app:assembleDebug` and `:app:lintDebug` passed; the existing 19 viewer-classification and 15 short-video-session checks also passed.
- Version 2.20/code 30 was installed over wireless ADB on the Vivo V2060. Vivo's widget picker displayed both Discipline entries with their descriptions and valid 4×2 metadata. The task-widget intent opened the Planner live and no app crash appeared in the checked log window.
- Wireless ADB pairing and the normal connection endpoint were confirmed on the current Wi-Fi. The endpoint port can change after reconnecting or toggling Wireless debugging.

## Version 2.19, 21 November 2026 — widget rollover fallback

- Fixed a live issue where the class widget remained on Friday after the phone crossed midnight into Saturday, even though the in-app Today page had changed correctly. The widget now repairs itself whenever Discipline resumes and has Android's coalesced 30-minute widget fallback in addition to the one-shot midnight alarm and date/time broadcasts.
- Installed version 2.19/code 29 and verified the live widget displayed `Today · Sat, 21 Nov`, `Third Saturday holiday`, and `Next class day: Sun, 22 Nov`. The app, widget and calendar all agreed on the date.
- The Vivo build denied ADB permission to change the system clock, and also denied shell-sent protected date/time broadcasts. Automatic network time was restored and confirmed on. Date branches remain covered by the automated tests; this is not a claim that a manual clock change was performed live.
- Read-only live navigation opened Today, Planner, Calendar, Engineering, Insights and Settings without a crash. Android Accessibility was off, so this session did not constitute a new live Reels/Shorts/Spotlight enforcement test.

## Version 2.18, 20 November 2026 — academic-calendar update

- Added a one-time, editable holiday import for the selected supplied VTU AIML semester 3 / 2025 profile only. It uses the student's photographed Sep–Dec 2026 college calendar: every Friday in the visible term, marked first/third Saturdays, and the named Ganesh Chaturthi, Mahalaya Amavasye, Mahanavami/Ayudha Pooja, Vijayadashami, Valmiki Jayanthi, Kannada Rajyotsava, Naraka Chaturdashi, Balipadyami/Deepavali and Christmas dates. It does not generalize these rules past 30 December 2026.
- Exam days (27–29 October and 21–23 December) and green event days were deliberately left as working/class days. Sundays remain class days because the supplied weekly timetable explicitly includes Friday/Sunday classes.
- Holidays now suppress the timetable and next-day lab-record prompt across the app, reminder logic and widget. The widget keeps the holiday visible rather than switching away at midnight and shows the next actual class day. Calendar settings can add or remove saved dates; a removed imported date stays removed.
- Automated verification: 21 Robolectric tests passed with zero failures/errors, including the holiday profile scope, named and recurring dates, non-holiday exam/event dates, removal persistence, widget rollover and lab-prompt suppression. `:app:assembleDebug` and `:app:lintDebug` also passed.
- Installed version 2.18/code 28 as an in-place update on the Vivo V2060 (Android 13). At 19:29 IST on Friday 20 November, the live home widget showed `Holiday — no classes`, `Friday holiday`, and `Next class day: Sun, 22 Nov`; it no longer showed Saturday's timetable. The phone's Accessibility service was off during this UI check, so this is not a new social-blocking check.
- Restored the app's focus length to 25 minutes, removed the temporary Calculator focus-app allowance, restored USB stay-awake to off, and removed the temporary phone-side UI/screenshot files.

## Version 2.16, 19 November 2026 — resumed audit

Additional fixes: keep the library editor and draft open on invalid input/save failure; remove a newly created private file if a full library rejects the import; retain the subject when saving a page note from a bundled PDF. These build on the 2.15 changes below. Version code is 26.

Automated: `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passed. All 16 Robolectric tests pass (0 failures/errors), including library editor validation/correction, widget day rollover/deadlines, reader-state backup remapping, and the earlier workspace cases. Fresh standalone runs pass 19 viewer-classification checks, 15 short-video-session checks and the focus-timer checks. Lint reports no errors and 58 warnings (50 text-localization, 4 hardcoded text, 3 SDK/dependency version and 1 data-extraction-rule warning); this is not a warning-free or production-readiness claim.

APK: `app/build/outputs/apk/debug/app-debug.apk`, 20,704,315 bytes, version 2.16/code 26, SHA-256 `F12DCB6D0BC436111E992F033BAD3E77BCCFFCD02B2BD1885CA5C1C1816CFAFB`. The temporary local social-screen capture was deleted; only intentional app QA screenshots remain.

Device status at this resume: ADB lists no devices, and Windows Plug and Play reports no present Android/Vivo/ADB/MTP device. The user has been asked to reconnect and authorize USB debugging. **2.16 has not been installed or live-tested.** Do not treat automated detector checks as proof that every current social-app screen is blocked. See `feature-coverage.md` for the feature audit and remaining physical-device checklist.

## Version 2.15 and earlier connected checks, 19 November 2026

- 2.15/code 25 built with all 15 then-current Robolectric tests and lint passing, and was installed as an update on the Vivo V2060, Android 13. Local data was retained.
- 2.15 added PDF reading-state backup/remapping, imported PDF note subject linkage, focus-profile reset before a new session, disabled reminder alarm cancellation, responsive widget/deadline text and simplified Today/Engineering/Insights navigation.
- The 2.15 Today screen was visually inspected; screenshot `discipline-2.15-home.png` contains only this app.
- On 2.14 earlier in the same connected session, official YouTube Home stayed usable; entering its Shorts tab triggered the app's recorded `Back from video` action and returned to YouTube Home, not the launcher. The blocker source was unchanged for 2.15 and 2.16. This is one observed route, not complete Shorts coverage.
- A home-feed Shorts attempt was inconclusive because the foreground changed independently. ReVanced, floating counter, selected focus apps, launcher-widget rendering and notification delivery remain unverified in this session.
- Instagram and Snapchat were not installed at the last connected inventory. Official YouTube was 21.30.209; ReVanced was 20.14.43.
- Accessibility was enabled and bound during the successful Shorts-tab check. Avoid `uiautomator dump` during blocking tests: it temporarily suppressed other Accessibility services on this phone and introduced misleading disconnect/reconnect evidence. Use screenshots and app-specific diagnostics instead.
- Android exit history recorded repeated user-requested force stops initiated by Vivo's `com.vivo.abe`, not a demonstrated Java app crash. Discipline's battery mode was changed from Optimized to Unrestricted through Android settings. This addresses a recorded failure cause but does not establish overnight reliability.
- Notifications were off at the last check; enabling and testing actual reminder delivery is still pending.
- USB stay-awake was temporarily enabled for testing (original setting 0). The phone disconnected before final cleanup: restore it to 0 and remove `/sdcard/discipline-ui.xml` and `/sdcard/discipline-test.png` when reconnected. Do not remove user files or clear app data.

## Version 2.14, 19 November 2026

This was the earlier pre-device-test record, superseded by the connected-session findings above. This release adds the planner/calendar, named schedules, offline library copies, PDF study tools, subject progress, insights, protection diagnostics, and portable backup/restore. The version 2.0 checks below remain historical.

Automated status: `:app:testDebugUnitTest`, `:app:assembleDebug`, and `:app:lintDebug` all passed. The Robolectric suite has 14 passing tests covering schedule transitions and migration, tasks/repeat, holidays, reviews, subject focus credit, offline-file cleanup, backup validation/round-trip, and screen inflation. Standalone detector checks previously passed 19 viewer and 15 session cases. The version 2.14 APK is 20,870,452 bytes.

Device status at the time of this older entry: the phone was not yet available for install/live checks. Later 2.14/2.15 findings are recorded above; the older status is not the latest device state.

## Historical version 2.0 checks

Verified on the connected Vivo V2060, 13 November 2026.

- Debug APK: version code 9, version name 2.0; installed as an update to `com.scrollguard.focus`.
- Android build and lint completed successfully. Existing non-fatal localization/SDK warnings remain.
- 17 standalone detector regression checks passed, including count-first control labels, YouTube native viewer IDs, feed controls, and transient Reels selection.
- The final installed app's Accessibility service was enabled and bound, with no other Accessibility blocker bound during the final checks.
- Instagram Reels tab: the app recorded “Instagram feed tab” and stayed inside Instagram. A home-feed “keep watching” entry was also returned with Back during device testing.
- YouTube Shorts entry and a Short opened from the home feed triggered this app's own blocking actions and stayed inside YouTube.
- Normal home-feed controls and the Shorts preview grid are not sufficient viewer evidence by themselves.
- Home, Study, Tasks, Settings and Focus were visually inspected on the phone. The focus test session was stopped; the app was left on Today with protection connected.
- Snapchat is not installed on this phone, so its Spotlight behavior has not been verified live.

Retained screenshots show only this app. Temporary social-feed, lock-screen and Settings captures were removed after testing.
