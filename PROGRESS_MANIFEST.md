# GPS Camera: Progress Manifest

Professional GPS Camera & Field Documentation. Last updated: 29 Dec 2026.
Update this file with every change.

Status: **Built** = in the APK, not yet phone tested. **Partial** = some of it. **Todo** = not started. **Tested** = confirmed on a phone.

## Base
- Minimum Android 5.0 (API 21), target 36. Not yet tested on Android 5 or 6; photo and video stamp need a check there.
- Kotlin, Android Views, CameraX 1.4.2, no Google Play Services.
- Debug APK built by GitHub Actions (artifact `GpsCamera-apk`).

## Current status (29 Dec 2026)
Built = released, not fully phone tested. This table replaces the older module table; the log below is history.

| Area | Built | Remaining |
|---|---|---|
| Camera | Capture, switch, flash, torch, timer, portrait lock, grid, zoom, exposure, level, burst, photo quality and shape | None listed |
| Video | 480p-1080p, audio, stamp, pause, GPS track | None; stamped video only is fine |
| Stamp | Templates, logo, text, fonts, colours, order, drag and resize | Default logo |
| Gallery and records | Phone gallery, in-app gallery, visits, before/after, routes | Database |
| Map | Online and offline map with pins | None listed |
| Export | CSV, PDF, KMZ, ZIP backup with JSON | None listed |
| Security | PIN, fingerprint (Android 9+), photo and video hashes, audit log | None listed |
| Design | Themes, Lucide icons, bottom bar, animations | Full Urdu, shutter blades, other animations |
| Release | GitHub Actions signed release APK, README | Compatibility, test reports |

## Phone test results (26 Dec 2026)
- **Tested:** photo saved as original and stamped copy; officer, designation, Markaz, tehsil, district, coordinates, accuracy (4 m), altitude and time correct on the stamp.
- **Tested (older build):** video has the stamp embedded and an audio track. Repeat on the current build.
- Not yet tested: school/EMIS/visit type, Export, camera switch, torch, offline use, Android 5.

## Phases
See `SPEC.md`. Phase 1 (analysis) done; phase 2 built, awaiting phone test.

- To test: 32-bit (ARM32 / x86) phone, photo and video (no ABI filter in the build).


## Phase 2 (27 Dec 2026), not yet phone tested
- Built: Camera, Gallery, Map, Settings bar; GPS status line; templates Standard, Professional, Detailed, Custom; logo chosen in Settings; organisation text; Urdu for main screen and part of Settings; name "GPS Camera".
- Basic for now: Gallery opens the last photo in the phone's viewer; Map opens the current location in a map app (both get full screens in phase 4).
- Remaining: Urdu for menus, messages and all switches; template preview; default logo file.

- Built (27 Dec): in-app gallery replaces opening the phone viewer: photos, videos, originals, share, delete, details. Remaining: date/location filters, search, favourites, batch actions. Shows only files saved by this installation on Android 10+.

- Built (27 Dec): options to keep the original photo (default on) and to stamp videos (default on). Remaining: saving a video both stamped and unstamped from one recording.

## Phase 3 (27 Dec 2026), not yet phone tested
- Built: flash Off/Auto/On, torch, timer 3/5/10 s, grid, zoom slider, video pause/resume and duration, address on the stamp (needs internet), weak-GPS warning before photos.
- Remaining: video and photo quality choice, location track during video, capture sound and vibration, low-storage warning.

## Phase 4 (27 Dec 2026), not yet phone tested
- Built: gallery search (school, EMIS, visit, date), favourites (long press), share all shown, photo details with location and hash; map screen with photo pins and date filter (OpenStreetMap, needs internet).
- Remaining: database, video pins and video details, location-based filter, visit routes, GPX.

- Built (27 Dec): offline map inside the app (Mapsforge, OpenStreetMap Pakistan file, about 190 MB, downloaded once) with capture pins; video records for details, search and map; GPX export of capture points. Phase 4 remaining: database, location filter, visit routes.

- Changed (27 Dec): the Gallery button opens the phone gallery; the in-app gallery (search, favourites, details, GPX) is under Settings.

