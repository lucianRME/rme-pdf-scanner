# RME PDF Scanner 1.10.0 quality plan

Version 1.10.0 (27) was released on GitHub on 30 December 2026. Its application source matches the qualified revision 40403930. Google Play review is separate. The individual review checkpoints below describe the development history. See the [release notes](../releases/v1.10.0.md).

Baseline 1.9.2 plus the documentation and SourceForge checksum changes through fd509d8a. The release preserves the existing scanner modes, storage model, permissions and distribution boundaries.

## Acceptance and regression map

Run with synthetic inputs on isolated installations. Keep device captures, mappings and raw benchmark records private. A passing test covers its stated setup only.

| Priority and report | Repeatable user check | Required result and technical coverage |
|---|---|---|
| P0 save interruption | Interrupt a save before publication, immediately after commit and while checking references. Reopen, inspect pages, OCR and annotations. | The original or complete new revision opens. Uncertain ownership preserves files. LibraryRepositoryInstrumentedTest, EditorDraftRecoveryAndroidTest, DraftFullVolumeTest |
| P0 abrupt shutdown after save | Save one synthetic page, reopen it and abruptly stop a disposable emulator without flushing the guest cache. Compare the database and assets before relaunch and after reopening. | One document and one linked page retain revision, ownership and both hashes. LibrarySchemaTest and tools/quality/check_save_restart.py |
| P0 preview replacement | Change selection quickly while a page loads, rotate, leave and reopen. | Only the current page is drawn. No live bitmap is recycled. ManagedDocumentPreviewTest, ZoomablePreviewRetirementTest |
| P1 external PDF | Open a granted local document on a fresh English emulator. Enter fullscreen before the first Android explanation has been acknowledged. Wait, acknowledge and exit. Repeat with a pipe and a long PDF. | The system prompt stays usable. Library actions return on exit. Focus loss still protects content. See tools/quality/viewer_focus.py and PixelRowsTest. |
| P1 installation report | Update a populated old installation in place with a matching test signer. Compare UID, install time, row relationships, hashes and settings. | No unexplained loss or migration error. Test keys do not establish Play delivery. Record the installer error separately from launch and data checks. |
| P1 unexpected append | Save A. Scan B from Home, Documents and a shortcut. Then use Add pages on A. Cancel once and retry. | Only an explicitly targeted operation extends A. B remains independent. QuickScanTest, QuickScanActivityTest, CaptureIntentAccessibilityTest |
| P2 framing | Hold a marked page still. Compare uncropped photo and visible image bounds across quarter and half turns before evaluating crop. | Retain every marker. Check both axes separately. DocumentCameraLayoutTest, LiveCameraGeometryTest, ContinuousCaptureInstrumentedTest |
| P2 native crop | Place dense print within a complete paper outline. Try a clipped edge, faint sheet and blank image too. | Offer the well-supported outline for review. Keep manual adjustment and original. Leave Google results alone. ImportCropGeometryTest and CropBenchmark.kt |
| P2 PDF size | Export two images of unequal JPEG compressibility with the same profile. Reopen, check order, scan codes and compare the smaller stream. | Do not enlarge a smaller source JPEG in a reduced copy. Preserve the editable assets and the default profile. PdfQualityInstrumentedTest |
| P2 navigation and deletion | Swipe a two-page preview horizontally at 1×. Scroll vertically, pinch, then cancel removal. Confirm removal and undo. | Selection changes once per deliberate swipe. Page order is unchanged. The numbered action cannot remove the final page. DocumentHistoryActivityTest |
| P2 window and language | On narrow phones and tablets open a saved page at 200% font scale in Romanian. Invoke both scan actions. Repeat in English. | Readable controls and distinct destinations. Check screen reader labels and compact actions. CaptureIntentAccessibilityTest, tools/quality/test_editor_strings.py |
| P2 recognition | Scan known English and Romanian lines. Compare NFC text and word tokens before correction. | Report exact errors, including accents. Preserve the raw OCR and searchable text. MlKitOcrEngineTest |
| P3 launcher continuity | Compare action strings to the previously published shortcut definitions. | Existing shortcuts continue to resolve. QuickScanTest |

## Reproducing measurements

