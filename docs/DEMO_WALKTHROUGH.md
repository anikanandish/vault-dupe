# VaultDupe demo walkthrough

This walkthrough is designed for a short classroom demonstration. It uses only
the bundled `demo-files` folder and does not require scanning personal files.

## Before the presentation

From the repository root, launch the desktop app:

```powershell
mvn javafx:run
```

The demo folder should already be selected. If you prefer a terminal result,
run:

```powershell
mvn exec:java "-Dexec.args=demo-files"
```

## Three-minute walkthrough

### 1. Explain the two folder-storage views

On Overview, the **Selected-folder cleanup** circle compares the estimated
duplicate bytes with all other bytes from the latest scan. The center percent
is the estimated duplicate share of that scan, not the share of the whole
drive. The amount below it shows both the estimate and scanned total. The
adjacent file-type chart describes the same scan; its units adapt so small demo
files remain visible.

### 2. Run the scan

Click **Scan demo** and explain that discovery reads the selected files. It
does not delete or move anything. The group count depends on the current demo
files and should include exact-copy, similar-image, and similar-document
examples.

### 3. Compare the groups

Open **Duplicate review** and select each row:

| Example | What the scanner reports | What it demonstrates |
| --- | --- | --- |
| Lecture notes PDF | Exact match | SHA-256 found identical bytes despite different names and folders. |
| Coastal sailing image | Similar image | The PNG and JPEG contain a visually similar scene despite different encodings. |
| Desert road image | Similar image | The thumbnail and full-size image are suggested as a match. |
| Garden flower image | Similar image | A small added mark leaves the overall perceptual hash close. |
| VaultDupe storage review DOCX pair | Similar document | The revised document changes wording and file bytes while retaining most three-word text phrases. |

For an image group, compare the previews and point out the paths and sizes. The
percentage is hash-bit agreement, not the probability that the files are the
same or safe to replace. The bundled same-size binary decoys and unrelated
text file should not appear as duplicate groups. The similar-document example
uses extracted DOCX text and its Jaccard phrase overlap; it is not a layout or
meaning comparison. The scanner also supports text extraction from PPTX and
PDF, including cross-format pairs.

### 4. Explain the decision and safety boundary

VaultDupe estimates possible space by treating extra copies in each group as
potentially removable. That estimate needs human review, especially for image
suggestions. After a file is moved to the Recycle Bin, the circle reports the
remaining possible duplicates and the amount moved out of the selected folder
this session. Recycle Bin contents still occupy disk capacity until emptied.
A user must explicitly choose a keeper and a target before requesting a
recovery action. The scan itself only reports findings.

## What this demo does not claim

VaultDupe suggests exact copies, visually similar images, and text-similar
DOCX/PPTX/PDF files. It does not decide which copy is best or determine whether
a document is obsolete. All approximate groups require human review.