- Changed (27 Dec): CSV is the only export; GPX and the Settings entry to the in-app gallery removed.

- Changed (27 Dec): Settings is a full screen with sections (officer and school, watermark, photo and video, language, about); custom switches show only for the Custom template.

## Phase 5 (27 Dec 2026), in progress, not yet phone tested
- Built: before and after photos in a visit, past visits list, side-by-side comparison.
- Remaining: PIN lock, visit routes, database, testing on Android 5 to 16. PDF report: to be confirmed (only CSV export requested).

- Changed (27 Dec): general-purpose app. No education defaults; neutral labels (site, reference, area). Offline map still covers Pakistan only.

- Changed (27 Dec): Details button holds live GPS information and all optional details (moved out of Settings); top status line removed (icon colour shows GPS state, line appears only while recording); timer menu Off/3/5/8/10 s; exported CSV opens after saving.

- Changed (27 Dec): zoom slider replaced by round level buttons (1x, 2x, 5x, wide where supported) and pinch zoom; not yet phone tested.

- Changed (27 Dec): photo timer countdown is a large full-screen number; not yet phone tested.

- Changed (27 Dec): personal details (including new Department) can be entered and saved in Settings as well as in Details; not yet phone tested.

- Built (27 Dec): video quality 480p/720p/1080p; project name and notes with show/hide switches, on photo and video stamps and in CSV; not yet phone tested.

- Built (27 Dec): draw on a photo (pen, arrow, measurement, circle, text; saved as a copy), quick project/notes box on camera, project/reference/notes in file name, coordinate formats (decimal, N/E, DMS, UTM), compass direction, PDF report (latest 60 photos) and KMZ export. None phone tested.

- Changed (27 Dec): Gallery replaces the Visit button (Visits and Offline map are under More); bigger icons; map button is now Open Google Maps. Waiting for Conota screen recordings from the owner.

- Built (27 Dec): Gallery button shows a thumbnail of the latest photo or video; not yet phone tested.

- Built (27 Dec): compact corner stamp (four positions), text colour, logo size, background darkness; not yet phone tested. Next: camera screen layout, stamp order and captions, photo options, first-start setup. Own icons only.

- Changed (27 Dec): camera screen has Options (side panel), project name bar with GPS dot, and Settings on top; Gallery, Video, Photo, Google Maps at the bottom; lower navigation row removed. Not yet phone tested.

- Fixed (27 Dec): Gallery button no longer lets Android open Google Photos; you pick the gallery app once (change it in Settings). Not yet phone tested.

- Built (27 Dec): stamp line order, captions on/off, stamped photo quality, 4:3 or 16:9, best or fast capture, first-start setup. Orientation lock not added (screen stays portrait). Not yet phone tested.

- Built (27 Dec): optional app PIN (locks after one minute away) and in-app user guide in English and Urdu; not yet phone tested. Remaining: visit routes, database, orientation lock, full Urdu, testing on Android 5 to 16.

## Additional requirements (28 Dec 2026), not yet phone tested
| Requirement | Status |
|---|---|
| Project name and notes not permanently on the camera screen | Built: bar removed; in Options |
| "Details" replaced by "Additional notes" | Built (personal details stay in Settings; live GPS by tapping the GPS dot) |
| Ask: notes in the stamp or as text on the picture | Built |
| Adjust text size, colour and position | Built: sliders with live preview |
| Full route mapping with automatic stop times | Built: background tracking with notification, stops of 3 min or more, distance, map (online), CSV export |

- Phone test (28 Dec): stamp with logo and note on picture confirmed working.
- Built (28 Dec): tap the note or stamp on the camera screen to adjust it; drag the note to move it; project and notes clear when the app is closed. Not yet phone tested.

- Built (28 Dec): tap the note or stamp for a selection box with a resize handle; 10 system fonts; colour circles instead of dropdowns. Not yet phone tested.

- Fixed (28 Dec): update check no longer depends on the rate-limited GitHub API; Check for update button under Settings > About.

- Built (28 Dec): Send feedback under Settings > About (message with app version and phone model, sent through an app the user picks). A fixed developer address is not set yet. Not yet phone tested.
- Built (28 Dec): shutter sound (switch in Settings), vibration on capture, low-storage warning.

