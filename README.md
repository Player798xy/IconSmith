# IconSmith (Beta)

An on-device offline Android icon pack compiler and studio (`v1.4.0 Beta`) built with Kotlin and Jetpack Compose. Converts installed app icons into unified **Classic**, **Dot Matrix**, or **Glyph Line** packs locally on your phone — with no servers or accounts.

> **Beta Notice:** This project is vibecoded and currently in active beta — icon extraction, rendering quality, and launcher workflows will keep improving in upcoming updates.

- **Download APK:** [GitHub Releases](https://github.com/Player798xy/IconSmith/releases/latest)
- **Website:** [player798xy.github.io/IconSmith](https://player798xy.github.io/IconSmith/)

## Screenshots

| Classic | Dot Matrix | Glyph Line | App Inspector |
| :---: | :---: | :---: | :---: |
| <img src="docs/assets/screenshots/shot-library.webp" width="180" alt="IconSmith Classic Library"> | <img src="docs/assets/screenshots/shot-dotmatrix.webp" width="180" alt="IconSmith Dot Matrix"> | <img src="docs/assets/screenshots/shot-glyphline.webp" width="180" alt="IconSmith Glyph Line"> | <img src="docs/assets/screenshots/shot-inspector.webp" width="180" alt="IconSmith App Inspector"> |

## Highlights

- **3 rendering styles (`IconStyleRenderer.kt`):** Classic monochrome, adjustable circular Dot Matrix (`15x15`–`33x33`), and sub-pixel Glyph Line (`AA-EDT`) outlines.
- **Per-app Inspector:** Override style, color palette / custom hex, `3D depth`, scaling, contrast, and icon shapes per app, or save `512px` PNGs and pin shortcuts.
- **On-device APK & ZIP export:** `sideload` flavor compiles & signs an installable APK (`com.iconsmith.autopack`) on-device; `play` flavor exports `512px` PNG + `appfilter.xml` ZIP packs.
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

- **Privacy:** 100% offline with no `INTERNET` permission and zero data collection — see [PRIVACY.md](PRIVACY.md).
- **Trademarks:** Third-party app icons, names, and OEM trademarks in screenshots belong to their respective owners and are shown solely to demonstrate compatibility.
- **License:** MIT License ([LICENSE](LICENSE)) · Third-party library attributions in [NOTICE](NOTICE).
