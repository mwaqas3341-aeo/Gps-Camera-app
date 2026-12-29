---
name: gps-camera-docs
description: Keep the GPS Camera documentation in step with the code. Use after ANY change to the GPS Camera app repository (feature, fix, UI, rename, build or test result), even if documentation is not mentioned.
---
# Update the documents with every change
Do this in the same commit as the change.

1. PROGRESS_MANIFEST.md: add a dated line saying what changed. Tick work only when it is complete.
2. README.md: update features, menu paths, file locations, install steps and limits that the change affects.
3. TESTING.md and COMPATIBILITY.md: update when something was tested or Android support changed.
4. LICENSES.md: update when a library, font, icon set or data source is added or removed.

Rules
- Say "built, not yet phone tested" until the user or a test run confirms it.
- An emulator launch check is not a camera or GPS test.
- Never put tokens, keys or personal details in any document.
- A documents-only commit ends with [skip ci] so that no release is published.
- Check names and menu paths in the code before writing them.
