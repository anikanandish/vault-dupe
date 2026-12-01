# VaultDupe

<p align="center">
  <img src="docs/assets/vaultdupe-readme-banner.svg" alt="VaultDupe: local storage analysis — find the copies, compare carefully, choose what happens next" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/anikanandish/vault-dupe/releases/latest"><img src="https://img.shields.io/badge/Download-Windows%20app-25c6dc?style=flat-square&logo=windows11&logoColor=white" alt="Download Windows app" /></a>
  <img src="https://img.shields.io/badge/Java-17-3976a8?style=flat-square&logo=openjdk&logoColor=white" alt="Java 17" />
  <img src="https://img.shields.io/badge/UI-JavaFX-214b73?style=flat-square" alt="JavaFX desktop UI" />
  <img src="https://img.shields.io/badge/Scans-Local%20%26%20reviewable-168f9e?style=flat-square" alt="Local, reviewable scans" />
</p>

VaultDupe is a desktop storage analyzer for finding byte-identical files and reviewing files that may be similar. It scans folders locally, helps you compare matches, and leaves every cleanup decision to you.

| 🔎 Find | 🧭 Review | 🧹 Choose |
| --- | --- | --- |
| Exact copies and similarity suggestions | Compare names, paths, sizes, and previews | Move a selected file to the Recycle Bin or use an exact-only hard link |

<details>
<summary><strong>Contents</strong></summary>

- [Try the Windows app](#try-the-windows-app)
- [What it finds](#what-it-finds)
- [Review before cleanup](#review-before-cleanup)
- [Demo examples](#demo-examples)
- [Run from source](#run-from-source)
- [How a scan works](#how-a-scan-works)
- [Local data](#local-data)
- [Future enhancements](#future-enhancements)
- [Requirements and design](docs/REQUIREMENTS_AND_DESIGN.md)
- [Project structure](#project-structure)
</details>

## Try the Windows app

1. Open the [latest GitHub Release](https://github.com/anikanandish/vault-dupe/releases/latest) and download `VaultDupe-Windows.zip`.
2. Extract the whole ZIP to a folder where you have write access.
3. Double-click **Start VaultDupe.bat**.
4. Click **Scan demo** to explore the included examples, or **Choose folder** to scan one of your own folders.

The portable package includes its Java runtime and demo files; you do not need to install Java or Maven. Scans run locally on your computer. VaultDupe is a desktop app, not a website that uploads or scans your files.

Each `v*` version tag starts a GitHub Actions workflow that builds the Windows ZIP and attaches it to a GitHub Release. If a release is not listed yet, check the repository’s **Actions** tab for the build status.

## What it finds

```mermaid
flowchart LR
    A[Choose a folder] --> B[Scan locally]
    B --> C{Compare files}
    C -->|SHA-256 exact| D[Identical match]
    C -->|Image or document similarity| E[Review suggestion]
    D --> F[Choose files and action]
    E --> F
    F --> G[Recycle Bin]
    F --> H[Hard link · exact matches only]
    classDef exact fill:#123c4b,stroke:#25c6dc,color:#eaf4ff
    classDef suggestion fill:#17304a,stroke:#438dd0,color:#eaf4ff
    classDef action fill:#14243a,stroke:#39b9b5,color:#eaf4ff
    class D exact
    class E suggestion
    class G,H action
```

The groups below use different comparison methods. Similarity results are prompts for human review, not automatic cleanup instructions.

| Result | How it is compared | What the score means |
| --- | --- | --- |
| **Identical files** | SHA-256 content hashes, with a short hash used to narrow candidates first | A confirmed match means the file contents are byte-for-byte identical. |
| **Similar images** | A 64-bit perceptual difference hash and Hamming distance | The percentage is hash-bit agreement, not the probability that two pictures are duplicates. Review both previews. |
| **Similar documents** | Normalized text from DOCX, PPTX, and text-based PDF files, compared with three-word shingles | The percentage is Jaccard overlap. It does not compare formatting or prove that documents are interchangeable. |

SHA-256 is used here to compare scanned files with each other. It can also help verify that a file has not changed when its current hash is compared with a trusted hash saved earlier. VaultDupe does not currently provide that separate trusted-baseline tamper check.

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

## Future enhancements

- **Selective scan-history cleanup:** add a way to select one or more history entries and delete only those selected records, with a confirmation prompt before deletion. This would remove saved scan history only; it would not delete scanned files or empty the system Recycle Bin. This feature is planned and is not available in the current app.

## Project structure

- `core/engine` — folder walking and exact, image, and document comparison
- `core/hash` — perceptual image hash calculation
- `core/strategy` — explicit Recycle Bin and hard-link actions
- `db` — local SQLite history, cache, and audit records
- `ui` — JavaFX dashboard and storage map
