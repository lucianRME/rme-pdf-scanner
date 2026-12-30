# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.10.0] - 2026-12-30

- Save an unmodified new single-page camera scan straight from review after confirming its name. Keep editing, adding pages, exporting and sharing separate.
- Make more room for the page in review, crop and editing. Adjust any of four corners or four sides with touch, keyboard or screen reader actions.
- Improve reading order for supported rows of prices and retry some sparse text pages when memory allows.
- Store repeated images once and reversibly compress eligible JPEG streams in ordinary and searchable PDFs.
- Localize receipt suggestions, validation, source evidence and workbook review in Romanian. Keep recognized values unchanged.

- Improve protection against losing a newly saved library document after an abrupt shutdown.
- Swipe between scanned pages at normal zoom and confirm the page number before removing it from the toolbar.
- Improve native crop suggestions for dense print, shaded sheets, narrow receipts and cards. Guard against cutting off bent edges or one half of an open book. Reuse the initial preview decode and avoid copying detected regions.
- Speed up Document Cleanup on eligible multicore devices and reduce unnecessary work in Auto Enhance.
- Reduce bright halos around solid print in Document Cleanup. Existing cleanup edits can render differently when opened or exported again. Originals remain intact.
- Preserve light ink and colour detail in Auto Enhance. Existing edits can render differently. The original stays intact.
- Recognize more Irish and Romanian receipt labels, including fragmented totals. Leave conflicting detected amounts for review. Avoid an extra JPEG conversion during receipt and business card recognition.
- Preserve smaller JPEG streams when reducing PDF size.
- Keep Android’s first fullscreen confirmation stable and reuse PDF rendering buffers.
- Use the current window size for compact controls and improve Romanian editor labels.

[English and Romanian release notes](docs/releases/v1.10.0.md)

## [1.9.2] - 2026-12-29

- Keep saved pages intact if an interruption occurs just after the library records a save. Protect files still in use during cleanup.
- Prevent a late preview update from releasing the current page image when switching pages quickly.
- Fit the built-in camera preview above or beside the controls so it more closely matches the captured photo. Keep the preview aligned through a 180° turn.

[English and Romanian release notes](docs/releases/v1.9.2.md)

## [1.9.1] - 2026-12-21

- Start an independent scan from Home or Documents. Use Add pages in the editor to extend the named document with the camera, Google scanner or files.
- Choose a quality for ordinary PDF export and sharing under More → Preferences. Original is the default. Editable library assets keep their existing quality.
- Open a PDF from another app in an offline reader. Scroll, zoom or use full screen. Save to RME or Edit a copy creates a library copy on request.
- Apply Immediate App Lock to an already-open PDF reader when returning to the app.
- Remove in-app donation actions from all distributions.

[English and Romanian release notes](docs/releases/v1.9.1.md)

## [1.9.0] - 2026-12-16

- Search recognized text offline, select matches and preview a separate image-only redacted PDF.
- Opt in to recovery of an unfinished scan and resume the last saved draft on your device.
- Start document, receipt and ID scans from launcher shortcuts or the resizable widget.
- Rotate pages directly, save edits to the library and export separate copies.
- Review matched passages and related documents, set reminders and assemble PDF packets.
- Choose whether to file new camera scans in Downloads. Manage optional computer delivery separately in RME Sync.
- Improved redaction verification, Office previews, accessibility and memory handling during translation.
- Added optional support links to the standalone APK. All scanning features remain free in both editions.

See [release notes and verified downloads](docs/releases/v1.9.0.md).

## [1.8.0] - 2026-11-26

- Added batch camera capture, guided ID capture, book splitting, perspective correction and reviewed cleanup tools.
- Improved OCR reading order, linked passage review and offline spelling suggestions. Fixed high-resolution camera photo import.
- Added editable Office-format exports, tables and receipt extraction, PDF forms, annotations, reusable signatures, password-protected exports and image-only PDF/A archival copies.
- Added tags, favorites, a recycle bin, export presets and optional offline translation on supported devices.

See [release notes, download details and verification](docs/releases/v1.8.0.md).

## [1.7.2] - 2026-10-28

### Changed