## Phase 6: phone test checklist (mark each when confirmed)
- [ ] Update prompt and Check for update
- [ ] Photo with stamp, note and logo; original kept
- [ ] Video with stamp; pause and resume
- [ ] Gallery button opens the chosen app, with thumbnail
- [ ] Tap, drag and resize text; fonts and colours
- [ ] Route with a stop of 3 minutes or more, screen off
- [ ] PDF, KMZ and CSV export
- [ ] Drawing on a photo
- [ ] Offline map download and use in airplane mode
- [ ] PIN lock, Urdu, Send feedback
- [ ] Android 5 to 7 phone; 32-bit phone

- Built (28 Dec): side handle changes the width of the note and stamp; text wraps automatically. Not yet phone tested.

- Built (28 Dec): feedback opens a WhatsApp chat with the developer; GPS track saved for each video (More > Video GPS tracks, CSV); README with install and update steps. Not yet phone tested.

- Built (28 Dec): feedback can be posted to GitHub Issues (public, needs a GitHub account) or sent on WhatsApp.

- Changed (28 Dec): WhatsApp feedback replaced by a GitHub feedback form; entries are collected in FEEDBACK.md by a workflow. Not yet tested.

- Built (28 Dec): Feedback button on the camera screen with a label; coloured feedback, settings, map and switch icons. Not yet phone tested.

## Premium UI upgrade (started 28 Dec 2026)
Decisions: enhance, no rebuild; minimum Android 5.0; no Rive (size); Lucide icons (replaces "own icons only"); bottom bar Camera, Gallery, Map, Settings; Gallery still opens the chosen gallery app; Material Components 1.13.0 if needed.

| Step | Work | Status |
|---|---|---|
| 1 | Fix false states and saving | Tested on phone (v49); Android 5-9 untested, no device |
| 2 | Split MainActivity into camera, video, GPS, stamp | Built (v50), not yet phone tested |
| 3 | Light/dark themes, Lucide icons, bottom bar | Built (v51), not yet phone tested |
| 4 | State-based animations with off switch | Built (v52), not yet phone tested |
| 5 | GitHub Actions build and phone tests, incl. Android 5 | Todo |

Step 1 changes: Stop and REC appear only after recording starts; torch/flash report a camera without flash; no repeat capture while one is running; shutter sound reused and released; Android 5-9 saves into the GeoProof folder; "Location off" state.

Step 1 phone checks:
- [x] Record, pause, stop
- [x] Torch and flash on front and back cameras
- [x] Tap Photo repeatedly
- [x] Turn location off, then on
- [ ] Android 5-9: photo and video appear in GeoProof folders

- Added (29 Dec): exposure control and level line under Options; not yet phone tested.
- Added (29 Dec): burst of 5 and feature-request page feedback.html (app Feedback button opens it); not yet phone tested.
- 29 Dec: "Feedback" renamed "Report an issue"; form has Submit only, saves to Supabase table gpscamera_reports (Integrated Dashboard), copied to FEEDBACK.md every 30 min; not yet phone tested.
- 29 Dec: Report an issue is now a form inside the app with Submit; not yet phone tested.
- 29 Dec: long press on the preview shows a brightness line (drag up or down); not yet phone tested.
- 29 Dec: optional photo review (Keep, or Delete and retake; log entry stays) and video hashes added to the CSV export; not yet phone tested.

## Still not built (29 Dec 2026)
- Stamped and plain video copy: dropped, stamped video only is fine
- Default logo
- Database
- Full Urdu, remaining animations
- Testing report

ZIP backup (More menu) and audit log were added on 29 Dec; not yet phone tested. Portrait lock was already in place. v53 onward needs phone testing.

Camera screen layout (29 Dec): Flash (Off/On/Auto menu) and Torch sit on the preview under Report an issue. Options shows Timer, Grid, Exposure, Level and More; More opens a panel with Burst, Additional notes, Route and Files. Not yet phone tested.

