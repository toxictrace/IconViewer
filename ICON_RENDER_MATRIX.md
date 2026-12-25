# Icon rendering decision matrix

Source: `toxictrace/Supernova`, branch `integration/upstream-v0.3.0`.
Reference: `app/src/main/java/com/supernova/launcher/data/IconRenderer.kt`.

## Classification priority

1. `mappedIcon == true`: mapped icon-pack entry.
2. Otherwise, `packSelected == true`: generated icon-pack entry.
3. Otherwise, adaptive source drawable: system adaptive icon.
4. Otherwise: system single-layer icon.

The source category takes priority over the drawable class. An adaptive drawable from an icon pack remains a pack source.

## Source and layer matrix

| Source category | Source background | Source foreground/artwork | Iconback | Iconmask | Iconupon | Algorithm |
|---|---|---|---|---|---|---|
| System adaptive | Present | Present | None | None | None | Native `render()`; editable composition exposes both source layers |
| System adaptive | Present | Missing | None | None | None | Background only |
| System adaptive | Missing | Present | None | None | None | Foreground only |
| System adaptive | Missing | Missing | None | None | None | Native source path; no synthetic layer |
| System single-layer | Not applicable | Whole drawable | None | None | None | Native `render()`; editable composition treats source as foreground |
| Mapped pack AdaptiveIconDrawable | Present only when Android exposes it | Present only when Android exposes it | First declared back, if present | Applied if present | Drawn if present | Extract real Android layers; compose pack decorations independently |
| Mapped pack single-layer drawable | Not separately available | Whole mapped drawable | First declared back, if present | Applied if present | Drawn if present | Keep source intact; compose pack decorations independently |
| Generated pack entry | Not extracted | Artwork without Android adaptive mask | First declared back, if present | System shape only, except the System+iconback special path | Drawn if present | `renderPackIcon()` |
| Standalone pack artwork | Not applicable | Whole artwork drawable | None | None | None | `renderPackArt()` |

## Generated icon-pack matrix

| Shape | Iconback | Iconmask | Plate | Artwork |
|---|---|---|---|---|
| System | Present | Any | Iconback is tinted and drawn full-frame | Circular crop; iconupon above; mask bypassed |
| System | Missing | Present | No generated plate | Circular crop; mask cuts complete composition |
| System | Missing | Missing | Dominant-color plate | Circular crop |
| Custom | Present | Ignored | Iconback fitted to selected shape | Circular crop; selected shape clips composition |
| Custom | Missing | Ignored | Dominant-color plate | Circular crop; selected shape clips composition |

## Editable composition conditions

- System adaptive background and foreground are independently optional.
- Missing system adaptive layers are skipped.
- Custom shapes enlarge the system adaptive background using Supernova's legacy shape-fill scale.
- System and mapped icons keep the native Supernova System shape unclipped.
- Mapped AdaptiveIconDrawable exposes its actual Android Background and Foreground independently.
- A mapped single-layer drawable remains intact; it is not split by pixel heuristics.
- Iconback, Iconmask, and Iconupon remain independent appfilter decoration resources.
- Mapped iconback, iconmask, and iconupon are independently optional.
- Generated artwork is never extracted as system adaptive layers.
- Generated entries use the first iconback only.
- Generated System icons use the dedicated iconback branch only while the iconback layer is enabled.
- The generated System pack-mask branch is active only while the iconmask layer is enabled.
- Generated System icons with iconmask and no iconback use the pack mask as the outer silhouette.
- Generated custom-shape icons do not use the pack iconmask.
- Missing decoration layers do not suppress available layers.
- User enablement, order, scale, and offsets apply to available editable layers.
- Default settings route through the matching native Supernova renderer.
- The editor, main list, and diagnostics call `renderComposition()`.
- Editor source-layer cards use the same source sizing and adaptive-mask rules as the renderer.

## Verification boundary

This matrix documents source-level routing. A successful build confirms compilation only.
Visual correctness requires image-level verification for every applicable row.