- Updated the installed application name to **RME: Private PDF Scanner** and aligned About,
  app-sharing, and support identity with the official product name.
- Retained **RME PDF Scanner** for the launcher and other compact surfaces.
- Set version `1.7.2` / code `21`. Application ID, signing configuration, permissions,
  dependencies, and stored-data formats are unchanged.

## [1.7.1] - 2026-10-14

### Fixed

- Made saved-document deletion more reliable when database or private-file cleanup is interrupted.
- Improved automatic recovery of document deletion after an application restart.
- Added conservative cleanup for safely identifiable private document files left behind by earlier
  deletion failures, while preserving files whose ownership cannot be established safely.

## [1.7.0] - 2026-10-11

### Added

- Share-Safe copies with destructive blackout redaction, purpose/date watermarking, optional
  file-size targets, and final preview before save or share.
- Fit Upload Limit with common and custom targets, readability-aware processing, and preservation
  of already-fitting documents.
- Two-sided ID/card copy with A4/Letter layouts and zoom/pan review.
- Improved migration from standard PDFs and images exported by other scanner apps.

### Improved

- OCR review, correction, re-recognition, batch processing, page-aware search, and searchable-PDF
  workflows.
- Document review, navigation and tool flows, accessibility and large-text behavior, and the
  Graphite Teal interface.

### Fixed

- Import and tool continuation, first-run OCR result presentation, Share-Safe preparation and
  already-fits handling, redaction direct manipulation, and related reliability issues.

## [1.4.0]

### Added

- An explicit, private on-device document library with thumbnails, titles, timestamps, page counts,
  OCR status, folders, title search, and recognized-text search.
- Reopen-and-edit support through the same document review pipeline used by scans and imports.
- Ordered document merge plus page extraction and split/move operations, all bounded by the shared
  20-page document limit.
- Recently updated, recently created, and title sorting.

### Changed

- Home is now an adaptive Material 3 library surface while Scan and Import remain immediate actions.
- Document review now provides **Save to RME** and **Save changes** actions and prevents deleting the
  final page of a document.
- Saved-document OCR text is indexed locally only after user-initiated recognition or save.
- Set the app version to `1.4.0` (version code 15).

### Security / Privacy

- Library pages, thumbnails, metadata, folders, and optional OCR text stay in app-private storage.
- External/user-selected sources are never deleted; deleting a saved document removes only RME's
  private copy.
- Android cloud backup and device transfer remain disabled and exclude files and databases.
- No `INTERNET`, broad-storage, analytics, tracking, account, advertising, backend, or cloud SDK was
  added.

### Known limitations

- Password-protected PDF export, trash/restore, and a dedicated metadata-removal tool remain out of
  this release because they require separate export-compatibility and retention validation.
- Unsaved active sessions are not recovered after Android process death; explicitly saved library
  documents persist across restarts.

## [1.3.0]

### Added

- Multi-file JPEG, PNG, WebP, and PDF import through Android's system picker.
- Android share-to-RME support for compatible images and PDFs.
- Local PDF import using Android `PdfRenderer`.
- A unified page and active-session workflow for scanned and imported documents.

### Changed

- Redesigned Home so Scan is the primary action and Import is a visible sibling action.
- Improved document review with page reordering, rotation, and removal.
- Improved import progress, cancellation, and error handling.
- Retained the privacy-first architecture and shared OCR and export pipelines.

### Security / Privacy

- No `INTERNET` permission.
- No broad storage permissions.
- No account, proprietary backend, cloud OCR, analytics, tracking, or ads.

### Known limitations

- HEIC and HEIF import are not advertised.
- Process-death recovery is not supported.
- RME does not maintain a persistent document library.
- `ACTION_VIEW` import is not supported.
- Office document conversion is not supported.
- Encrypted and damaged PDFs share the same safe unreadable-PDF classification.

## [1.2.0]

### Changed

- Renamed PageHarbor to **RME: PDF & Document Scanner**, with **RME PDF Scanner** for compact UI.
- Updated in-app branding, About/privacy presentation, documentation, and editable branding assets.
- Preserved the existing Android application identity, signing, and user data/settings compatibility.
- Included release resource-shrinking improvements.
- Set the release version to `1.2.0` (version code 13).