## Completed (29 Dec 2026, latest)
- [x] Restore from ZIP backup (More > Files > Restore backup): records and logs, keeps a .bak copy
- [x] Fingerprint unlock on the PIN screen, Android 9 and newer
Both built, not yet phone tested.
- [x] Blue pins for videos on the offline map (start point of each video)
- [x] "Photos taken near me (500 m)" filter in the in-app gallery
Both built, not yet phone tested.
- [x] Stamp template preview in Settings
- [x] Dark start screen
- [x] Licence report (LICENSES.md)
Preview and start screen built, not yet phone tested.
- [x] Urdu for the Files menu, timer and exposure choices, and stamp/photo settings choices (built, not yet phone tested). Gallery, maps and reports are still English.
- [x] Shutter iris and tab icon animations (built, not yet phone tested)
- [x] Compatibility report (COMPATIBILITY.md)
Urdu for gallery, maps and reports is left until the end, as requested.
- [x] Urdu for the in-app gallery and offline map screens (built, not yet phone tested). PDF and other reports remain English.
- [x] Noto Nastaliq Urdu for Urdu text on screens (built, not yet phone tested). Popup menus and the photo stamp keep their current fonts.
- [x] App icon (lens pin) and default stamp logo (viewfinder); logo fills stamp height; position: in stamp left/right, any corner, or none; upload size hint. Built, not yet phone tested.
- [x] APK is now GPSCamera.apk and releases are titled GPS Camera. GeoProofPro.apk is still attached so older installs can update.
- [x] Save folder renamed to GPS Camera (Pictures and Movies). Older files stay in GeoProof.

## Status (29 Dec 2026, after v70)
- [x] Developer phone test of v70: reported everything OK (see TESTING.md)
- [x] Remaining labels and messages translated to Urdu (not yet tested)
- [x] Testing report (TESTING.md)
- Stamp logo stays left of the text by default
- Not planned for now: database, plain video copy. Reports stay in English.
- Open: Android 5-9 testing
- [x] "Route" renamed "Route mapping"; opens a popup (Start, Stop, Add place name, Saved routes) on the camera screen. Built, not yet phone tested.
- [x] Emulator check: the latest APK installs, opens and keeps running on Android 5.0 (API 21) and 9 (API 28)
- [x] Full README.md
- [x] Documentation skill added (.claude/skills/gps-camera-docs)

Rule: every change updates this manifest and README.md in the same commit.

## Next updates (30 Dec 2026)
- [x] Stamp a gallery photo, with editable coordinates and time. Stamp is always marked ADDED LATER. Built, not yet phone tested.
- [ ] Stamp a gallery video (needs video re-encoding)
- Live camera location and time are not editable.
- [x] Live location, Time now and Stamp photo buttons on the camera screen. "Added later" mark removed for unchanged photo data; a mark stays when the user sets place or time. Built, not yet phone tested.

## Task list (30 Dec 2026)
Done (built, not yet phone tested unless noted)
- [x] Editable coordinates and time
- [x] Stamp a gallery photo, button on the camera screen
- [x] One Stamp screen (from the developer's screenshots): Live/Chosen place, place name, Use where I am now, Now/Chosen date and time, coordinate format
- [x] "Added later" mark removed for unchanged photo data
- Changed later in the repository: chosen or typed place and time are no longer marked on the stamp

Open
- [ ] Stamp a gallery video
- [ ] Phone test of v73 onwards
- [ ] Test on a real Android 5-9 phone
- [x] Stamp screen: location boxes now use the same light look as the date and time buttons; headings readable. Built, not yet phone tested.
- [x] Stamp a gallery photo: date and time are now picked with the calendar and clock dialogs instead of being typed. Built, not yet phone tested.
- [x] Professional UI/UX refresh: shared design system (colours, rounded surfaces, buttons, section cards, status colours) applied across the camera screen, settings, stamp screen, gallery, map, route, visits, offline map and annotate screens, in light and dark themes. Built, not yet phone tested.
- [x] Capture review screen: every photo opens a Share / Keep / Delete-and-retake dialog after capture. Live watermark preview: the settings stamp preview now updates live when logo size, position, text size, colour, template, background darkness, captions or field toggles change. Built, not yet phone tested.
