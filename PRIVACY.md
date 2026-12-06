# Privacy Policy

**Last updated:** December 6, 2026

IconSmith processes and compiles all icons **100% on-device**.

## 1. Android Application (`IconSmith`)

- **Zero data collection:** IconSmith does not collect, track, log, sell, or share any personal information, usage telemetry, device identifiers, installed app lists, or crash reports.
- **Network access (`sideload` vs `play`):** The `play` edition declares **no `INTERNET` permission** and cannot access the network. The `sideload` edition declares `INTERNET` **solely** to perform a read-only HTTPS `GET` to GitHub's public Releases API (`api.github.com/repos/Player798xy/IconSmith/releases/latest`, falling back to `/releases?per_page=1`) on launch to notify you when a newer release is available. No user or device data is transmitted.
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
