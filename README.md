# VaultDupe

VaultDupe is a desktop storage analyzer for finding exact duplicate files and reviewing files that may be similar. It scans folders on your computer, helps you compare matches, and lets you choose what to do with them. A scan by itself never changes files.

## Try the Windows app

1. Open the [latest GitHub Release](https://github.com/anikanandish/vault-dupe/releases/latest) and download `VaultDupe-Windows.zip`.
2. Extract the whole ZIP to a folder where you have write access.
3. Double-click **Start VaultDupe.bat**.
4. Click **Scan demo** to explore the included examples, or **Choose folder** to scan one of your own folders.

The portable package includes its Java runtime and demo files; you do not need to install Java or Maven. Scans run locally on your computer. VaultDupe is a desktop app, not a website that uploads or scans your files.

Each `v*` version tag starts a GitHub Actions workflow that builds the Windows ZIP and attaches it to a GitHub Release. If a release is not listed yet, check the repository’s **Actions** tab for the build status.

## What it finds

| Result | How it is compared | What the score means |
| --- | --- | --- |
| **Identical files** | SHA-256 content hashes, with a short hash used to narrow candidates first | A confirmed match means the file contents are byte-for-byte identical. |
| **Similar images** | A 64-bit perceptual difference hash and Hamming distance | The percentage is hash-bit agreement, not the probability that two pictures are duplicates. Review both previews. |
| **Similar documents** | Normalized text from DOCX, PPTX, and text-based PDF files, compared with three-word shingles | The percentage is Jaccard overlap. It does not compare formatting or prove that documents are interchangeable. |

Similar-image and similar-document results are review suggestions. They can include false positives. Hard-link recovery is available only for byte-identical files.

## Review before cleanup

- Select a match group to compare its files, then explicitly choose the copy to keep and the file to act on.
- **Move to Recycle Bin** asks the operating system to move the selected file to its trash or Recycle Bin. If that operation is unavailable, VaultDupe reports a failure instead of permanently deleting the file.
- **Replace with hard link** is limited to exact matches. VaultDupe verifies the file contents before replacing the selected copy; hard links can fail across file systems or when the operating system blocks them.
- **Possible space** estimates the size of extra copies if you keep one file per group. Treat it as an estimate, especially for similar files.
- The selected-folder cleanup circle shows the estimated duplicate bytes as a share of the scanned folder. Files moved to the Recycle Bin may still occupy drive space until the bin is emptied.

## Demo examples

The repository’s `demo-files` folder includes examples of:

- exact byte-for-byte copies
- re-encoded and resized images
- a subtly edited image pair
- similar documents
- unrelated files for comparison

The examples are separated into folders so you can scan the whole demo or inspect one condition at a time. Use **Scan demo** from the desktop app when running from the repository.

For a presentation walkthrough, see [Demo walkthrough](docs/DEMO_WALKTHROUGH.md).

## Run from source

Requirements: JDK 17 and Maven. From the repository root, run the JavaFX desktop app:

```powershell
mvn javafx:run
```

To use the command-line scanner on a folder:

```powershell
mvn exec:java "-Dexec.args=C:\Users\your-name\Downloads"
```

Replace the example path with a directory that exists on your computer. To print the 20 most recent scans:

```powershell
mvn exec:java "-Dexec.args=--history"
```

## How a scan works

1. Walks regular files without following symbolic links. Unreadable paths are skipped and reported as warnings.
2. Groups candidates by size and compares a SHA-256 digest of the first 4 KiB to reduce unnecessary full-file reads.
3. Streams SHA-256 over remaining candidates. A cached digest is reused only when the path, size, and last-modified time still match.
4. For supported images, decodes a small sample and computes a difference hash. Nearby hashes become visual-match suggestions.
5. For DOCX, PPTX, and text-based PDFs, extracts and normalizes text, then compares three-word phrases. A Jaccard score of at least 76% is reported as a suggestion.
6. Saves scan results and recovery-action audit records in a local SQLite database.

The scanner does not compare document images, charts, slide layout, formatting, speaker notes, or animation. It cannot read image-only PDFs. PDFs over 250 pages and documents over 200 MiB are skipped with a warning.

## Local data

Scan history, hash caches, and recovery audit records are stored in `data/vaultdupe.db` relative to the app’s working folder. The database and its SQLite sidecar files are local and excluded from Git.

## Project structure

- `core/engine` — folder walking and exact, image, and document comparison
- `core/hash` — perceptual image hash calculation
- `core/strategy` — explicit Recycle Bin and hard-link actions
- `db` — local SQLite history, cache, and audit records
- `ui` — JavaFX dashboard and storage map