1. Use the same model, OS image, density, font, navigation and data state for each pair. Keep the emulator idle between samples. Record renderer and concurrent builds. Run only one emulator at a time.
2. Run the existing M00 instrumentation with sizes 1,10,25,50,100 on both trees. Apply only the benchmark fixture wiring to the older tree. Retain all stage times, backup round trips, keyword totals, output sizes and sampled Java, native and process memory.
3. Build the isolated phase2Test variant. Run `python3 tools/quality/launch.py SERIAL --runs 5` on a disposable emulator per version. Distinguish return from a cold start using Android's launch state. Report missing times. Minimize build contention.
4. Compile the same Kotlin crop runner with each version of ImportCropGeometry.kt and the project's Kotlin runtime. Record every row including abstentions. Compare corner error, retained area, remaining background and intersection over union. Geometry fixtures simulate page content, lighting and boundaries. Use photographed pages for optical evaluation.
5. For comparisons with installed scanners, use the same test target and normal free controls. Stop before account, remote transfer or payment. Record observed actions, elapsed time, decisions and resulting crop separately. Leave unobserved metrics unscored.
6. Run distribution and SourceForge script tests, app JVM tests including optional local fixtures, both release lints, optimized smoke, and verify unsigned package identity, native alignment, pack integrity and private mappings. Repeat affected checks on localized resources.

## Checking save durability

Use an empty, disposable, userdebug API 34 emulator with snapshots disabled, virtual scene camera and the isolated optimized review app. Never run this interruption scenario on a phone or a shared emulator. Capture one page, keep the original, save and reopen from a cold start. Create a separate unsynced 32 KiB control file outside the library. Collect three snapshots in a private directory.

1. For each stage (`pre`, `restarted`, `reopened`), copy the quiescent synthetic `rme-library.db` and any `-wal` sidecar into a subdirectory of that name. Record the SHA-256 of every regular file under the app's document-library directory, one lowercase digest per line in `STAGE.sha` beside the subdirectory. Record control length and package identity separately.
2. After `pre`, stop only this disposable emulator abruptly, without a guest sync or a snapshot. Boot the same disk image. Collect `restarted` before launching the app and `reopened` after launching it. Run `python3 tools/quality/check_save_restart.py PRIVATE_DIRECTORY`. A surviving unsynced control makes a pass weaker evidence of cache loss. Compare with the previous build.
3. Separately run the writer test on the oldest supported API and a 16 KiB runtime. The app syncs page and source files, requests sync for optional thumbnails, persists the revision directories before handing off to Room and requests FULL synchronous writes on database open. The schema and file format are unchanged. Check write latency on representative storage. Emulator exit does not simulate all physical power failure modes.

## Follow-up validation

Prioritize physical camera and reader checks, matched performance runs, accessible operation by touch, large documents under memory pressure and independent upgrade and Play delivery validation. Retest scanner-provider behavior separately from native image processing. Keep unresolved device reports open until reproducible. Validate Play edge-to-edge diagnostics on the delivered build. Do not suppress dependency warnings to change the result.

The encrypted vault, new authentication flows, scanner modes, formats, OCR engines, cloud services and monetization are outside this release. Historical work remains separate.

## Additional scan quality gate

Use synthetic inputs only. Keep the 1.9.2 baseline, checkpoint c92c1f26 and current runs distinct. Record the app, OS, device, capture mode, lens, resolution and conditions. Stop builds during measurements. Retain the source hash, individual samples, median and nearest-rank p95. Never pool runs from different setups.

