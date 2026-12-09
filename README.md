# IconSmith (Beta)

An on-device Android icon pack compiler and studio (`v1.9.0 Beta`) built with Kotlin and Jetpack Compose. Converts installed app icons into unified **Classic**, **Dot Matrix**, or **Glyph Line** packs locally on your phone — with no servers or accounts. Supports a 48-icon categorized visual Source Glyph library, multi-slot icon packs, 31-day dynamic calendar icons, Material You wallpaper colors, fluid spring animations, in-app GitHub repository links, bulk editing, incremental parallel builds, signature mismatch protection, and modular rendering architecture.

> **Beta Notice:** This project is vibecoded and currently in active beta — icon extraction, rendering quality, and launcher workflows will keep improving in upcoming updates.

- **Download APK:** [GitHub Releases](https://github.com/Player798xy/IconSmith/releases/latest)
- **Website:** [player798xy.github.io/IconSmith](https://player798xy.github.io/IconSmith/)

## Screenshots

| Classic | 3D Depth | Dot Matrix | Glyph Line | App Inspector |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/assets/screenshots/shot-library.webp" width="155" alt="IconSmith Classic Library"> | <img src="docs/assets/screenshots/shot-3ddepth.webp" width="155" alt="IconSmith 3D Depth"> | <img src="docs/assets/screenshots/shot-dotmatrix.webp" width="155" alt="IconSmith Dot Matrix"> | <img src="docs/assets/screenshots/shot-glyphline.webp" width="155" alt="IconSmith Glyph Line"> | <img src="docs/assets/screenshots/shot-inspector.webp" width="155" alt="IconSmith App Inspector"> |

## Highlights

- **3 rendering styles (`IconStyleRenderer.kt` & `Icon2dFlattener.kt`):** Classic monochrome, adjustable circular Dot Matrix (`15x15`–`33x33`), and sub-pixel Glyph Line (`AA-EDT`) outlines, with an automatic 3D-to-2D pre-flattening pass for shaded/game icons.
- **Per-app Inspector:** Override style, color palette / custom hex, `3D depth`, red accent dot, scaling, contrast, and icon shapes per app, save `512px` PNGs directly to `Pictures/IconSmith`, share PNGs, or pin shortcuts.
- **Persistent studio & presets:** Global style, per-app overrides, and custom presets stay saved across restarts with JSON backup export/import, plus deterministic icon resource names across pack rebuilds.
- **On-device APK, ZIP & update check:** `sideload` flavor compiles & signs an installable APK (`com.iconsmith.autopack`) on-device and checks GitHub Releases on launch when a newer version is out; `play` flavor exports `512px` PNG + `appfilter.xml` ZIP packs offline.
- **Launchers:** Works with Samsung (**Good Lock → Theme Park**), Nova, Niagara, Lawnchair, Smart Launcher, and stock Pixel/Xiaomi/Motorola via `Pin icon` or `Save PNG`.

## Building

Requires JDK 17 and Android SDK (`compileSdk = 36`, `minSdk = 26`):

```bash
./gradlew testPlayDebugUnitTest testSideloadDebugUnitTest   # Unit tests
./gradlew lintPlayDebug lintSideloadDebug                   # Android Lint
./gradlew assembleSideloadDebug                             # Sideload APK
```

Local release signing uses an untracked `keystore.properties` (excluded via `.gitignore`). See [`docs/README.md`](docs/README.md) for website asset details.

## Privacy, Trademarks & License

- **Privacy:** 100% on-device icon processing with zero data collection; the sideload edition checks GitHub Releases on launch for newer versions (the Play edition has no `INTERNET` permission) — see [PRIVACY.md](PRIVACY.md).
- **Trademarks:** Third-party app icons, names, and OEM trademarks in screenshots belong to their respective owners and are shown solely to demonstrate compatibility.
- **License:** MIT License ([LICENSE](LICENSE)) · Third-party library attributions in [NOTICE](NOTICE).
