# Privacy Policy

**Last updated:** December 4, 2026

IconSmith is built to run **100% on-device**.

## 1. Android Application (`IconSmith`)

- **No network access:** IconSmith does **not** declare the `INTERNET` permission in its `main` or `sideload` manifests. The app cannot upload data, send analytics, or contact remote servers.
- **Zero data collection:** IconSmith does not collect, track, log, sell, or share any personal information, usage telemetry, device identifiers, or crash reports.
- **Installed app visibility (`<queries>`):** On Android 11+, IconSmith uses `<queries>` for launcher activities (`ACTION_MAIN` / `CATEGORY_LAUNCHER`), Samsung Good Lock (`com.samsung.android.goodlock`), and Theme Park (`com.samsung.android.themedesigner`) strictly locally on your device so it can list installed apps, extract local icon drawables, and offer launcher apply steps.
- **Sideload APK installation (`sideload` flavor only):** The sideload build requests `REQUEST_INSTALL_PACKAGES` solely so Android lets you install the custom `IconSmith Auto Pack` APK compiled locally on your phone. The `play` flavor omits this permission.
- **Local storage & exports:** Style preferences stay locally in your app storage. Exported 512 px PNGs, ZIP archives, and compiled APKs remain on your device unless you explicitly share them through Android's share sheet or file manager.

## 2. Project Website (`player798xy.github.io/IconSmith`)

- **Hosting:** The static showcase website is hosted via **GitHub Pages**. GitHub may record standard technical access logs (such as IP address and request metadata) in accordance with the [GitHub Privacy Statement](https://docs.github.com/site-privacy/privacy-statement/github-general-privacy-statement).
- **No cookies or tracking scripts:** The website sets no advertising or analytics cookies and runs no telemetry scripts.
- **Web fonts:** The HTML pages load typography stylesheets and font files (`Plus Jakarta Sans` and `JetBrains Mono`) from **Google Fonts** (`fonts.googleapis.com` / `fonts.gstatic.com`), which receives standard browser request headers (such as IP address and user agent) when fetching those font assets.

## 3. Contact

For questions or privacy requests, open an issue at:
https://github.com/Player798xy/IconSmith/issues