| Area | Setup and action | Observable gate |
|---|---|---|
| Q12 | Run the original and extended CropBenchmark scenes and the seeded CropAudit separately. Inspect all four corners and shaded columns. Repeat with physical cards and receipts on a fixed stand. | At least 98% of each proposed straight sheet remains. Reject clipped, blank and false-edge controls. Manual corner adjustment and Keep original remain available. No automatic application. |
| Q12 preview | Stage both 3024 × 4032 synthetic photographs on a disposable test install. Run CropPipelineTest with charts=yes. Compare the same input across builds at full size. | All four inside markers remain, outside markers disappear, corrected dimensions agree with source geometry, hashes match and temporary workspaces close. |
| Cleanup | Run LocalDocumentCleanupFilterTest, OpticalChartTest and DocumentCleanupExportInstrumentedTest. Inspect dark blocks, saturated patches, the weak rule and fine type before and after JPEG. | No new halo or erased rule. Check resolution, colour error, clipping, OCR and unchanged source pixels. Previously saved cleanup settings use the revised renderer on the next render. |
| Receipts | Run ReceiptRegionalTest, OpticalRecognitionTest, ReceiptRecognitionInstrumentedTest and ReceiptActivityTest. Use both split and whole rows, conflicting totals and ambiguous dates. Test cancellation, review and correction. | Compare ten normalized fields against known values independently of literal row recognition. Preserve uncertainty and user edits. Keep table literal controls unchanged. |
| Camera | On isolated phase2Test only, opt in with syntheticCamera=yes for CameraStageTest and ScanTimingTest. Grant camera access to the test package. Repeat five single shots, eight consecutive captures and three separate instrumented binds. | Report preview, first focus and exposure convergence when available, file callback, review, editable controls, saved PDF and chooser preparation separately. Confirm the PDF opens. Do not equate opening a chooser with delivery. |
| Reader | Open a locally granted 275-page synthetic PDF three times. Reset frame statistics and repeat four identical swipes. | Verify page progress, jank, frame percentiles and process memory. Keep the existing isolation and per-call pixel budget. |

For timed delivery, verify the local phase2Test and m04R8Smoke APK identities on a disposable emulator. Use syntheticCamera=yes and syntheticReceiver=yes only with the synthetic scene. Run ScanTimingTest.sendToTestReceiver, confirm different UIDs, then verify a fresh PDF with a complete trailer in the receiving test cache after each trial. Check the real Android chooser separately. The optimized smoke runner accepts opticalOnly=true for four offline receipt, table and card workflows.

Use optics=yes for the full input sweep. Count NFC characters including diacritics. Preserve unsuccessful trials. The 80-scene follow-up uses seed 8291 and the independent repeat uses 19737 with the same generator. Keep commercial comparisons local and limited to available free controls. Actual output is required for a quality ranking. Emulator timing alone cannot establish one.

### Physical processing checkpoint

Run only on isolated development builds with synthetic data. Retain the prior qualification for unchanged paths. Never point a live camera at an uncontrolled scene.

| Check | Setup and action | Observable result |
|---|---|---|
| Auto Enhance | Run AutoEnhanceDetailTest and OpticalChartTest with optics=yes. Compare the same input through the full JPEG writer. | Retain light steps and RGB differences, preserve alpha and source bytes. Count green 255 on the highlight strip, patch error, noise, bar and faint-line contrast, and exact OCR lines. Check pale ink by eye with the original available. |
| Document Cleanup | Run LocalDocumentCleanupFilterTest including thin rows and mixed alpha, then compare the chart and two corrected photographs to b0a2b50e. | Identical output pixels on the generated cases and identical JPEGs for the same encoder. Preserve the existing enclosed-print and sharpening limits. |
| Receipts | Run ReceiptFieldAuditTest, then independentPrintedTotals with optics=yes. Review two different labelled payable amounts, a VAT-only summary and a four-digit card suffix. | Score each normalized field independently. Do not select either conflicting total or treat card references as payments. The user can correct the draft. |
| OCR | Run OpticalRecognitionTest.isolateRomanianRecognition with optics=yes. Compare two fonts, four Romanian phrases and an English control. | Record literal NFC edit counts for raw recognizer bitmaps and normal PNG and JPEG ingestion. The secondary comparison without combining marks is diagnostic only. Never change recognized text to match a dictionary. |
| S25 replay | Stage only the two hash-checked synthetic chart JPEGs from Q12 as chart-26.jpg and chart-27.jpg under cache/shared-pdfs in isolated phase2Test. Run PhotographedPageTest with physicalCharts=yes, optionally inspect=yes for local diagnostic derivatives. | Keep four interior marks and exclude the orange references. Check full-size correction, OCR, an independently readable one-page PDF and cleanup. Delete only test derivatives when finished. Report separately from live capture. |

The filter remains opt-in. It reuses the bounded histogram and row writer. The 4th and 96th percentiles now anchor a curve with room for tones above and below them. The same limited offset is applied to RGB. Saved settings are unchanged and can render differently. Receipt suggestions still require review. No new permissions, services, dependencies, storage format or network behavior.

