# VaultDupe demo folder

This folder contains small, safe-to-scan examples. A scan only reads files; do not click recovery actions unless you intentionally want to move a demo duplicate to the Recycle Bin.

Examples (each numbered folder is its own scenario):
- 01_exact_byte_copy: sample-notes.txt and sample-notes-copy.txt have exactly the same bytes. Expected: one Exact match group.
- 02_same_picture_reencoded: mountain-scene.png and mountain-scene-reencoded.jpg show the same scene at the same dimensions but use different image encodings. Expected: one Visual match group.
- 03_resized_picture: lake-view-original-v2.png and lake-view-resized-v2.png show the same scene at different dimensions. Expected: one Visual match group.
- 04_small_visual_edit: garden-scene.png and garden-scene-tiny-edit.png differ by a tiny red flower in the lower-left corner. Expected: one Visual match group.
- 05_unrelated: desert-sunset.png and unique-note.txt are unrelated examples and should not be duplicates.

Run the desktop app from the repository root with `mvn javafx:run`. The demo folder is selected automatically; click **Scan demo**. You can also select any other folder with **Choose folder**. For CLI scanning, run `mvn exec:java "-Dexec.args=C:\Users\your-name\path\to\vault-dupe\demo-files"` and replace the example path.


