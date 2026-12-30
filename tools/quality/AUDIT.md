# Repeating the private quality audit

Use synthetic material and a local development build. Keep outputs under ignored captures directories. Test harnesses and instrumentation are excluded from production.

## Receipt fields

Run the debug JVM tests matching ReceiptStressTest and ReceiptReplayTest. The independent cents oracle produces 960 development and 960 held-out inputs using Java Random seeds 119 and 5381. Split seeds change values, trades and layout choices. Both sets use the same generator, so this measures robustness to those variations only. The generated totals include missing and conflicting labels where abstention is correct. Missing values on damaged receipts count against recall even where abstention is safest. Assert no incorrect payable total and exact fields on clean inputs.

Run PayableEvidenceTest separately for independent retail and invoice examples, partial OCR spacing, competing totals and currencies, tax labels, and positioned rows. Compare every field in both generated splits to the frozen checkpoint, retaining all prior correct values. On the fixed holdout require at least 656 of 780 reference totals, zero wrong suggestions and all 180 abstentions. Never infer damaged cents or join separate plain-text rows.

For a camera-free comparison use the isolated phase2Test driver with the optics argument set to yes. Run OpticalRecognitionTest methods payableAcrossRecognitionPaths, isolateRomanianRecognition and compareInputs. Compare each JPEG with its Android PDF round trip across both recognition paths, with and without coordinates. Count missing totals even when every suggested value is correct. The 48 outcomes represent six layouts observed eight ways. Check direct bitmap recognition against PNG and JPEG for the same Romanian text. Keep literal scores separate from diagnostic scores that ignore accents.

For machine-readable output, set RME_AUDIT to a new private absolute directory. Optional RME_REPLAY points only to the owner's synthetic study results folder. The 12 observations are text from two sheet designs. Count precision as correct / (correct + incorrect) and recall as correct / (correct + incorrect + missing) for fields with reference values. Report correct abstentions separately. Never include personal OCR.

On a disposable phase2Test install, stage synthetic JPEGs only. For each page 2 and 3 supply cache/study/{page}-{source,plain,clean,live,render}.jpg from the original sheet, both digital outputs, one camera original and the corresponding rendered PDF. Use receiptStudy=yes with ReceiptActivityTest#receiptStudy. The picker result is supplied by the test. Verify all ten payable totals and compare the plain and layout-aware parses. The separate correction test checks original evidence, review and manual edits.

## Geometry and image filters

Run from the root with JDK 17 after caching the project's Kotlin toolchain.

    bash tools/quality/scene-audit.sh captures/quality/first-run 829101
    bash tools/quality/scene-audit.sh captures/quality/second-run 127904

Use new directories. Save the JDK, OS and font environment with comparisons. Each seed gives 810 pages, 270 controls and 270 registered RGB fixtures with six renderings each. SceneAudit generates inverse-mapped paper masks independent of the detector. IoU, retention and background are fractions of union, visible paper and proposed area. Lost ink counts excluded dark pixels inside an inset content mask. Any nonzero value requires inspection. An abstention keeps manual adjustment available. A proposal on a negative control is a false positive, even if a white rectangle is observationally indistinguishable from unprinted paper.

The host engine checks registered channel statistics, source immutability and dimensions. Pixel-array hash codes provide a quick comparison only. Keep the existing Android decoded-pixel and full-resolution JPEG equivalence checks for qualification. Do not compare host timings across machines or infer physical OCR from generated glyphs.

For a separate Android replay, stage the forty synthetic display photographs as cache/study/marked-0.jpg through marked-39.jpg, sorted by study path. Run CropPipelineTest#archivedDisplay with archive=yes. Compare normalized clockwise corners to the independent marker centers. Also run compareOriginals with charts=yes on the two frozen camera charts for actual full-resolution application. CameraStageTest requires syntheticCamera=yes. Its saved callback includes camera, encoder and file work. Callback timestamps do not identify sensor exposure duration.

## Regression screening

Use one JSON file per version, with nonempty revision, version, device, android, build, runtime, fixture, sha256 and method fields and a measurements object. Each key begins with a rule name in compare.py and can include a colon and observation label. Values are arrays of finite nonnegative numbers. For example, use latency_ms:review for shutter-to-review pairs, functional or privacy with one for success and zero for failure, and incorrect_total or content_loss with zero for success. Supply matched denominators for rates and matching conditions in the metadata. Include the real fixture digest and record the actual revision, including any test-only differences. Keep acquisition types separate.

    python3 tools/quality/compare.py baseline.json candidate.json > comparison.json
    python3 -m unittest discover -s tools/quality

Exit 1 requires investigation of a threshold, missing measurement or incompatible setup. The comparison retains input values, sample counts, median, nearest-rank p90 and p95, population SD and absolute and percentage changes. Percentages relative to zero are undefined. A single observed integrity, privacy, functional, content-loss or incorrect-total violation requires review even in a long series. A pass cannot waive a known regression. Preserve historical files and record root cause and retest evidence separately.