### Full-resolution filter performance

The export writer keeps the full-resolution histogram, perspective correction and JPEG settings. Cleanup reuses column coordinates and scanlines. Large bitmap exports can use four workers on devices with at least six visible CPUs and a heap limit of at least 256 MiB. The input must be at least one megapixel and no wider than 4096 pixels. Each worker handles 40 rows plus neighbouring rows for sharpening. Only one export at a time can allocate bands. The calling thread reads and publishes rows in order. Other requests use serial processing. Auto Enhance checks channel headroom in the direction of the tone shift. Neutral controls skip redundant per-pixel work. Neither change adds persistent caches, permissions, native libraries or network access.

| Check | Setup and action | Observable result |
|---|---|---|
| Arithmetic | Run AutoEnhanceDetailTest against the prior two-sided clamp with mixed alpha, extremes and manual settings. | Identical ARGB output for both signs and zero. |
| Ownership | Run LocalDocumentCleanupFilterTest across band boundaries, odd dimensions, overlapping exports, interruption and write failure. | Exact serial pixels, no worker access to bitmap callbacks, ordered writes, no leaked parallel slot. |
| Device replay | On isolated test installations alternate prior and current builds. Export both corrected Samsung synthetic photos ten times per build. Compare full JPEG hashes and recognized text. Time decode through encode separately from capture. | Median Cleanup below 1000 ms, Auto Enhance below 750 ms where possible. Retain all markers, dimensions and OCR tokens. |
| Corpus | Compare both filters on the same photographed pages, chart, ten digital sheets, simulated shadow and large pale ink page. Reopen single-page Cleanup PDFs and compare embedded streams. | No changed pixels, OCR or JPEG bytes with the same encoder. No source resizing or extra PDF recompression. |
| Stress | Export 1, 5, 10 and 20 pages. Cancel one export then retry. Stop and resume the activity during an export. Exercise the serial path on two emulator cores. | No progressive slowdown, partial successful result or lost work. A resumed export matches the uninterrupted control. |
| Physical acceptance | Fix a camera above a printed synthetic page. Compare original and corrected borders, ink, faint colour and fine detail in even light and under side shadow. | Record live shutter and review times separately from replay. Require human assessment before making real-world quality claims. |

The S25 Ultra matched replay measured 632 ms median and 642 ms p95 for Cleanup. The combined build measured 624 / 643 ms for Cleanup and 677 / 707 ms for Auto Enhance in separate 20-output runs. The 11.31 MP fixture took longer than one second in both filters. These are isolated development-build results on synthetic content. Printed-page acceptance and physical camera timings remain open.

### Automated hardening after fd5f1533

Use [the quality harness](../../tools/quality/AUDIT.md) with synthetic data and separate output directories. Retain the immutable historical comparator and the pre-fix failure. Never use personal receipts. A passing measurement threshold cannot override evidence of a regression.

| Area | Setup and action | Acceptance |
|---|---|---|
| Receipt evidence | Run ReceiptReplayTest and ReceiptStressTest, then import the two synthetic receipt designs in ReceiptActivityTest with receiptStudy=yes. Compare original and positioned OCR and open the evidence. | Recognize the payable amount despite accented tax labels and intact spaced separators. Preserve the printed text and conflicting amounts. Withhold a split decimal containing currency, even after a dotted leader. Verify manual correction. |
| Page protection | Run ImportCropGeometryTest and SceneAudit with both recorded seeds. Compare proposals to independent ink masks and the chart and display replays. | Withhold a single half of a spread and a fit that cuts a bent edge. Accept a straight side touched by a brief reflection. Preserve manual adjustment and original bytes. Report abstentions and false positives separately. |
| Camera | On isolated test installs only, run the five-shot CameraStageTest and the single, batch and local share ScanTimingTest cases with syntheticCamera=yes. Pregrant CAMERA to the disposable phase2Test package on API 26 and 27. | Keep driver dispatch distinct from capture invocation, capture start, delivery and usable review. Compare matched targets and monitor tails. Stop live capture when the synthetic scene is lost. |
| Recovery | Interrupt RecoveryProcessJourneyTest after its synthetic checkpoint, then reopen, rotate, cancel and explicitly append. | The original digest and rotation survive. No implicit append. Verify edits, OCR, annotations, save and independent PDF rendering separately. |

