# IconSmith Web Showcase

Static GitHub Pages showcase for **IconSmith** (`docs/`). Built with plain HTML, CSS, and vanilla JavaScript with zero build steps or external runtime dependencies, backed by real PNG sprite strips exported directly by the Kotlin `IconStyleRenderer` engine.

## Enable GitHub Pages

1. Push this repository (including `docs/` and `docs/assets/renders/`) to GitHub on your `main` branch.
2. Open your repository on GitHub and go to **Settings** -> **Pages**.
3. Under **Build and deployment**:
   - **Source**: `Deploy from a branch`
   - **Branch**: `main`
   - **Folder**: `/docs`
4. Click **Save**. GitHub Pages will publish the site at `https://player798xy.github.io/IconSmith/`.

## Repository Link Resolution

When hosted on `*.github.io/<repo>/`, `app.js` automatically resolves the repository and latest-release URLs from the active URL. For local previews or custom domains, update the `GITHUB_REPO` constant at the top of `docs/app.js`:

```js
const GITHUB_REPO = 'Player798xy/IconSmith';
```

## Regenerating Real Engine Render Strips

All icon previews under `docs/assets/renders/` (`1152x192` 6-slot PNG strips and `manifest.json`) are produced by Kotlin `IconStyleRenderer.kt` via a Robolectric exporter test. To regenerate them from the repository root:

```bash
./gradlew :app:testPlayDebugUnitTest --tests "com.iconsmith.studio.engine.SiteShowcaseExporterTest" -DgenerateSiteAssets=true
```

## Optional Real Device Captures

The hero stage (`data-media-slot="hero"`) and App Inspector column (`data-media-slot="inspector"`) remain hidden until you explicitly configure a `data-media-src` attribute on the slot in `docs/index.html` (avoiding speculative 404 requests):

```html
<div class="media-slot" data-media-slot="hero" data-media-src="assets/hero-demo.mp4" hidden></div>
```

Supported sources include looping `.mp4` / `.webm` / `.mov` recordings or static `.png` / `.webp` screenshots placed under `docs/assets/`.

## Files

- `docs/.nojekyll` — disables Jekyll processing so static assets load directly.
- `docs/favicon.svg` — vector AMOLED anvil, forged tile, and crimson spark icon.
- `docs/index.html` — semantic single-page editorial layout using real PNG sprite tiles.
- `docs/styles.css` — AMOLED black editorial design system, `.icon-sprite` tiling, and App Inspector styles.
- `docs/app.js` — strip selection, hover preloading, `Save PNG` 192px tile export, App Inspector state, launcher tabs, and GitHub link resolution.
- `docs/assets/renders/` — `orig.png`, 245 rendered `1152x192` PNG strips, and `manifest.json`.
