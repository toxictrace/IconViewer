# IconViewer

Android diagnostic application for installed application icons.

## Rendering engine

The rendering pipeline is ported from [Supernova](https://github.com/toxictrace/Supernova), source revision `0f1c50d43378962f4de29969668ad896159241c0`.

The port includes the original shape geometry, adaptive and legacy rendering, legacy tile/disc/logo detection, baked-backing extraction, edge decontamination, glass panes, and shadow rendering.

Available shapes: SYSTEM, CIRCLE, SQUIRCLE, ROUNDED_SQUARE, SQUARE, TEARDROP, HEXAGON, PEBBLE, VESSEL, PENTAGON, HEXAGON_ROUNDED, HEPTAGON, OCTAGON, CROP, FLOWER, PLATFORM, CUSTOM.

Legacy modes: OFF, AUTO, ON.
Glass modes: OFF, FROSTED, CLEAR, SMOKED.

The app displays all shape previews, compares all Legacy and glass modes, and reports Drawable/Bitmap properties, transparency bounds, and renderer classification.

## License and attribution

This project is distributed under GNU AGPL v3. Rendering source derived from Supernova remains under the same license. The full license text is in [LICENSE](LICENSE).

The renderer port is in `app/src/main/java/com/toxictrace/iconviewer/render/`. Upstream source: https://github.com/toxictrace/Supernova/tree/main/app/src/main/java/com/supernova/launcher/data

## Build

GitHub Actions publishes the signed `app-release.apk` artifact.
