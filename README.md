# RME: Private PDF Scanner

Turn paper into **searchable PDFs on Android**. Scan a receipt, split a book spread or hide selected names before sharing a copy. RME processes documents on your phone, without ads, an account or the Android `INTERNET` permission.

**1.10.0 (27) is available on [Google Play](https://play.google.com/store/apps/details?id=org.synapseworks.pageharbor&referrer=utm_source%3Dgithub%26utm_medium%3Dreadme%26utm_campaign%3Drme_1100) and [GitHub Releases](https://github.com/lucianRME/rme-pdf-scanner/releases/tag/v1.10.0).** Free and open source for Android 8 and later.

[Install or update](#install) · [Redaction demo](#search-and-redact) · [User guide](https://synapseworks.gitbook.io/synapseworks-docs/rme-pdf-scanner/overview) · [Privacy](#privacy) · [Build from source](#open-source-and-development)

<p align="center">
  <a href="assets/github/1.10.0/review.webp"><img src="assets/github/1.10.0/review.jpg" width="32%" alt="Review a single page and choose Save to RME or Review corners"></a>
  <a href="assets/github/1.10.0/crop.webp"><img src="assets/github/1.10.0/crop.jpg" width="32%" alt="Adjust any of four corners or move a whole edge with one of four bars"></a>
  <a href="assets/github/1.10.0/saved.webp"><img src="assets/github/1.10.0/saved.jpg" width="32%" alt="The editable original is saved in RME. Export PDF creates a separate file."></a>
</p>

## What’s new in 1.10.0

- **Save a single scan in two taps after capture.** In the built-in camera, tap **Save to RME** and confirm the name. You can edit the original later. Choose **Export PDF** when you need a separate file.
- **Adjust one edge at a time.** Drag a round handle to move a corner or a bar to shift a whole side. You can also adjust all eight handles with a keyboard or screen reader.
- **Check a receipt against the scan.** OCR follows rows of prices more reliably. RME recognizes more Irish and Romanian receipt labels and leaves conflicting totals for you to check.
- **Keep fine detail.** Auto Enhance preserves more of the light areas on a page. Some PDFs take less space because RME can reuse repeated images without reducing their quality.

[Release notes in English and Romanian](docs/releases/v1.10.0.md) · [Compare before and after](https://synapseworks.org/rme-pdf-scanner/?utm_source=github&utm_medium=readme&utm_campaign=rme_1100#difference)

## Search and redact

A project name appears three times on a page. You need to hide two mentions and keep the third. Search for **ORCHID**, select the two matches and preview the copy.

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="assets/github/RME-GitHub-Preview.png">
  <img src="assets/github/search-and-redact.gif" alt="Search for ORCHID, select two of three matches, preview the masks and export a copy with the third match visible." width="960">
</picture>

**Check every page before sharing.** OCR can miss details. Add manual masks where needed. RME creates a separate image-only PDF without searchable text and keeps the original unchanged.

[Static screenshots](#screenshots) · [Interactive walkthrough](https://synapseworks.org/rme-pdf-scanner/?utm_source=github&utm_medium=readme&utm_campaign=rme_1100#demo)

## How RME compares

Compare sample exports from [RME and Adobe Scan](https://synapseworks.org/rme-pdf-scanner/vs-adobe-scan/?utm_source=github&utm_medium=readme&utm_campaign=rme_1100) or [RME and CamScanner](https://synapseworks.org/rme-pdf-scanner/vs-camscanner/?utm_source=github&utm_medium=readme&utm_campaign=rme_1100). The comparisons show the crop controls, where files are stored and how accurately the same OCR tool read text and numbers from each app’s exported pages.

We tested the new PDF writer against the previous one during development. Exports of ten digital pages used **16.91% less space in total**. Six photographs showed no savings. All 160 pairs of rendered pages matched pixel for pixel. [See the test builds, timings and limitations](https://synapseworks.org/rme-pdf-scanner/performance/?utm_source=github&utm_medium=readme&utm_campaign=rme_1100).

## What you can do

- **Resume a scan.** Turn on **More → Preferences → Recover unfinished scans** to keep the last completed draft on this device.
- **Scan from your home screen.** Use the RME Scan widget or long-press for document, receipt and ID shortcuts.
- **Scan and clean up paper.** Batch-scan loose sheets, split an open book, straighten a tilted page and adjust shadows, glare and brightness. Fit both sides of an ID on one A4 or Letter page.
- **Bring existing scans with you.** Open PDFs, JPEGs, PNGs or WebP images through Android’s picker or share sheet. Import files you export from CamScanner, Adobe Scan, Acrobat, Genius Scan or Microsoft Lens. RME has no access to those apps’ private libraries.
- **Find a passage.** Run OCR on one page, a whole document or a batch. Search across the library, jump to a match, compare it with the original and correct the text. Save searchable PDFs, extract text or export pages as JPEGs.
- **Translate and edit.** Download translation packs through Google Play on supported devices or import compatible local packs in the standalone APK. Export supported content to Word, Excel, CSV or PowerPoint. Fill compatible PDF forms, highlight text and add a handwritten signature.
- **Prepare a PDF for sharing.** Reorder, rotate, add or remove pages. Merge files, split PDFs or extract selected pages. Create a password-protected copy or use Share-Safe for permanent blackouts, a purpose and date watermark, and a final preview.
- **Fit an upload limit.** Choose 200 KB, 500 KB, 1 MB, 2 MB or a custom target. RME skips unnecessary recompression. Some targets are too small to keep a document readable.
- **Manage your library.** Use folders, subfolders, reminders, local name suggestions and optional device authentication. Restore deleted documents from the Recycle bin or move your library to a new phone with a portable backup. You can encrypt the backup. [Choose the right recovery or backup option](docs/recovery-and-backup.md).

## Screenshots

**1.10.0** · [Single-page preview](assets/github/1.10.0/review.webp) · [Eight crop controls](assets/github/1.10.0/crop.webp) · [Saved document and PDF export](assets/github/1.10.0/saved.webp)

<details>
<summary>Earlier examples of redaction, recovery, book scanning and annotation</summary>

<p align="center">
  <img src="assets/play-store/1.9.0/phone/07-redact.png" width="38%" alt="Search a scan and hide only selected matches in a copy">
  <img src="assets/play-store/1.9.0/phone/08-resume.png" width="38%" alt="Resume an unfinished scan after an interruption">
</p>
<p align="center">
  <img src="assets/play-store/1.8.0/phone/04-book.png" width="30%" alt="Separate left and right book pages">
  <img src="assets/play-store/1.8.0/phone/05-annotate.png" width="30%" alt="Highlighted passage in the annotation editor">
  <img src="assets/play-store/1.8.0/phone/06-export.png" width="30%" alt="Straightened page ready to save or export">
</p>

</details>

## Install

**Already using RME?** Keep using the channel you installed from. Google Play and the GitHub APK have different signing certificates. Uninstalling RME removes its private library. Before switching channels, [create a portable backup](docs/recovery-and-backup.md) and check that you can access it.

- **Google Play** — [Install or update RME](https://play.google.com/store/apps/details?id=org.synapseworks.pageharbor&referrer=utm_source%3Dgithub%26utm_medium%3Dreadme%26utm_campaign%3Drme_1100) through the store.
- **GitHub** — Download the [signed 1.10.0 APK](https://github.com/lucianRME/rme-pdf-scanner/releases/download/v1.10.0/rme-pdf-scanner-v1.10.0.apk) and [SHA256SUMS.txt](https://github.com/lucianRME/rme-pdf-scanner/releases/download/v1.10.0/SHA256SUMS.txt). [Verify the APK](docs/releases/v1.10.0.md#updating) before installing.
- **Obtainium** — Follow the [setup instructions](#install-or-update-with-obtainium) to track stable GitHub releases.

<p>
  <a href="https://play.google.com/store/apps/details?id=org.synapseworks.pageharbor&amp;referrer=utm_source%3Dgithub%26utm_medium%3Dreadme%26utm_campaign%3Drme_1100"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get RME PDF Scanner on Google Play" width="161"></a>
  <a href="https://github.com/lucianRME/rme-pdf-scanner/releases/latest"><img src="assets/badges/badge_github_releases.svg" alt="Download the latest stable RME APK from GitHub Releases" width="260"></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22org.synapseworks.pageharbor%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FlucianRME%2Frme-pdf-scanner%22%2C%22author%22%3A%22SynapseWorks%22%2C%22name%22%3A%22RME%3A%20Private%20PDF%20Scanner%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%7D%22%7D"><img src="assets/badges/badge_obtainium.png" alt="Get it on Obtainium" width="161"></a>
</p>

### Install or update with Obtainium

If you already use Obtainium, open RME there and check for updates. To get started, install [Obtainium](https://obtainium.imranr.dev/) on Android and tap the **Get it on Obtainium** badge above. You can also add RME manually.

1. In Obtainium, choose **Add App** and paste `https://github.com/lucianRME/rme-pdf-scanner` as the source.
2. Leave **Include prereleases** off and add the app.
3. Select RME and install the signed APK. Keep the repository as the source so future stable releases appear in Obtainium.

The badge opens Obtainium’s hosted redirect page, which includes analytics and advertising scripts. Adding the repository manually skips that page.

## Privacy

Saved documents, thumbnails, metadata, and optional OCR text live in RME's app-private local library. Recognition and document-content processing run on-device. RME does not operate a backend that receives or stores your documents, require an account, show ads, or run its own analytics or tracking. Exports go to the destination or receiving app you choose through Android's system save and share flows. RME itself requests neither the `INTERNET` nor `ACCESS_NETWORK_STATE` permission.

Automatic filing is optional. Copies in Downloads sit outside the app lock. You control phone copies in Scanner and computer delivery separately in RME Sync. [How storage and sharing work](PRIVACY.md#optional-computer-handoff-and-automatic-filing).

RME uses Google ML Kit Document Scanner and ML Kit text recognition. These Google components are not part of RME's open-source code. Latin recognition is bundled with the app. Optional Chinese, Japanese, Korean, and Devanagari OCR models, as well as scanner resources, may be downloaded or updated by Google Play services. Recognition runs on-device after the required model is available. ML Kit may send technical diagnostics under Google's practices. This is not a promise that every system component works without network access. Read the [full privacy policy](https://synapseworks.org/rme-pdf-scanner/privacy/) and [third-party notices](THIRD_PARTY_NOTICES.md).

## Open source and development

The app is written in Kotlin with Jetpack Compose and Material 3. Its local library and search use Room/FTS. Document workflows use Android system pickers and sharing, Google ML Kit, and PdfBox Android. RME's source is Apache-2.0 licensed. Some dependencies are proprietary. See the [architecture overview](docs/ARCHITECTURE.md) for more detail. RME supports Android 8 (API 26) and above and targets API 36.

To build from source, use JDK 17 and an Android SDK with API 36. The repository includes the Gradle 9.1.0 wrapper and uses Android Gradle Plugin 9.0.1. Use an Android Studio version that supports that toolchain.

```sh
git clone https://github.com/lucianRME/rme-pdf-scanner.git
cd rme-pdf-scanner
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. Release signing credentials are not included in the repository. See [release-signing guidance](docs/RELEASE_SIGNING.md) for local verification and release builds.

## Discover RME

<a href="https://alternativeto.net/software/rme-pdf-scanner/about/?utm_source=badge&amp;utm_medium=referral">
  <img
    src="https://alternativeto.net/static/badges/badge-compact-light.svg"
    alt="RME PDF Scanner on AlternativeTo"
    width="147"
    height="50"
  />
</a>

<p>
  <a href="https://sourceforge.net/projects/rme-pdf-scanner/"><img src="assets/awards/sourceforge-rising-star.svg" alt="SourceForge Rising Star Award 2026 awarded to RME: Private PDF Scanner" width="112" height="112"></a><br>
  <sub>SourceForge Rising Star Award · November 2026</sub>
</p>

## Contributing and support

If RME helps you, [☆ star the repository](https://github.com/lucianRME/rme-pdf-scanner) or [pick a good first issue](https://github.com/lucianRME/rme-pdf-scanner/issues?q=is%3Aissue%20is%3Aopen%20label%3A%22good%20first%20issue%22).

[Issues and feature requests](https://github.com/lucianRME/rme-pdf-scanner/issues) and code contributions are welcome. Please do not attach sensitive documents to reports or test materials.

Visit [SynapseWorks](https://synapseworks.org/) or its [support page](https://synapseworks.org/support/). For public support, email [support@synapseworks.org](mailto:support@synapseworks.org). For security issues, [report privately](SECURITY.md) or email [security@synapseworks.org](mailto:security@synapseworks.org).

RME: Private PDF Scanner was formerly known as **PageHarbor** and **RME: PDF & Document Scanner**. The Android application ID remains `org.synapseworks.pageharbor` for upgrade compatibility.

## License

RME PDF Scanner is licensed under the [Apache License 2.0](LICENSE).

The Apache License 2.0 applies to the RME source code. The RME, RME PDF Scanner, and SynapseWorks names and associated logos, icons, and brand identity are not granted for use as branding for derivative applications under that license. Forks may accurately describe their origin but should use their own product identity. See [TRADEMARKS.md](TRADEMARKS.md).