Google Play publication is handled separately.

## [1.0.0]

### Changed

- Synchronized the package version to `1.0.0` (version code 10).

## [0.9.0-beta01] — Internal-testing preparation

### Changed

- Synchronized the package version to `0.9.0-beta01` (version code 9) for the owner-controlled
  first Google Play Internal Testing upload preparation. This does not indicate Google Play
  availability or completed internal testing.

## [0.8.0-dev]

### Changed

- Completed and tagged `v0.8.0-dev`.
- Started `v0.8.0-dev` internal-beta readiness, update-path validation, and defect-discovery work.
- Synchronized the package version to `0.8.0-dev` (version code 8).
- Added debug and local releaseVerification build identification while keeping production release
  build details and Git revision hidden.
- Added stale, app-owned searchable-PDF cache cleanup with deterministic ownership and age tests.
- Added beta smoke, tester, defect-reporting, and device-compatibility documentation.
- Recorded partial Samsung beta-matrix evidence for releaseVerification gallery import and cancelled
  JPEG SAF export; active-operation, repeated-session, physical-device, and broader manual checks
  remain documented gaps.
- Established tablet emulator evidence on Android 12/API 31: releaseVerification Home, dialogs,
  200% font reachability, large-window resizing, and 103/103 connected tests; headless scanner
  gallery-return remains an explicit physical/manual gap.
- Added observed Samsung Android 16 releaseVerification evidence for repeated real scanner sessions,
  normal-PDF save, share-sheet cancellation, JPEG export, one- and three-page OCR, Copy Text,
  searchable-PDF save, state reset after Discard, and ordinary background/foreground retention.
  Active-operation process-loss and app-private cache inspection remain explicitly bounded gaps.
- Added deterministic Android instrumentation gates for paused fake OCR and searchable-PDF
  generation. They verify background/foreground completion, lifecycle/session invalidation, stale
  completion rejection, temporary-output cleanup, and one destination request without changing
  production operation timing or adding a runtime test toggle.
- Completed the local Samsung Session 5 cancellation/retry/share-reset sequence and final
  four-target 103/103 connected-suite evidence. Physical active-work process kill and private-cache
  inspection remain documented non-blocking validation limits.

## [0.7.0-dev]

### Changed

- Started `v0.7.0-dev` production release foundation work.
- Prepared release builds for R8 minification and resource shrinking, with a separate debug-signed release-verification artifact for local smoke testing.
- Added conditional Play upload-signing configuration using ignored local properties or environment variables; no keystore, alias, or password is stored in the repository.
- Added documented Android App Bundle and future Play-upload signing workflow.
- Synchronized the package version to `0.7.0-dev` (version code 7).
- Added a Samsung release-verification startup and App Bundle delivery-size baseline with no
  startup telemetry or eager scanner, OCR, or PDF initialization.
- Hardened normal-PDF and JPEG SAF source/destination boundary handling for unavailable or
  malformed URIs, and close an already-open normal-PDF destination when its source is missing.
- Added deterministic private-cache, source-provider, short-stream, write, flush, close,
  cancellation, and cleanup coverage for export failure paths.
- Completed the `v0.7.0-dev` release-readiness audit: dependency/license inventory, third-party
  notices, public privacy-policy source, backup/data-extraction confirmation, and future Google
  Play internal-testing checklist.
- Corrected public and in-app privacy wording to distinguish PageHarbor's local document handling
  from ML Kit's documented encrypted technical diagnostics; document images and OCR text remain
  on-device.

## [0.6.0-dev]

### Changed