The two 1,080-scene runs had zero protected-ink cuts after correction. The first seed still produced proposals on 75 of 270 controls, principally blank rectangular objects and nested edges. The 960 held-out generated receipts yielded 525 correct payable values, 255 missing and 180 correctly withheld, with no incorrect payable suggestions. These measurements do not establish accuracy on unseen customer documents. The older Android Romanian OCR threshold remains unmet. Keep edits and crop review available.

A live display benchmark measures a photographed screen only. Keep digital imports, archived photographs and live results separate. The owner selected the display protocol in place of a print requirement. Compare both app orders and retain unsuccessful attempts. Keep private camera diagnostics, optical images, raw numbers and commercial previews outside distribution builds and version control.

### Reopened digital quality qualification, version code 27

Use synthetic files on isolated installations. No camera access is needed for this pass. Keep earlier physical measurements separate. Original pages and reviewed text remain authoritative. Previously saved filter recipes may produce a different preview or export when rendered again. No schema, permissions, model or export profile changes are involved.

| Setup and action | Observable result | Regression coverage |
|---|---|---|
| Start a single-page retake using the test backend. Cancel or fail the replacement. | Review shows the original page. A successful replacement affects only the selected page. | ContinuousCaptureActivityTest |
| Import unequal printed leaves, then two separated pages and a blank inset on a bright mat. | Keep supported narrow bindings together. Withhold an ambiguous competing outline. Check all outer marks before accepting a crop. | PrintedSpreadCropTest, OffsetSpreadCropTest, NestedCropTest |
| Render the same shaded original with Auto Enhance and Document Cleanup. Reopen, export and compare dimensions and source digest. | Sparse dark print stays distinct from background noise. Broad uniform shade can lift without treating an enclosed dark panel as paper. Preserve ink steps, faint colour and original bytes. | AutoEnhanceDetailTest, DocumentCleanupTonesTest, FilteredJpegPageWriterInstrumentedTest |
| Recognize a known-size 2250 × 3000 JPEG. Interrupt the second read and repeat with cancellation. | On eligible heaps keep 2400 pixels on the long side. A failed regional read can fall back to 1500 pixels. Cancellation closes streams and stops. | OcrBitmapDecodePolicyTest, MlKitOcrEngineTest |
| Copy text from a searchable page containing side labels. Repeat with prose columns, staggered headings, manually corrected text and redacted areas. | Group supported labels with their lines. Preserve ambiguous and independent text groups. Keep corrected text and exclude redacted content. | LabelledReadingOrderTest, EffectiveOcrSearchablePdfInstrumentedTest, SearchRedactionInstrumentedTest |
| Import a synthetic receipt with a fused monetary label conflicting with an explicit total. | Leave the disputed value for human review. A matching row or an unrelated description must not invalidate a supported total. | PayableEvidenceTest, ReceiptActivityTest |

The regional decoder is limited to JPEGs with a known size up to 8 MiB, a long side of 2801–3999 pixels and a sufficiently broad short side. It requires a heap of at least 128 MiB and a combined target and scratch budget of 7 million pixels. It draws one strip at a time, detaches the canvas and sends one complete page to the existing recognizer. Other pages keep the bounded sample policy. Recognition can still miss marks, accents, amounts or row associations. Review numbers against the original. Full-bleed bars and near-invisible boundaries still require manual crop inspection.

### Single-page review, reversible PDF storage and selective recognition

The reference for this iteration was 3411efe9. Use generated documents, archived synthetic inputs and a test capture backend with camera access denied. Keep visual evidence and comparison files private.

