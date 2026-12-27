# GeoProof Pro: Progress Manifest

Professional GPS Camera & Field Documentation. Last updated: 26 Dec 2026.
Update this file with every change.

Status: **Built** = in the APK, not yet phone tested. **Partial** = some of it. **Todo** = not started. **Tested** = confirmed on a phone (none yet).

## Base
- Minimum Android 5.0 (API 21), target 36. Not yet tested on Android 5 or 6; photo and video stamp need a check there.
- Kotlin, Android Views, CameraX 1.4.2, no Google Play Services.
- Debug APK built by GitHub Actions (artifact `GpsCamera-apk`).

## Modules
| # | Spec section | Status | Done | Remaining |
|---|---|---|---|---|
| 3 | Dashboard | Todo | | All |
| 4 | GPS engine | Partial | Lat/long, accuracy, altitude, weak/old/mock flags, offline | Bearing, speed, address, settings, history, loss alert |
| 5 | Photo camera | Partial | Capture, camera switch, torch | Exposure, resolution, grid, level, timer, burst, preview/retake |
| 6 | Photo watermark | Partial | Saved settings (Conota style): item on/off, text size, top/bottom, background; details entered once; original kept | Logo, address, templates, colours, order |
| 7 | Video recorder | Partial | HD or nearest, audio, stamp embedded in video | 1080p, camera switch, torch, pause, timer, storage check, GPS track file |
| 8 | Inspection sessions | Partial | Start, title, observations, findings, follow-up, complete; photos and videos linked; CSV export | Visit list and review, inspection type field, database |
| 9 | Before/after | Todo | | All |
| 10 | Gallery | Todo | Files save to Pictures/GeoProof and Movies/GeoProof | Galleries, filters, share, delete |
| 11 | Map and tracking | Todo | | All, GPX/CSV |
| 12 | Evidence verification | Partial | Photo ID, SHA-256 of original and stamped | Video hashes, audit log |
| 13 | Reports | Partial | Photo records CSV export | PDF, JSON, ZIP, GPX |
| 14 | Security | Partial | No ads, no uploads, no background GPS | PIN, biometric, encrypted database, backup |
| 15 | Database | Todo | | All tables |
| 16 | Branding and design | Partial | App name, app icon, camera layout with icons and shutter, orange and charcoal | Logo, splash, light theme |
| 17 | Modular structure | Todo | | Code is one file |
| 18 | Testing | Todo | | Phones and emulators |
| 19 | Deliverables | Partial | Source, debug APK | Signed release APK, README |

## Suggested order
1. Phone test of photo, video and GPS stamp.
2. Name, branding and keeping the original photo.
3. Local database and officer profile.
4. Inspection sessions and full watermark fields.
5. Gallery, reports, map, security.


## Phone test results (26 Dec 2026)
- **Tested:** photo saved as original and stamped copy; officer, designation, Markaz, tehsil, district, coordinates, accuracy (4 m), altitude and time correct on the stamp.
- **Tested (older build):** video has the stamp embedded and an audio track. Repeat on the current build.
- Not yet tested: school/EMIS/visit type, Export, camera switch, torch, offline use, Android 5.

## Phases
| Phase | Work | Status |
|---|---|---|
| 1 | Camera core: photo, video, GPS stamp, original kept, settings, camera layout, in-app updates, signed release | Built; update publishing needs setup |
| 2 | Gallery: photos and videos, filters, search, metadata, share, delete, favourites | Next |
| 3 | Database, officer profile, inspection sessions, before/after | Visits partly built |
| 4 | PDF reports, CSV, JSON, ZIP, GPX, evidence hashes and audit log | CSV and photo hashes built |
| 5 | Dashboard, GPS engine extras, map and route tracking, camera extras | Todo |
| 6 | PIN, biometric, encrypted database, logo and themes, testing on Android 5 to 16 | Todo |
- To test: 32-bit (ARM32 / x86) phone, photo and video (no ABI filter in the build).
