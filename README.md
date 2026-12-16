# RME: Private PDF Scanner

Privacy-first, local-first, open-source Android document scanning with multilingual on-device OCR, full-library search, searchable PDFs, safer sharing, portable backup, and no RME account or cloud backend.

[![GitHub stars](https://img.shields.io/github/stars/lucianRME/rme-pdf-scanner?style=social)](https://github.com/lucianRME/rme-pdf-scanner)
[![Latest stable release](https://img.shields.io/github/v/release/lucianRME/rme-pdf-scanner?sort=semver&label=latest%20release)](https://github.com/lucianRME/rme-pdf-scanner/releases/latest)

<p>
  <a href="https://sourceforge.net/projects/rme-pdf-scanner/"><img src="assets/awards/sourceforge-rising-star.svg" alt="SourceForge Rising Star Award 2026 awarded to RME: Private PDF Scanner" width="112" height="112"></a><br>
  <sub>SourceForge Rising Star Award · November 2026</sub>
</p>

[Google Play](https://play.google.com/store/apps/details?id=org.synapseworks.pageharbor) · [Website](https://synapseworks.org/rme-pdf-scanner/) · [GitBook](https://synapseworks.gitbook.io/synapseworks-docs/) · [Latest release](https://github.com/lucianRME/rme-pdf-scanner/releases/latest) · [Privacy](https://synapseworks.org/rme-pdf-scanner/privacy/) · [Apache-2.0 license](LICENSE)

[⭐ Finding RME useful? Star the repository to help other people discover this privacy-first scanner.](https://github.com/lucianRME/rme-pdf-scanner)

**No ads. No account. No RME analytics or tracking. No proprietary RME backend.** Documents can stay in an app-private local library, and RME itself requests neither the `INTERNET` nor `ACCESS_NETWORK_STATE` permission.

## New in [1.9.0](docs/releases/v1.9.0.md)

- **Redact selected matches.** Search with offline OCR, check the matches and add manual masks. Review each page before sharing a separate image-only PDF.
- **Resume a scan.** Turn on **More → Recover unfinished scans** to keep the last completed draft on this device.
- **Scan from your home screen.** Use the RME Scan widget or long-press for document, receipt and ID shortcuts.
- **Organize paperwork.** Jump to matching passages, set document reminders, assemble PDF packets and save edits separately from exported copies.

Automatic filing is optional. Copies in Downloads sit outside the app lock. You control phone copies in Scanner and computer delivery separately in RME Sync. [How storage and sharing work](PRIVACY.md#optional-computer-handoff-and-automatic-filing).

## Screenshots

<p align="center">
  <img src="assets/play-store/1.8.0/phone/01-scan.png" width="30%" alt="Camera with a coastal field guide in view">
  <img src="assets/play-store/1.8.0/phone/02-straighten.png" width="30%" alt="Four crop handles around a photographed page">
  <img src="assets/play-store/1.8.0/phone/03-ocr.png" width="30%" alt="Recognized text ready for review">
</p>
<p align="center">
  <img src="assets/play-store/1.8.0/phone/04-book.png" width="30%" alt="Separate left and right book pages">
  <img src="assets/play-store/1.8.0/phone/05-annotate.png" width="30%" alt="Highlighted passage in the annotation editor">
  <img src="assets/play-store/1.8.0/phone/06-export.png" width="30%" alt="Straightened page ready to save or export">
</p>

## What you can do

- **Capture and clean up paper.** Batch-scan loose sheets, split an open book, straighten a tilted page and review changes to shadows, glare and brightness. A guided camera handles both sides of an ID.
- **Put scanned information to work.** Export supported content as editable Word documents, Excel receipt reports, CSV tables or PowerPoint slides. Fill compatible PDF forms, highlight text, add a handwritten signature or make a password-protected PDF copy.
- **Check text against its source.** Tap a recognized passage to see it on the scan and review offline spelling suggestions. Downloadable translation packs use Google Play delivery on supported devices. The standalone APK can import compatible local packs through the advanced option.

- **Scan and import:** Scan multi-page paper documents; import PDF, JPEG, PNG, or WebP files through Android's system picker; or receive supported files through Android sharing.
- **Recognize and search:** Run on-device Latin OCR or optional Chinese, Japanese, Korean, and Devanagari models delivered through Google Play services. Review and correct text, re-run OCR for one page or a whole document, use batch OCR, search recognized text across the full library, and jump to the matching page.
- **Organize locally:** Keep documents in an app-private local library with folders and subfolders. Rename, move, sort, search, reopen, and use local smart naming without an RME account or cloud service.
- **Edit and export:** Add, reorder, rotate, remove, and enhance pages. Generate searchable PDFs, export PDF or JPEG pages, extract text, and save or share through Android system flows.
- **Use PDF tools:** Merge documents, split or extract pages, and use **Fit Upload Limit** with 200 KB, 500 KB, 1 MB, 2 MB, or custom targets. RME uses readability-aware processing and avoids unnecessary recompression when a document already fits; not every arbitrary limit can be achieved.
- **Prepare Share-Safe copies:** Create a separate copy with destructive blackout redaction, purpose/date watermarking, an optional file-size target, and a final preview before Save or Share. The original remains unchanged.
- **Copy two-sided cards:** Place the front and back of a synthetic or user-provided card on one A4 or Letter page, with zoom/pan review before export.
- **Move existing scans:** Import standard user-exported PDFs and images from other scanner apps, including CamScanner, Adobe Scan / Acrobat, Genius Scan, and Microsoft Lens. RME does not access another app's private storage, database, account, or cloud.
- **Back up and transfer:** Create and restore portable backups, optionally encrypt backup files, and move an RME library to a new phone.
- **Protect app access:** Optionally require Android device authentication when opening RME.

## Install

The current stable GitHub release is **[v1.9.0 (24)](https://github.com/lucianRME/rme-pdf-scanner/releases/tag/v1.9.0)**. Download the signed APK and checksum there or use Obtainium. Version 1.9.0 is also available on Google Play. See the [release notes and verification](docs/releases/v1.9.0.md).

<p>
  <a href="https://play.google.com/store/apps/details?id=org.synapseworks.pageharbor"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get RME PDF Scanner on Google Play" width="161"></a>
  <a href="https://github.com/lucianRME/rme-pdf-scanner/releases/latest"><img src="assets/badges/badge_github_releases.svg" alt="Download the latest stable RME APK from GitHub Releases" width="451" height="62"></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22org.synapseworks.pageharbor%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FlucianRME%2Frme-pdf-scanner%22%2C%22author%22%3A%22SynapseWorks%22%2C%22name%22%3A%22RME%3A%20Private%20PDF%20Scanner%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%7D%22%7D"><img src="assets/badges/badge_obtainium.png" alt="Get it on Obtainium" width="161"></a>
</p>

### Install or update with Obtainium

Already using the GitHub APK? Open RME in Obtainium and check for updates. For **1.9.0 (24)**, the installable file is `rme-pdf-scanner-v1.9.0.apk`. If you installed RME through Google Play, update it through Play to keep your existing library in place.

For a first installation, install [Obtainium](https://obtainium.imranr.dev/) on Android and tap the **Get it on Obtainium** badge above. To add RME manually:

1. In Obtainium, choose **Add App** and paste `https://github.com/lucianRME/rme-pdf-scanner` as the source.
2. Leave **Include prereleases** off and add the app.
3. Select RME and install the signed APK. Keep the repository as the source so future stable releases appear in Obtainium.

The badge opens Obtainium’s hosted redirect page, which includes analytics and advertising scripts. Adding the repository manually skips that page.

The GitHub APK and Google Play build use different signing certificates, so Android will not install one channel over the other as an update. Before changing installation channels, create a portable RME backup and confirm that you can access it; Android may require the existing installation to be removed, which also removes its app-private document library.

## Privacy

Saved documents, thumbnails, metadata, and optional OCR text live in RME's app-private local library. Recognition and document-content processing run on-device. RME does not operate a backend that receives or stores your documents, require an account, show ads, or run its own analytics or tracking. Exports go to the destination or receiving app you choose through Android's system save and share flows. RME itself requests neither the `INTERNET` nor `ACCESS_NETWORK_STATE` permission.

RME uses Google ML Kit Document Scanner and ML Kit text recognition; these Google components are not part of RME's open-source code. Latin recognition is bundled with the app. Optional Chinese, Japanese, Korean, and Devanagari OCR models, as well as scanner resources, may be downloaded or updated by Google Play services. Recognition runs on-device after the required model is available. ML Kit may send technical diagnostics under Google's practices. This is not a promise that every system component works without network access. Read the [full privacy policy](https://synapseworks.org/rme-pdf-scanner/privacy/) and [third-party notices](THIRD_PARTY_NOTICES.md).

## Open source and development

The app is written in Kotlin with Jetpack Compose and Material 3. Its local library and search use Room/FTS; document workflows use Android system pickers and sharing, Google ML Kit, and PdfBox Android. RME's source is Apache-2.0 licensed; not every dependency is open source. See the [architecture overview](docs/ARCHITECTURE.md) for more detail. Minimum Android API level: 26; target API level: 36.

To build from source, use JDK 17 and an Android SDK with API 36. The repository includes the Gradle 9.1.0 wrapper and uses Android Gradle Plugin 9.0.1; use an Android Studio version that supports that toolchain.

```sh
git clone https://github.com/lucianRME/rme-pdf-scanner.git
cd rme-pdf-scanner
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. Release signing credentials are not included in the repository; see [release-signing guidance](docs/RELEASE_SIGNING.md) for local verification and release builds.

## Discover RME

<a href="https://alternativeto.net/software/rme-pdf-scanner/about/?utm_source=badge&amp;utm_medium=referral">
  <img
    src="https://alternativeto.net/static/badges/badge-compact-light.svg"
    alt="RME PDF Scanner on AlternativeTo"
    width="171"
    height="58"
  />
</a>

## Contributing and support

[Issues and feature requests](https://github.com/lucianRME/rme-pdf-scanner/issues) and code contributions are welcome. Please do not attach sensitive documents to reports or test materials.

Visit [SynapseWorks](https://synapseworks.org/) or its [support page](https://synapseworks.org/support/). For public support, email [support@synapseworks.org](mailto:support@synapseworks.org); for security issues, email [security@synapseworks.org](mailto:security@synapseworks.org).

RME: Private PDF Scanner was formerly known as **PageHarbor** and **RME: PDF & Document Scanner**. The Android application ID remains `org.synapseworks.pageharbor` for upgrade compatibility.

## License

RME PDF Scanner is licensed under the [Apache License 2.0](LICENSE).

The Apache License 2.0 applies to the RME source code. The RME, RME PDF Scanner, and SynapseWorks names and associated logos, icons, and brand identity are not granted for use as branding for derivative applications under that license. Forks may accurately describe their origin but should use their own product identity. See [TRADEMARKS.md](TRADEMARKS.md).