| Setup and action | Observable result | Regression coverage |
|---|---|---|
| From empty Home, supply one page, keep the original and save with the suggested name. Repeat through corner adjustment, Back and retake. | One fewer tap on the direct route. The crop choice remains explicit. Only the confirmed page reaches the editor. Cancellation keeps the original. | ContinuousCaptureActivityTest, isolated Home-to-save walkthrough |
| Queue two different pages. Change selection, reorder, preview and confirm. Repeat with large text, narrow landscape and tablet layouts. | All four handles remain accessible. No single-page navigation noise. Batch actions and the selected page remain distinguishable. | ContinuousCaptureActivityTest, LibraryUiTest, layout screenshots |
| Open receipt review in English and Romanian. Edit a date and a decimal amount. Cancel and reopen. | Temporary review and ambiguous values are described in the selected language. Existing manual choices and cleanup remain available. | ReceiptActivityTest, test_capture_review_strings.py |
| Export an ordinary and a searchable document with repeated pages and distinct text. Test an incompressible image, storage exhaustion, corruption and cancellation. | Recover exactly the same encoded image and page instructions. Identical images can share storage within one document. Text, annotations and coordinates stay page-specific. Never accept incomplete output. | PdfJpegStreamTest, LosslessPdfInstrumentedTest, PdfQualityInstrumentedTest, independent rendering comparisons |
| Recognize a sparse upright Latin JPEG, an isolated heading, tightly printed receipts and unrelated columns. Interrupt a read and repeat on a small heap. | Retry only with evidence of missing strokes and enough memory. Preserve previous lines and amounts. Associate only well-supported rows, keep ambiguous columns independent and preserve user corrections. | AdaptiveOcrTest, OcrAmountRowsTest, OcrBitmapCleanupTest, MlKitOcrEngineTest, OcrReviewRerunInstrumentedTest |

The normal and searchable paths reuse the existing PDFBox writer and platform deflater. For eligible JPEGs of 8 KiB through 4 MiB, keep the compressed representation only after byte verification and savings of at least 512 bytes and 1%. Reuse requires full byte equality. Raw JPEG, direct copy, strict redaction and PDF/A paths retain their existing handling where packing is disabled. User-selected reduced profiles still have their stated quality tradeoffs. Repeated layouts benefit more than noisy photographs.

The recognizer uses the existing local engine, bounded region decoder and Document Cleanup. A page with at most two lines can receive one extra recognition after a stroke check. This retry requires more than a 128 MiB heap and sufficient headroom. It cannot change the image or rewrite a retained line. A new line association is not independent confirmation of the digits. Compare amounts, punctuation, accents and reading order with the original, especially for small print and mixed scripts.

No new permission, library, network service, model, database migration or retention policy. Human first-use, spoken feedback and physical camera acceptance are separate from synthetic workflow verification.

### Adaptive review, directed saving and receipt language

This pass followed 74d6000b. Use an isolated install, an injected synthetic page and denied camera access. Keep captures, installation details, comparisons and release artifacts private.

| Setup and action | Observable result | Regression coverage |
|---|---|---|
| From ready Home choose Scan, trigger the simulated shutter, choose Save to RME and confirm the suggested name. Repeat with Cancel, a custom name and an existing append target. | Four activations for a new original. Dismissing naming retains the capture. The confirmed source remains byte-identical and editable. Append and batch use their explicit review paths. | ContinuousCaptureActivityTest |
| Enter manual adjustment with a portrait page, a landscape page, long receipts and small originals. Drag a midpoint, recreate the activity, reset, nudge and preview. | The picture and handles share a fixed frame. Moving a side preserves its slope and opposite vertices. No changes are published until apply. Verify the resulting page against source marks. | CropHandleTest, CropWorkspaceTest, ContinuousCaptureActivityTest, CurvatureActivityTest |
| Use English and Romanian with TalkBack, large text, narrow landscape and three-button navigation. | Each corner has four directional actions, each side has two. The independent action pane leaves the full sheet visible. Check spoken feedback and reach separately with a person. | LibraryUiTest, CaptureIntentAccessibilityTest, manual review |
| Read a synthetic receipt, inspect the original amount, enter an invalid value, correct it and inspect the reviewed expense. | Localized labels, evidence and errors preserve the recognized text and explicit correction. Workbook evidence retains its existing serialization. | ReceiptActivityTest, ReceiptParserTest, XlsxReviewActivityTest, test_capture_review_strings.py |

The review path uses the existing capture token, session lease, naming dialog and library publication logic. Export PDF and Share PDF remain explicit Android actions. The existing user-configured copy preference still applies. Manual adjustments belong to the in-memory crop review and are cleared with its owner. No change to storage schema, permissions, model delivery, image processing or network access.
