# IconViewer

Android application for inspecting installed application icons and reproducing launcher icon-rendering stages.

## Current scope

- Enumerate installed launchable applications.
- Inspect the original application drawable and its intrinsic properties.
- Preview source, fixed-edge crop, contain, cover, circular mask and rounded-square mask.
- Report bitmap dimensions, density, alpha bounds, transparency and drawable class.
- Copy the technical report to the clipboard.

## Rendering research

The rendering pipeline is being built against the implementation in [toxictrace/Supernova](https://github.com/toxictrace/Supernova), not against guessed behavior.

Supernova is licensed under GNU AGPL v3. This project retains that license for code derived from it. Original diagnostic UI and independent code are identified separately in source comments.

## Build

Open the project in Android Studio or run:

```bash
./gradlew assembleRelease
```

The CI workflow publishes `app-release.apk`.
