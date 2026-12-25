# Feature coverage and remaining work

Audited through 21 November 2026 against the requests available in this conversation and the Android source. This is not a claim of exact Regain feature parity or that every feature has been tested on a physical phone. Version 2.24 makes Engineering the primary product area and Discipline the second focus/wellbeing area, on top of the organization-grade visual system and college-rollout features.

## Implemented in the Android app

| Area | Available functionality | Verification boundary |
| --- | --- | --- |
| Navigation | Today, Engineering and Insights tabs; Blocking and Planner open through buttons; settings/profile separate | 2.15 Today visually checked; workspace screen inflation automated |
| Focus | Timer, stopwatch, Pomodoro rounds/breaks, immutable strict timed sessions, selected important apps, optional DND, Quick Settings tile, dedicated session page, subject/task focus credit | Strict lock, cleanup and break logic tested; DND requires separate Android access; current phone allowlist test pending |
| Protection | Per-app Shorts-only/whole-app rules for Instagram, YouTube/ReVanced and Snapchat; viewer recognition includes home-feed entries | Official YouTube Home allowed and Shorts-tab Back action observed on 2.14, same detector code as 2.15/2.16; other current paths pending |
| Explore exception | Optional one-Reel rule limited to Instagram Search/Explore; detected viewer swipe returns | Session regressions pass; Instagram absent at last phone inventory |
| Counting | Estimated unblocked short-video count, count-only mode, floating display and local insights | Logic implemented; actual floating counter test pending; not an exact viewing history |
| Limits and schedules | Daily social-app usage and launch-count limits, multiple named weekday/overnight windows, Wi-Fi conditions, overlaps and temporary pauses | Schedule boundaries/migration tested; Usage Access needed for limits; named Wi-Fi may require location permission/services |
| Academic profile | State, institution, stream, scheme and semester saved; editable in settings; reviewed setup code/link and timetable CSV/JSON import | Curated institution list, not a complete college directory; setup codes require an owner HTTPS service |
| Attendance | Per-subject present/absent counts, percentage, target and safe-miss guidance | Local manual tracker; it is not connected to college attendance systems |
| Subjects and files | VTU materials, subject books/notes, local uploads with categories/tags, favorites, search, offline copies and useful links | Offline-file removal and backup tests pass; course files were inspected in earlier work; no new document audit in this resume |
| Reader | Page navigation, resume, bookmarks, subject-linked page notes | Reader state backup round-trip tested; latest bundled-note subject change needs device smoke test |
| Timetable | Editable weekly classes; Today/next class; holidays; Project removed from the supplied profile | Holiday and widget date tests pass |
| Widgets | Launcher-picker-only class and study-task widgets; class card switches after the last class and respects holidays; task card shows overdue/today work | Both widgets rendered in Vivo's picker; filtering/date logic tested; Android may delay inexact updates |
| Tasks | Subject deadlines, priority, checklists, repeats, completed list, exams/revision planning | Migration, profile isolation and repeat logic tested; phone CRUD flow pending |
| Reminders | Configurable daily notification for due/overdue work and next-day lab record/signatures | Permission and enable switch required; notifications were off at last phone check; delivery not verified |
| Reviews and progress | Manual spaced-review cards, daily goal, focus minutes by subject, local insights | Review interval and single-credit tests pass |
| Backup | Portable ZIP with private files and selected settings; reader state remapped; rollback archive before restore | Valid/invalid archive and round-trip tests pass; ZIP is not encrypted |
| Diagnostics/power | Protection health, validated detector-rule updates, local issue report, event-driven bounded scanning, no permanent wake lock, infrequent alarms | Vivo force-stop evidence found; app battery set to Unrestricted earlier; overnight survival not established |
| Website catalog/AI connection | Configurable HTTPS public catalog and question/answer endpoint; owner upload portal from earlier work | End-to-end website/upload/AI service not retested here; AI is not a bundled working model |
| Entry/profile | Skippable local phone profile | No real login/password authentication or account sync; UI must not be mistaken for secure authentication |

## Bugs corrected in the latest work

- Portable backups now retain PDF page positions/bookmarks after private file addresses change.
- Changing semester no longer starts a new focus session with stale previous-profile credit.
- Disabled/unauthorized reminders cancel their previously scheduled alarm.
- Widget sizing reduces clipping and shows relevant deadline/lab text where space permits.
- Library validation preserves the draft; a failed full-library import removes only its newly created private copy.
- Both imported and bundled PDF notes retain their subject.
- Today was simplified and redundant Planner/protection controls removed from the primary navigation.
- Strict Focus can no longer be weakened after it starts, and strict Pomodoro breaks no longer release the app allowlist.
- Focus DND now restores after completion and recovers from stale/restarted sessions; timetable/holiday imports are validated before application.

## Valuable features not completed now

| Feature | What is still needed |
| --- | --- |
| Reliable live behavior across all three social apps | Current Instagram/Snapchat installs and phone access; version-specific viewer/swipe checks; ongoing regression maintenance |
| Guaranteed instantaneous/tamper-proof blocking | Not guaranteeable by this ordinary Accessibility-based app; Android can disable or force-stop it and third-party layouts can change. Uninstall blocking/true kiosk mode requires a college-managed device-owner/DPC deployment, not a BYOD Accessibility workaround. |
| Guaranteed exact counts or overnight survival | Accessibility exposes incomplete events; extended physical-device tests and manufacturer-specific power behavior checks required |
| Grounded AI answers citing uploaded books | Authenticated backend, PDF extraction/indexing, model service, privacy/retention controls and evaluations |
| Real login and cross-device sync | Backend authentication, recovery, authorization, conflict resolution and encrypted cloud backup |
| Automatic timetable/syllabus import from images | OCR plus a correction/review workflow; not currently implemented |
| Full PDF highlighting, handwriting and text search | Annotation/text extraction engine and device memory/performance validation |
| Complete university/course coverage | Verified syllabus datasets and appropriately licensed files; the current list does not supply every college's materials |
| Calendar integration and assignment feeds | Explicit account connection/permissions and provider integration; current calendar is local |
| Production distribution | Release signing, privacy policy, accessibility disclosure review, compatibility/security testing and store submission; current APK is debug-signed |

## Remaining physical-device checklist

1. Re-enable Accessibility after the clean-launch QA force-stop, then verify 2.21 remains enabled/bound after ordinary app and screen transitions.
2. YouTube normal feed, Shorts tab, home-feed Short, ReVanced; Instagram/Snapchat when installed.
3. Count-only overlay during swipes, then restore Shorts blocking.
4. Brief focus session: selected Calculator allowed, unselected YouTube blocked, normal behavior restored afterward.
5. Task/checklist completion, file import/note validation, PDF bookmark/page note and subject association.
6. Additional launcher sizes, post-last-class rollover and permitted reminder delivery.
7. Screen-off/unlock and extended background survival; inspect only this app's exit/crash records.
8. Restore temporary USB stay-awake setting to its original value (0); remove only test artifacts; leave no active test focus or changed test rules.
