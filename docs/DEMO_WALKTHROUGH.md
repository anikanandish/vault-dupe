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

### 1. Explain the two storage views

On Overview, point to **Whole-drive usage**. This circle shows used and free
capacity on the disk containing the selected folder. It describes the whole
disk, not the demo folder and not duplicate space. It refreshes every two
seconds; selecting a file does not change disk capacity. The adjacent file-type
chart describes the scanned folder; its units adapt so small demo files remain
visible.

### 2. Run the scan

Click **Scan demo** and explain that discovery reads the selected files. It
does not delete or move anything. The expected summary is 12 files and 4
duplicate groups, with no skipped files.

### 3. Compare the groups

Open **Duplicate review** and select each row:

| Example | What the scanner reports | What it demonstrates |
| --- | --- | --- |
| Lecture notes PDF | Exact match | SHA-256 found identical bytes despite different names and folders. |
| Coastal sailing image | Similar image | The PNG and JPEG contain a visually similar scene despite different encodings. |
| Desert road image | Similar image | The thumbnail and full-size image are suggested as a match. |
| Garden flower image | Similar image | A small added mark leaves the overall perceptual hash close. |

For an image group, compare the previews and point out the paths and sizes. The
percentage is hash-bit agreement, not the probability that the files are the
same or safe to replace. The bundled same-size binary decoys and unrelated
text file should not appear as duplicate groups.

### 4. Explain the decision and safety boundary

VaultDupe estimates possible space by treating extra copies in each group as
potentially removable. That estimate needs human review, especially for image
suggestions. A user must explicitly choose a keeper and a target before
requesting a recovery action. The scan itself only reports findings.

## What this demo does not claim

The current scanner finds exact file copies and approximate image matches. It
does not identify similar wording in documents, decide which copy is best, or
find files that are old or unneeded. Keep the demo focused on those supported
capabilities so the results are clear and reproducible.
