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
| 4 | GPS engine | Partial | Lat/long (6 decimals), accuracy, weak/old/mock flags, GPS + network, offline | Altitude, bearing, speed, address, timezone, provider, settings, history, loss alert |
| 5 | Photo camera | Partial | Capture; back camera (front only if no back) | Camera switch, flash, exposure, resolution, grid, level, timer, burst, preview/retake; verify tap focus and pinch zoom |
| 6 | Photo watermark | Partial | Coordinates, accuracy, date, time | Logo, officer/school fields, address, templates, settings, **keeping the unmodified original** |
| 7 | Video recorder | Partial | HD or nearest, audio, stamp embedded in video | 1080p, camera switch, torch, pause, timer, storage check, GPS track file |
| 8 | Inspection sessions | Todo | | All |
| 9 | Before/after | Todo | | All |
| 10 | Gallery | Todo | Files save to Pictures/GpsCamera and Movies/GpsCamera | Galleries, filters, share, delete |
| 11 | Map and tracking | Todo | | All, GPX/CSV |
| 12 | Evidence verification | Todo | | IDs, SHA-256, audit log |
| 13 | Reports | Todo | | PDF, CSV, JSON, ZIP, GPX |
| 14 | Security | Partial | No ads, no uploads, no background GPS | PIN, biometric, encrypted database, backup |
| 15 | Database | Todo | | All tables |
| 16 | Branding | Todo | | Name, logo, icon, splash, colours, themes (app still shows "GPS Camera") |
| 17 | Modular structure | Todo | | Code is one file |
| 18 | Testing | Todo | | Phones and emulators |
| 19 | Deliverables | Partial | Source, debug APK | Signed release APK, README |

## Suggested order
1. Phone test of photo, video and GPS stamp.
2. Name, branding and keeping the original photo.
3. Local database and officer profile.
4. Inspection sessions and full watermark fields.
5. Gallery, reports, map, security.
