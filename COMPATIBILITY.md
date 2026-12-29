# Compatibility report (29 Dec 2026)

Minimum Android 5.0 (API 21), target API 36.

| Feature | Android |
|---|---|
| Camera, video, GPS stamp, offline map | 5.0 and newer |
| Saving to the GeoProof folder | 5-9 by file path, 10+ by MediaStore |
| Runtime permission prompts | 6.0 and newer |
| Fingerprint unlock | 9 and newer (PIN on older) |
| Automatic light/dark | Phones with a system dark mode |

## Testing status
- The build succeeds in GitHub Actions.
- Recording, flash/torch, repeat taps and location-off were checked on one phone (v49).
- Later features are not yet phone tested.
- Android 5.0 and 9 emulators: the app installs and opens. Camera, GPS and saving on real Android 5-9 phones are untested.
