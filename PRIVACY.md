# RME: Private PDF Scanner Privacy Policy

Updated 16 December 2026 for version 1.9.0

RME: Private PDF Scanner is an Android document scanner published by SynapseWorks. This policy describes the
`org.synapseworks.pageharbor` application, version `1.0.0` and later versions that retain the
same practices. It is written for users and supports the app's Google Play distribution.

## What RME PDF Scanner does with documents

RME PDF Scanner processes scan images, OCR text, and searchable-PDF text layers on the device. It does
not operate a document backend, cloud storage service, account system, advertising service, or its
own analytics or tracking service. RME PDF Scanner does not send document images, OCR text, or generated
PDF content to an RME PDF Scanner server because it has no such server.

Scanned pages, user-selected images, Android-shared images, locally rendered PDF pages, and OCR
results begin as active-session data. External content URIs remain user/provider owned and RME never
deletes them. By default an unsaved scan lasts for the active session. PDF import uses a
bounded app-private source copy and temporary rendered page files;
the source copy is removed after preparation and rendered pages are removed on cancellation,
replacement, removal, discard, or session cleanup. Orphaned cache files from process death are
removed when stale.

Recovery is off by default. Under **More → Recover unfinished scans**, you can choose to keep the last completed draft on this
device. The private copy includes page images, original PDFs, accepted edits and completed OCR.
With app lock enabled, you unlock RME before you can resume or discard it. Saving to the library,
discarding the working scan or turning recovery off removes the draft. Drafts are excluded from
portable and Android automatic backups. If your latest edits could not be copied, RME shows a
message and keeps the previous completed draft. Recovery does not file or share drafts. A PDF you explicitly share from a restored draft can remain available to the recipient after you discard or save the draft. App lock protects access through Scanner. It does not encrypt exported files.

When the user explicitly chooses **Save to RME**, RME creates a private persistent library copy of
each page and stores its title, timestamps, page order, rotation/filter state, folder assignment,
thumbnail, and OCR indexing status in a local Room database. If the user has explicitly run OCR,
the recognized page text and safe error category are also stored locally so title and OCR search
work after restart. This private library data is not uploaded, shared, or automatically backed up
by RME. A user may explicitly create a portable backup, optionally encrypt it with a password, and
choose its destination through Android's system file picker.

A temporary searchable PDF or share copy may be held in the app cache only while it is needed for
the requested save, share, retry, or cleanup operation. RME PDF Scanner removes prepared searchable
PDFs after success, failure, cancellation, or discard; completed share copies are cache data and are
cleaned when stale. RME PDF Scanner disables Android backup and excludes its private data from cloud
backup and device transfer.

## Saving and sharing

RME PDF Scanner uses Android's system file picker for selecting imports and save destinations, and
Android's share sheet for receiving supported user-shared files and sending exports. The user chooses
the source, destination, or receiving app. If the user selects a third-party storage provider or share
target, that provider handles the selected file under its own terms and privacy policy. RME PDF
Scanner does not receive that provider's account credentials and requests no broad storage access.

### Optional computer handoff and automatic filing

**Send to computer** opens a verified RME Sync installation with temporary read access to a prepared PDF. The companion handles the next steps under its own settings. Scanner checks the companion package and signing identity. It can ask Android to open the companion or its installation page.

**Automatic filing is off by default.** On Android 10 or later, select More → Automatic filing and choose a dedicated subfolder in Downloads. You can close the dialog without turning anything on. Only **Turn on phone copies** starts copying. A folder selected in an older build without this confirmation stays off until you approve it again.

Each time you save a new camera scan to RME, Scanner also writes a named PDF to that folder. This applies to new scans made entirely of camera pages. It excludes imports, edits to saved documents and recovery checkpoints. Copies are outside Scanner’s app lock. The name and contents can be read by other apps with access to the folder. An app already authorized for that folder can act on new files immediately. Choose a new, empty folder if you want to keep copies only on the phone.