- Improved OCR Result with a bounded local preview for the selected scanned page, page-specific readable/selectable text, and retained multipage Previous/Next navigation.
- Refined Home and Scan Result hierarchy with a full-width primary scan action and grouped save/share versus secondary scan actions.
- Validated the OCR Result preview/text flow, multipage navigation, rotation, dark mode, large text, and TalkBack on Samsung Android 16.
- Retained stable active Scan Result and completed OCR state across `MainActivity` configuration changes, while cancelling/resetting active work, picker ownership, progress, and transient feedback without automatic restart.
- Hardened Activity-owned searchable-PDF operations against stale progress and duplicate or superseded preparation completion, and ensured prepared private output is discarded when Activity ownership ends.
- Hardened searchable-PDF SAF destination failures with safe result categories and private-output cleanup for unavailable, failing, or cancelled streams.
- Added deterministic 20-page searchable-PDF processing regression coverage using reusable in-memory fixtures; this does not change the 10-page scanner acquisition limit.
- Added semantic headings, polite live announcements for Scan Result progress and feedback, responsive stacked OCR actions, concise destructive-action copy, and 200% font-scale reachability coverage.
- Synchronized the package version to `0.6.0-dev` (version code 6).
- Removed transitive CCT transport discovery and scheduling manifest components; PageHarbor does not use telemetry transport.

## [0.5.0-dev]

### Added

- Added deterministic local English, German, and Romanian classification for invoice, receipt, letter, form, and unknown categories, with conservative unknown fallback.
- Added privacy-safe category-only searchable-PDF filename suggestions and user-editable SAF initial titles.

### Changed

- Integrated suggestions only with searchable-PDF SAF export; normal PDF save, sharing, JPEG export, OCR, and Copy Text remain unchanged.
- Validated all category suggestions, user filename override, cancellation/retry, privacy boundaries, and 74 passing connected tests on Samsung Android 16.

### Known limitations

- Alternate provider and duplicate-name behavior, spoken TalkBack, 200% font, and external Adobe/Google Drive viewer checks remain validation gaps. They are not known product defects.

## [0.4.0-dev]

### Changed

- Added local searchable-PDF generation from scanned JPEG pages and an invisible Unicode OCR text layer.
- Added export orchestration that performs local OCR as needed, generates a private temporary PDF, saves it through SAF, and cleans it up after success, failure, cancellation, or destination-selection cancellation.
- Added the user-facing Scan Result flow for saving a searchable PDF through the Android system file picker.
- Validated PDF structure, Unicode extraction, local Android rendering, desktop Chrome search and selection, and smoke performance measurements.

### Known limitations

- Adobe Acrobat and managed Google Drive viewer validation remain pending because those viewers were unavailable or constrained in the validation environment. This release does not claim universal viewer compatibility.

## [0.3.0-dev]

### Changed

- Began the `0.3.0-dev` Offline OCR Foundation cycle.
- Completed OCR technology research and selected bundled ML Kit Text Recognition v2 Latin for the initial OCR implementation.
- Retained Tesseract as a documented future OCR alternative.
- Clarified that scanner editing remains provided by ML Kit.
- Added a dependency-free OCR engine boundary and in-memory result model.
- Bounded OCR JPEG decoding to a 2,800 px long edge and 7 MP per-page bitmap cap.
- Added user-initiated offline OCR with an in-memory recognized-text preview and safe partial or empty-result handling.
- Added a dedicated in-memory OCR result surface with page-aware formatting and explicit Copy Text.
- Refined the app into Home, Scan Result, and OCR Result surfaces with user-facing scan summaries and local operation feedback.

## [0.2.0-dev]

### Added

- Initial repository setup
- Added project documentation
- Defined privacy and MVP principles
- Added the initial Android application foundation
- Added the initial Compose placeholder screen
- Added baseline build and test configuration
- Refined the Home screen for the early-development app state
- Added temporary scan action feedback while scanning is not yet implemented
- Added an in-app privacy information dialog
- Documented the MVP product flow
- Defined initial architecture boundaries
- Documented privacy and data lifecycle boundaries
- Added initial architecture decision records
- Added a clearly labelled ML Kit Document Scanner technical spike
- Added the initial branding guide
- Added the initial PageHarbor visual identity
- Added adaptive and monochrome launcher icon resources
- Added branded light and dark themes
- Added Android system splash configuration
- Added initial GitHub and Play Store visual assets
- Added a public roadmap
- Added debug version and build metadata
- Added an About dialog with project attribution
- Added PDF saving through Android's Storage Access Framework for ML Kit scan results
- Added PDF sharing through Android's native share sheet for ML Kit scan results
- Added individual scanned-page export through Android's Storage Access Framework
- Completed physical-device validation on Samsung Android 16

### Fixed

- Restored PDF sharing for scanner results that are readable but not directly grantable to share targets
