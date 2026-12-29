# Document lifecycle integrity and preview reliability

## Storage contract

Each save prepares a new private revision with a unique directory. The operation gate serializes publication with edits and stable snapshots. Cancellation is checked before entering the short Room replacement transaction. When delivery fails, the transaction may already have committed. All pages are published together, so the first prepared page's unique path in the stored rows witnesses that revision. Check all document states while still holding the gate.

- A confirmed commit keeps the files. A delivery exception can resolve to success. Cancellation still propagates.
- A confirmed rollback permits removing the new revision. Unavailable verification leaves the files intact and reports the failure.
- Later cleanup, after an open or save, retains the directories containing live pages, source assets and thumbnails, plus revisions held by registered session readers. Missing or inconsistent ownership information defers cleanup. File protection can temporarily consume extra space.

No Room version, backup format, authentication, permission or distribution change is required. Preview images stay owned through display and are released once. A Compose side effect may commit only the owner still represented by the current preview state.

## Reproducing the regression checks

Use a disposable emulator with synthetic inputs and the isolated phase2Test package. Avoid production accounts and personal files.

1. Run LibraryOperationGateTest and LibraryRepositoryInstrumentedTest. The fault helper wraps real SQLite publication for one specific synthetic write. Verify cancellation before commit, cancellation in flight, lost results, denied verification and reopening. Both old and new revisions must survive ambiguous ownership. A later successful cleanup should leave only the live revision after readers release it. Compare the selected and neighboring file bytes, OCR, annotations and document identities.
2. Run ManagedDocumentPreviewTest. Publish an image before an older loading commit, replace requests, cancel the decode, dispose before commit and reopen repeatedly. A displayed bitmap must be usable and each retired owner must recycle exactly once. Exercise rotation with an active preview and return after process death. Verify the page and edit controls remain usable.
3. For an explicit process boundary, run the opt-in test below. Keep the emulator serial explicit. Capture the package UID and first install time, and compare them after updating. Both builds must have the same review identity and signer.

```sh
# Set SERIAL to the disposable emulator. Install the review app and matching test APK first.
PKG=org.synapseworks.pageharbor.phase2test
TEST=org.synapseworks.pageharbor.library.LibraryRepositoryInstrumentedTest#restartAcrossCommittedPublication
RUNNER=$PKG.test/androidx.test.runner.AndroidJUnitRunner
adb -s "$SERIAL" shell am instrument -w -e class "$TEST" -e revisionRestart seed "$RUNNER" &
```

Wait up to 60 seconds for the following command to succeed. Stop the test if it never succeeds.

```sh
adb -s "$SERIAL" shell run-as "$PKG" test -s cache/library-test-sources/revision-committed
```

The marker is emitted after SQLite commits and before control returns to the repository. The host now interrupts the test process. The seed invocation is expected to terminate without a normal test result.

```sh
adb -s "$SERIAL" shell am force-stop "$PKG"
# For upgrade validation, install the candidate review APK with adb -s "$SERIAL" install -r here.
adb -s "$SERIAL" shell am instrument -w -e class "$TEST" -e revisionRestart verify "$RUNNER"
```

Require one passing verification. Run the two stages consecutively without another library test clearing their synthetic fixture. A review build update tests persistence and lifecycle behavior. Release signer continuity and store delivery require separate checks.

## Distribution regression

Run Python unittest discovery separately in tools/release_checks and tools/release_scope. Use the latter's check_distribution.py with --play and --github for packaged artifacts. Both channels must exclude donation actions, resources and links. Reject a single contaminated language split even if all other splits are clean. Generic OCR dictionary terms and ordinary project links remain acceptable.
