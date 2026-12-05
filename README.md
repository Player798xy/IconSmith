# IconSmith (Beta)

An on-device Android icon pack compiler and studio (`v1.4.0 Beta`) built with Kotlin and Jetpack Compose. Converts installed app icons into unified **Classic**, **Dot Matrix**, or **Glyph Line** icon packs directly on your phone — with no servers, accounts, or cloud processing.

> **Beta Notice:** IconSmith is currently in **beta**. Icon extraction, edge smoothing, style presets, and launcher workflows are under active development and will continue to improve in upcoming updates.

- **Latest Release:** [GitHub Releases](https://github.com/Player798xy/IconSmith/releases/latest)
- **Live Website:** [player798xy.github.io/IconSmith](https://player798xy.github.io/IconSmith/)

## Features

- **Three rendering styles** (`IconStyleRenderer.kt`):
  - **Classic:** Extracts foreground silhouettes with tonal shading and optional monochrome/tinted fallback for complex artwork.
  - **Dot Matrix:** Samples icon luminance across an adjustable circular dot grid (`15x15` to `33x33`).
  - **Glyph Line:** Renders uniform anti-aliased outlines via sub-pixel distance fields (`AA-EDT`), with an optional Classic fallback toggle for dense or photographic icons.
- **Per-app Inspector:** Customize any individual app with its own style, fill/glyph swatches (or custom hex color), 3D depth toggle, icon/glyph scaling, contrast, frame/inner shape (`Circle`, `Squircle`, `Rounded`, `Full Bleed`), or export a single `512px` PNG or home-screen shortcut.
- **Direct on-device export:**
  - **`sideload` flavor:** Compiles `512px` PNG drawables, `appfilter.xml`, compiled resources (`resources.arsc`), and a binary `AndroidManifest.xml` into an installable v2/v3-signed icon pack APK (`IconSmith Auto Pack`, package `com.iconsmith.autopack`), plus ZIP export.
  - **`play` flavor:** Exports ready-to-import `512px` PNG + `appfilter.xml` ZIP bundles, single `512px` PNGs, and pinned home-screen shortcuts without `REQUEST_INSTALL_PACKAGES`.
- **Clean APK resource loading:** Reads adaptive foreground, monochrome, and background layers straight from installed packages rather than cropped launcher caches.
- **Selected-app diagnostic export:** Unlockable debug sheet (`?` menu -> tap version 5 times) lets you pick specific apps from the grid to export side-by-side comparison PNG sheets and reports.

## Launcher Compatibility

Built-in step-by-step instructions in the **How to apply** sheet (`?` button) cover:
- **Custom Launchers:** Nova, Niagara, Lawnchair, Smart Launcher, Action Launcher, and Microsoft Launcher (apply `IconSmith Auto Pack` from launcher Icon Pack settings or import exported icons).
- **Samsung (One UI):** Apply `IconSmith Auto Pack` via **Good Lock -> Theme Park -> Icon -> Create New -> Iconpack** (includes a **Samsung Theme Park preset** toggle to avoid double frames).
- **Pixel / Xiaomi / Motorola / Huawei:** Apply through a compatible third-party launcher, pin styled shortcuts directly from any app card (`Pin icon`), or export `512px` PNGs (`Save PNG`).

## Project Structure

```text
app/src/
├── main/kotlin/com/iconsmith/studio/
│   ├── data/          # Installed app loading, ZIP & diagnostic exporters
│   ├── distribution/  # Flavor distribution abstraction
│   ├── engine/        # Style config, color math, & pixel/SDF icon renderer
│   └── ui/            # AMOLED Compose UI, Style tab, App Inspector, & Guide
├── sideload/          # On-device APK builder & apksig signer + REQUEST_INSTALL_PACKAGES
├── play/              # Play-compliant ZIP / PNG / shortcut distribution
└── test/              # JUnit unit tests & Robolectric website render exporter
docs/                  # Static GitHub Pages showcase backed by baked Kotlin engine renders
```

## Building & Testing

**Requirements:** JDK 17, Android SDK (`compileSdk = 36`, `minSdk = 26`).

```bash
# Run unit tests (Play + Sideload flavors)
./gradlew testPlayDebugUnitTest testSideloadDebugUnitTest

# Run Android Lint
./gradlew lintPlayDebug lintSideloadDebug

# Build sideload APK
./gradlew assembleSideloadDebug
```

For release signing locally, create an untracked `keystore.properties` in the repository root pointing to your `.jks` keystore (`keystore.properties`, `*.jks`, and `*.keystore` are excluded via `.gitignore`).

## GitHub Pages Website (`docs/`)

The `docs/` directory contains a zero-dependency static showcase backed by `1152x192` PNG strips rendered directly by `IconStyleRenderer.kt`. See [`docs/README.md`](docs/README.md) for GitHub Pages deployment and asset regeneration instructions.

## Privacy, Trademarks & License

- **Privacy:** IconSmith runs 100% offline with no `INTERNET` permission and collects zero user data, analytics, or telemetry. See [PRIVACY.md](PRIVACY.md).
- **Trademarks:** All third-party app names, icons, logos, and launcher/OEM trademarks shown in screenshots or guides belong to their respective owners and are used solely to demonstrate compatibility. IconSmith is not affiliated with or endorsed by them.
- **License & Third-Party Notices:** Licensed under the MIT License — see [LICENSE](LICENSE) and [NOTICE](NOTICE) for open-source library attributions (Kotlin, AndroidX/Compose, `apksig`, etc.).