Local copies continue before pairing and while computer delivery is paused. **Stop creating phone copies** stops future copies and status checks. Existing files remain until you delete them manually. Deleting a library entry, clearing Scanner data or uninstalling Scanner does not remove exports, backups or copies on other devices.

**Computer delivery is separate.** In RME Sync, approve the folder, the paired computer and delivery. A previously approved folder may already be monitored. Use Sync to pause or revoke delivery and review queued transfers. Stopping phone copies or disconnecting status checks in Scanner does not withdraw Sync permissions or cancel transfers. Pausing Sync does not stop Scanner from creating phone copies.

If you choose **Link folder and open RME Sync**, Scanner shares the relative folder path with the verified companion on this phone. It does not give Sync file access. Scanner can ask for the approval state, destination label and delivery receipts, using identifiers derived from the PDF name and contents. For approved background delivery on Android 14 or later it can also signal a new scan without including the document. Scanner stores the selected path, consent settings, receipt identifiers and status in private app storage. **Stop status checks in Scanner** ends this connection while keeping phone copies on. Earlier receipt records may remain until you clear app data or uninstall. Sync manages its own file access, retention and transfers to the computer.

### Search, reminders and launcher actions

Related-document suggestions, reminders and OCR search use on-device data. Optional reminders use Android alarms and a generic notification. Android 13 and later require notification permission to show it. Scanner can reschedule reminders after startup, an update or a time change. Your launcher can see shortcut and widget labels and icons. They contain no document previews or names. A quick action still respects app lock.

Search and redact works on a separate copy. OCR can miss content and corrected text can lack reliable positions. The safety margin can also cover nearby words or images. Check the image on each page, including adjacent content, and add manual masks before sharing. Only the blacked-out regions are removed in the image-only PDF. Original files, the library, existing exports and backups keep their previous contents.

### Optional support links

For version 1.9.0, donations are available only on the website and through **More → Donate** in the GitHub distribution. The Google Play app has no donation entry, payment links or donation page link. Feedback, privacy information and rating the app remain available in both distributions. All document tools are free.

Choosing a provider or the donation page opens a public HTTPS link in a compatible app or browser. The support page can use the app language. Scanner includes no scan, OCR text, account details or payment identifier in these links. The external service may receive your IP address and use cookies or an existing login. Its privacy terms apply. If you choose **Copy link**, Android receives the public URL on the clipboard. Scanner does not process payments, read your payment details or unlock features for donations.

## Google ML Kit and Google Play services

RME PDF Scanner uses Google ML Kit Document Scanner, bundled Latin text recognition, and optional
Chinese, Japanese, Korean, and Devanagari OCR models delivered through Google Play services.
Document scanning and OCR content processing occur on-device after the required component is
available. According to Google's ML Kit documentation,
the SDK does not send document images, video, text input, or text-recognition output to Google.

