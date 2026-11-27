# VaultDupe

VaultDupe is a Java 17 storage analyzer and duplicate finder. The backend scans a selected folder, reports exact and visually similar image groups, caches scan hashes in SQLite, and keeps scan history. Scanning is read-only: it does not modify or remove files.

## Share the Windows app

Download the latest portable Windows build from [GitHub Releases](https://github.com/anikanandish/vault-dupe/releases/latest). Extract the ZIP, then double-click **Start VaultDupe.bat**. The package includes Java and the demo folder, so friends do not need to install Java or Maven. It scans folders locally on their own computer; the app is not a browser-hosted service.

Each `v*` Git tag triggers a Windows package build and publishes it as a GitHub Release.

## Build and run

From the repository root in PowerShell, launch the desktop application with:

```powershell
mvn javafx:run
```

Choose a folder in the app and click **Start scan**. The desktop screen includes duplicate groups, image previews, a size-proportional storage map, progress and cancellation, scan history, and explicit recycle-bin/hard-link actions. To run the command-line scanner instead:

```powershell
mvn exec:java "-Dexec.args=C:\Users\your-name\Downloads"
```

Replace the example folder with an existing directory. View the last 20 scans from the command line with:

```powershell
mvn exec:java "-Dexec.args=--history"
```

The local database is `data/vaultdupe.db`; Maven's project cache is in the ignored `.tools/m2repo` directory. No scan fixture or test data is created by the application.

## Scan pipeline

1. Traverse regular files without following symbolic links. Unreadable paths are skipped and reported as warnings.
2. Group files by size, then compare a SHA-256 digest of the first 4 KiB to reduce full-file reads.
3. Stream SHA-256 only for remaining candidates. Reuse a cached digest only when path, size, and last-modified time still match.
4. For supported images, decode a small sampled image, compute a 64-bit difference hash, and use Hamming distance (default maximum 5) to suggest visually similar images. This is approximate matching; review its results before taking action.
5. For non-identical DOCX, PPTX, and text-based PDF files, extract text, normalize it, and compare three-word shingles. Files scoring at least 76% Jaccard similarity are suggestions for review. PPTX slide text comes from the Office Open XML package; PDF text uses Apache PDFBox. PDFs over 250 pages and documents over 200 MiB are skipped with a warning. The scanner does not compare images, charts, layout, speaker notes, or animation, and its score is not proof that two documents are interchangeable.
6. Persist the scan outcome, counts, elapsed timestamps, match types, and warnings in the scan history tables.

The async `StorageEngineService` exposes progress callbacks, cancellation, scan options, recent history, and explicit reclaim operations to the JavaFX UI.

## Recovery actions

Recovery is a separate, explicit API action and never runs automatically after a scan:

- **Trash** asks the operating system to move the selected file to its trash/recycle bin. It fails if desktop trash support is unavailable; it never falls back to permanent deletion.
- **Hard link** is restricted to byte-identical files. It verifies both SHA-256 digests, creates and verifies a temporary link beside the duplicate, then replaces the duplicate path. It may fail across file systems, when files are locked, or where the OS disallows hard links.
- Every requested recovery action is recorded as pending before touching the file, then recorded as successful or failed in `deletion_audit_log`.

Perceptual matches are review suggestions; the hard-link strategy independently verifies exact bytes before acting.

## Database

SQLite tables: `scan_sessions`, `duplicate_groups`, `duplicate_items`, `hash_cache`, `image_hash_cache`, and `deletion_audit_log`. The database and WAL files are local and ignored by Git.
## Demo folder

The `demo-files` folder includes independent examples for exact byte copies, re-encoded images, resized images, a subtle visual edit, and unrelated files. Start the desktop app from this repository and click **Scan demo**; the demo folder is selected automatically. Use **Choose folder** to browse elsewhere.

For a ready-to-follow class presentation, see [the demo walkthrough](docs/DEMO_WALKTHROUGH.md).

## Understanding scan results

- **Identical files**: SHA-256 confirms the file contents are byte-for-byte identical. If you choose, you can keep one and move another to the Recycle Bin. The scan itself never changes files.
- **Similar images**: the scanner compares a 64-bit difference hash (dHash). The displayed percentage means hash-bit agreement, not a probability or proof that pictures are duplicates. Always compare the previews; visual matches cannot be hard-linked by this app.
- **Similar documents**: the scanner compares normalized extracted text from DOCX, PPTX, and text-based PDFs. The percentage is Jaccard overlap of three-word phrases. It does not inspect visual content, layout, or formatting, and it cannot read image-only PDFs; review both files before moving anything. Hard links remain limited to exact SHA-256 matches.
- **Possible space**: an estimate assuming you decide to keep one file from each group. For visual matches it is only a rough upper bound, since the images may be meaningfully different.
- **Selected-folder cleanup circle**: the percentage is the estimated duplicate bytes as a share of the latest scan's total bytes. After moving a file to the Recycle Bin, the circle shows the remaining estimate and how much left the selected folder this session. Recycle Bin contents still occupy drive space until emptied. It updates after scans and recovery actions, not on a timer.
- **Keep this file / File to act on**: choose both explicitly. The app no longer preselects a file that might be moved.
- **Skipped files and warnings**: files that could not be read, changed during scanning, or could not be decoded as images. They are not files the app is asking to remove.
