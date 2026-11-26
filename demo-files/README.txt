VAULTDUPE DEMO — A REALISTIC SAFE SCAN

This small, nested sample folder contains 12 files. It is designed to show what
VaultDupe can and cannot identify with its current scanner. A scan only reads
and reports files; nothing is deleted or moved unless you separately choose a
recovery action in the review screen.

EXPECTED RESULTS AFTER “Scan demo”

4 duplicate groups:

1. Exact copy — two copies of the same lecture-notes PDF, stored in different
   folders and with different names. SHA-256 confirms their bytes are identical.
2. Re-encoded image — the same coastal sailing illustration saved as PNG and
   JPEG. The files differ, but the image matcher should suggest a visual match.
3. Resized image — the same desert-road illustration at full and thumbnail
   sizes. It should appear as a visual suggestion.
4. Small image edit — the same garden-flower illustration with a small red
   mark added in one copy. It should appear as a visual suggestion.

There is also a deliberate false-positive check: two same-size binary files
with different contents. They must not be reported as exact duplicates. The
unrelated text file should remain unique.

HOW TO SHOW IT

1. Start VaultDupe from the repository root with `mvn javafx:run`.
2. Click “Scan demo” and wait for the scan to finish.
3. Open Duplicate review and select each group. The file paths and sizes show
   why the copies may have landed in different places; the preview lets you
   compare the image suggestions before taking any action.
4. Leave the files in place for the demo. If trying a recovery action, use a
   disposable copy of this folder first.

The circle on Overview reports used and free space on the entire drive that
contains the selected folder. It is not the demo folder size and is not space
recoverable from duplicate files. “Possible space” is an estimate for the
extra copies in detected groups; visual image matches need human review.

CURRENT LIMITS

The engine detects byte-identical files and approximate image matches. It does
not identify similar text or PDFs, old or unused files, or general storage
clutter. Visual percentages describe perceptual-hash agreement, not a promise
that two images are interchangeable. Always inspect the paths and previews
before choosing a file to act on.