ML Kit may send encrypted technical diagnostics to Google. Google documents these as device and app
information, feature events and configuration, input and output sizes, processing time, error codes, and device or installation
identifiers. Google uses these metrics for diagnostics, usage analysis, reliability, improvement and abuse detection. See [ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) and [ML Kit terms](https://developers.google.com/ml-kit/terms). This is SDK data
collection outside RME PDF Scanner's own code; it is not advertising and does not include document
content. ML Kit and Google Play services are governed by Google's terms and privacy practices.

The document scanner and optional OCR scripts may obtain resources through Google Play services. Consequently,
RME PDF Scanner does not promise that a device can acquire or update every Google-provided component
without network access, even though the app itself declares neither the `INTERNET` nor
`ACCESS_NETWORK_STATE` permission and does not itself send document content to a server.

## Offline languages and Google Play reviews

In the Google Play edition, open More → Offline languages to choose a language and confirm the download. Google Play supplies the Romanian, Irish or shared multilingual pack. Play uses device metadata and the app version to deliver compatible packs and maintain them after updates. Google says it encrypts this data and deletes it after a fixed retention period. A download request identifies the pack. It contains no scanned pages, OCR text or translation drafts.

The standalone GitHub APK does not contain these packs. A sideloaded install may be unable to download them through Google Play.

RME verifies each pack before installing it in private storage excluded from automatic backup. Translation runs on your device after installation. If the language pack needs more memory than is available, close other apps and try translating one page at a time. Some devices cannot load the pack even for one page. You can remove a pack in Offline languages. Removing the shared pack removes all its languages. Removing a pack leaves your saved documents and exports in place.

If you choose to rate RME through the Google Play review prompt, Google Play handles the rating and any text you submit. Reviews are generally public. In closed testing they are shared privately with the developer. You can delete your review through Google Play or your Google Account.

Google explains its handling of [asset delivery](https://developer.android.com/guide/playcore/asset-delivery#data-safety) and [Play reviews](https://developer.android.com/guide/playcore/in-app-review#data-safety).

## Other local processing

Scanner reads QR codes, extracts receipt and table fields, and prepares Office files on the device. A QR result does not open a website automatically. Selecting a link opens the destination under its own privacy terms. Offline translation, PDF editing and conversion may use private working copies. Keep external files, including unencrypted portable backups, in a location you trust.

You can draw a signature and optionally keep a reusable template on this device. Templates are excluded from portable and automatic backups. Removing a template does not remove marks you already placed in documents, exports or document backups.

## Clipboard and contacts

When you choose Copy, Android’s clipboard receives the selected text, such as recognized text, a QR result or an edited draft. Android and apps with clipboard access control what happens to that copy.

If you choose to save a reviewed business card as a contact, Android opens the contact editor with the fields you selected. The contacts app handles the save and any account sync you have enabled.

## Permissions and security

RME PDF Scanner declares no `INTERNET`, `ACCESS_NETWORK_STATE`, broad-storage, account, location,
contacts, microphone, phone, or advertising permissions. Google auto scan in Tools handles its own camera access.

Starting with version 1.8.0, RME asks for Android camera permission when you choose to allow capture in Document, Batch, Book, ID card, QR, business card, receipt or table mode. Document, Batch and Book use AndroidX CameraX on the device. They require no account, model download, audio recording or network processing. Leaving the camera or locking the app releases it. You can also select a file or open Google auto scan in Tools.

Captured pages stay in private temporary files. Cancel discards a pending capture. Review corners, Use these pages and Review book split add the reviewed capture to the open document. Crop changes and book splits require separate confirmation. In Book review, Keep spread retains the single captured image. RME normalizes image orientation locally before adding pages. Unaccepted capture pages do not survive process death. The next capture-store initialization removes orphaned captures.

Files shared from RME PDF Scanner use a non-exported
FileProvider with temporary read access limited to the exact URI granted by the app. Its configured
roots cover private cache areas required by imports/exports and the private library used to reopen
saved pages; no directory is independently browsable through the provider. The exported launcher Activity accepts only supported image/PDF send
intents and validates every incoming URI before it enters the active document.

## Retention and deletion

From version 1.8.0, deleting a saved document moves it to the Recycle bin. It is excluded from active
search and new portable backups. The document and its data remain in app-private storage until the
user restores it, permanently deletes it, empties the bin, clears app data, or uninstalls the app.
Permanent deletion may complete file cleanup on a later startup if interrupted. RME retains opaque
local document IDs to prevent an older backup from silently recreating a known deleted document.
These markers contain no names, document text, thumbnails, or content hashes. Deleting a folder
keeps its documents and moves them out of that folder. Users separately control files they import,
export, back up, or send through Android. Deletion in RME does not remove those external copies. Android or third-party destination providers may apply their own
retention policies. For ML Kit diagnostic data, consult Google's applicable privacy documentation and
request mechanisms.

## Contact

For source and product questions, use the project's issue tracker:
<https://github.com/lucianRME/rme-pdf-scanner/issues>.

The public policy is available at <https://synapseworks.org/rme-pdf-scanner/privacy/>. For privacy
or security concerns, contact [security@synapseworks.org](mailto:security@synapseworks.org).

## Changes

If RME PDF Scanner changes its permissions, data handling, dependencies, storage, or sharing behavior,
SynapseWorks will update this policy and its Google Play Data safety declaration before distributing
the changed build.

## Splitting book pages

Book split analyzes a bounded image copy locally after an explicit user action. It adds no SDK, model download, network processing or permission. Proposals are reviewed before Use; uncertain pages can remain unchanged. Original sources are never opened for writing. Accepted halves are separate upright JPEG sources, with fresh per-half OCR and the existing editable visual settings. This is straight-line splitting, not curvature correction or redaction/sanitization. Original PDF provenance can remain in the document even when its raster page is split.

Private `cache/book-splits` workspaces hold bounded snapshots, previews and derived outputs. Cancel, backgrounding, recreation and app lock close review; owned workers settle and remove unpublished files. Use transfers completed halves to the existing session/library/backup lifecycle. Replaced app-temporary sources are released only through existing source leases; external/library source bytes are not rewritten by splitting. Unsaved book review is not recovered after process death; orphan workspaces are removed when the book store next initializes in a new process. Saved library pages have their existing durable lifetime. Public policy/release publication remains separate.


## Reviewing page curvature

The local page-curvature workflow analyzes a bounded upright image and proposes nonlinear vertical text-line correction for supported mild curves. It uses original Kotlin geometry and platform bitmap sampling, with no new dependency, model download, permission, network or document upload. Ambiguous inputs can remain unchanged or use explicit manual review. It does not restore obscured detail, recover horizontal foreshortening or promise physical-book/OCR quality.

Before acceptance, private `page-curvature` cache files belong to an opaque review owner and a document-session lease. Draft changes always resample the same unfiltered source snapshot. Explicit Use publishes a new upright JPEG source with fresh page/OCR identity; inherited visual adjustments apply once downstream. Original bytes are not rewritten. Cancel/failure/background/lock/recreation release staged files after workers settle. New-process store initialization cleans abandoned workspaces; unsaved review is not recovered after process death. Accepted files transfer to normal session/library ownership and cleanup. External originals and original PDF provenance remain separate; this is not source-PDF sanitization.

## Handwritten signatures

Handwriting is an on-device visual mark, not certificate-backed signing, identity verification or document-integrity certification. The pad records spatial points only, with no handwriting timing/pressure profile. Unsaved drawings remain in memory and are discarded on Cancel, lock, backgrounding or document replacement; configuration recreation retains the draft. Reusable templates are saved only by explicit Save/Replace, under app-private `noBackupFilesDir/signatures`. They are excluded from both portable document backup and automatic cloud/system backup. Rename and Delete manage the reusable asset; deletion does not erase frozen copies already placed in documents, history frames, export captures or previously exported/shared files. Uninstall/clear app data removes the private template library; no physical secure-erasure claim is made.

A saved library file is bounded and atomically replaced on an IO worker. Failed new writes preserve the previous library. Pending writes are cleaned after failure/cancellation and on the next library open; a process killed during a write may retain a pending file until that cleanup. Corrupt libraries fail closed and are not overwritten by a new Save. Explicitly saved assets can survive subsequent placement cancellation: template management is separate from document Undo/Redo.

Placed signatures contain immutable grouped vectors/styles in the editable document layer. Library reopen and explicit plain/encrypted document backups retain these copies, independently of template names or deletion. PDF/JPEG exports flatten final appearance; source bytes and original-source OCR policy stay unchanged. Secure redaction operates on the final composed appearance, with the existing image-only verifier; a decorative signature does not securely redact content. Existing M11/M12 geometry changes reject annotated pages rather than moving unchanged coordinates to new geometry. Room7 adds a no-DDL migration from Room6 to guard the new grouped layer encoding; backup6 requires reader6 and still reads supported older formats. No dependency, permission, telemetry, network processing, proprietary asset or model download is introduced. Public release/publication remains separate.
