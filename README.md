# GPS Camera
Photos and videos stamped with location, date and time. For Android 5.0 and newer. No login.

## Install
Download [GPSCamera.apk](https://github.com/mwaqas3341-aeo/Gps-Camera-app/releases/latest/download/GPSCamera.apk), open it and allow installing from this source. Allow camera, location and microphone.

**Update:** the app shows **Update available**, or use Settings > About > Check for update. Install over the old app. Do not uninstall, or records and settings are lost.

## Features
**Camera**
- Photo and video with front or back camera, pinch zoom
- Flash (Off, On, Auto) and torch on the camera screen
- Long press to change exposure by dragging
- Under Options: timer, grid, exposure, level. Under More: Burst 5, additional notes, route mapping, files
- Optional review after a photo (Keep, or Delete and retake)

**Stamp**
- Coordinates, accuracy, address, date and time, your own details and notes
- Templates with preview; font, colour, size, width and position
- Default logo or your own (square PNG, 512 × 512, transparent)
- Logo inside the stamp (left or right), in any corner, or off
- Weak, old or mock location warnings

**Route mapping**
- Start, Stop, place name and saved routes; records with the screen off
- Route map, stops and CSV export

**Gallery, maps and records**
- Stamp a photo already on the phone (Stamp photo button on the camera screen), with calendar and clock pickers for the date and time
- Stamp screen (Live location or Time now button): live or chosen place, place name, date and time, decimal or degree coordinates. Stamps with a chosen or typed place or time carry no mark, so a stamp alone does not show where or when a photo was taken
- Phone gallery or in-app gallery with search, favourites and nearby photos
- Drawing on photos, visits
- Google Maps, and an offline map of Pakistan with photo and video pins
- Export to CSV, PDF and KMZ
- ZIP backup (records, logs, settings; not photos) and restore of records and logs

**Security**
- PIN, with fingerprint on Android 9 and newer
- SHA-256 fingerprints of photos and videos, audit log

**Look**
- English and Urdu (Noto Nastaliq), light and dark screens, animations with an off switch
- A live stamp preview in settings that reflects the logo size, position, text, colour and template you choose
- A review screen after each photo with Share, Keep and Delete-and-retake

## Where files are saved
Photos: `Pictures/GPS Camera`. Videos: `Movies/GPS Camera`.

## Report an issue
Use **Report an issue** in the app. No account is needed. Reports are public and appear in [FEEDBACK.md](FEEDBACK.md), so do not include personal details.

## Limits
- A stamp or hash is not proof that a photo is genuine.
- The offline map covers Pakistan only. Route map tiles need internet.
- Exported reports are in English.

## For developers
Kotlin, CameraX, Mapsforge. Each push to `main` builds a signed release through GitHub Actions.
[Progress](PROGRESS_MANIFEST.md) · [Testing](TESTING.md) · [Compatibility](COMPATIBILITY.md) · [Licences](LICENSES.md)
