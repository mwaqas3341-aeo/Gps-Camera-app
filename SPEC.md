# GPS Camera: Consolidated Development Specification
Combines the GeoProof Pro specification (v1) with version 2.0. Where they differ, v2 applies.

## 1. Basics
Android 5.0 (API 21) to 16+, offline first, no login, no Google Play Services requirement. Name: **GPS Camera**, for general use by anyone. No default organisation or officer details; name, organisation, site, reference and logo are all optional.

## 2. Comparison with the current app (version 12)
**Preserve (built):** photo and video with embedded stamp; unmodified original photo; coordinates, accuracy, altitude, time zone; weak, old and mock GPS warnings; saved settings with item on/off, text size, position and background; camera switch and torch; visits with notes and linked media; records and visit CSV; photo SHA-256; labelled icons; in-app updates and signed release.

**Improve:** torch to flash Auto/On/Off; verify tap focus and zoom; add on-screen GPS status; stamp settings become templates plus custom toggles; Details become organisation and school settings.

**Add:** four-section navigation, gallery with recent-photo preview, map, address, templates A/B/C, logo, timer, grid, zoom control, pause/resume, recording duration, quality settings, video location track, Urdu (right to left), themes, accessibility, storage warnings, help and privacy pages.

**Remove or merge:**
| Item | Decision | Reason |
|---|---|---|
| v1 dashboard | Status moves to the camera screen | v2 simple navigation |
| v1 eight sections | Camera, Gallery, Map, Settings | v2 |
| Burst, exposure, level indicator | Dropped | v2: too many camera controls |
| Visits and before/after | Visit button on Camera; review in Gallery | Keep without new sections |
| Reports and exports | Actions inside Gallery and visits | Same |
| PIN, biometric, encrypted database | Optional, off by default | No mandatory login |

**Compatibility notes:** CameraX stays at 1.4.2 for Android 5. Address and map tiles need internet; coordinates never do. Video is saved stamped only, with no unstamped original. A watermark or hash is not proof of authenticity.

## 3. Features
- **Camera:** large photo button, video, switch, flash, zoom, timer 3/5/10 s, grid, date/time, GPS status (Ready, Getting Location, Poor Accuracy, Unavailable), accuracy, recent photo. Warn on poor accuracy; let the user wait or proceed.
- **Video:** pause/resume, duration, quality, audio, location at start and at intervals, safe handling of interruption and low storage.
- **Watermark:** A Standard (logo, date, time, location). B Professional, default (A plus organisation, address, coordinates, accuracy). C Detailed (B plus altitude and map inset when available). Officer and school fields appear when filled. Preview before applying.
- **Gallery:** photos and videos; date, location, type, school/EMIS and visit filters; search; details; original and stamped; favourites; batch share, save and confirmed delete.
- **Map (optional):** capture pins, date filter, open in external map, visit route with GPX/CSV.
- **Inspections:** visit details, observations, findings, follow-up, before/after comparison.
- **Reports:** PDF with photos, findings and signature; CSV, JSON, ZIP, GPX; audit log of capture, export and delete.
- **Settings:** Camera, GPS, Watermark, Storage, Appearance, Language, Help and About.
- **Deliverables:** source, debug and signed APK, icons, user guides in English and Urdu, install, build and update notes.

## 4. Phases
| Phase | Work |
|---|---|
| 1 | Analysis and consolidation (this document) |
| 2 | Navigation, camera screen, icons, settings, templates, name and logo, English/Urdu |
| 3 | Camera and GPS: status, flash, timer, grid, zoom, video controls, address |
| 4 | Gallery, templates on media, database, map |
| 5 | Inspections, before/after, reports, security options, testing on Android 5 to 16 |
| 6 | Final release and user guides |
