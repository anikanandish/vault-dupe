OmniVault: Intelligent Storage Analyzer & Deduplication Engine
An asynchronous, desktop storage intelligence and deduplication system engineered in Java. OmniVault replaces naive sequential disk hashing with a high-throughput multi-stage filtration pipeline, fuzzy perceptual media hashing, and an interactive storage treemap.
   

📌 Table of Contents
Overview
The Engineering Problem
System Architecture & Flow
Key Features & Algorithms
1. Multi-Stage Pipeline (Exact Matching)
2. Perceptual Difference Hashing (Fuzzy Visual Matching)
3. Interactive Storage Treemap
4. Zero-Copy Hard-Link Reclaiming
Database Schema (JDBC / SQLite)
Project Directory Structure
Getting Started & Installation
Live Demonstration Guide
License

🔬 Overview
Most storage utilities and basic scripts treat file deduplication as a trivial task: recursively traverse a folder, compute a cryptographic digest (e.g., SHA-256) for every file from byte 0 to the end, and dump results into a text list. On real-world drives containing tens of gigabytes, this naive method thrashes disk I/O, hangs the UI, and fails to identify duplicate media that has been resized, re-encoded, or format-converted.
OmniVault is a modern desktop storage intelligence engine designed for performance, accuracy, and safety:
Asynchronous Architecture: Heavy disk I/O and hashing runs across worker pools (Task<Void> / ExecutorService), keeping the JavaFX UI reactive at 60 FPS.
I/O-Aware Multi-Stage Filtration: Eliminates over 90% of non-duplicate candidates via O(1) size partitioning and 4KB prefix sampling before reading full files.
Perceptual Media Vision: Implements a difference-hash (dHash) algorithm with bitwise Hamming distance computation to catch visually identical images regardless of resolution changes or compression.
Interactive Treemap Canvas: Visualizes disk space distribution via a custom-rendered recursive treemap.
Audited Persistence: Backed by an embedded SQLite database using JDBC to cache hash signatures for instantaneous incremental scans and maintain atomic deletion audit trails.

⚠️ The Engineering Problem
Why Traditional Deduplication Scripts Fail
Disk Thrashing & Bottlenecks: Calculating a full cryptographic hash on two distinct 4 GB video files requires reading 8 GB of raw data from the disk, even if the files differ in their very first kilobyte.
Format & Resolution Brittleness: Traditional hashing operates strictly on byte streams. If an image is converted from PNG to JPG or downscaled from 4K to 1080p, byte hashes differ 100%, causing identical visuals to go undetected.
Data Loss Risks: Deleting files without an indexed catalog or persistent transaction history creates significant risk of irreversible accidental data loss.

🏛 System Architecture & Flow
OmniVault adopts a decoupled 3-Tier Architecture:
+---------------------------------------------------------------------------------------+
|                               PRESENTATION TIER (JavaFX)                              |
|  [ Dashboard View ]   -->   [ Live Scanning HUD ]   -->   [ Inspection Workspace ]    |
|  - Storage Health Ring      - Worker Task Progress        - Collapsible Dupe Clusters |
|  - Drag-and-Drop Dropzone   - Throughput Metrics (MB/s)   - Side-by-Side Image Diff   |
|  - Treemap Canvas (Dynamic proportional disk weight heatmap)                          |
+---------------------------------------------------------------------------------------+
                                           |
                                           v
+---------------------------------------------------------------------------------------+
|                             CORE ENGINE TIER (Java NIO)                               |
|                                                                                       |
|   +------------------------------------+   +--------------------------------------+   |
|   |       ExactMatchEngine             |   |       PerceptualMatchEngine          |   |
|   | Stage 1: File Size Hash Bucket     |   | Step 1: Downsample to 8x8 Grayscale  |   |
|   | Stage 2: 4KB Prefix Header Hash    |   | Step 2: 64-bit Gradient Hash (dHash) |   |
|   | Stage 3: Full Cryptographic SHA-256|   | Step 3: Bitwise Hamming Distance     |   |
|   +------------------------------------+   +--------------------------------------+   |
|                                                                                       |
|  - Concurrency: Background worker thread pool + Platform.runLater UI dispatching      |
|  - Error Subsystem: Custom checked exceptions (InaccessibleDirectoryException, etc.)  |
+---------------------------------------------------------------------------------------+
                                           |
                                           v
+---------------------------------------------------------------------------------------+
|                           PERSISTENCE TIER (JDBC + SQLite)                            |
|  - Connection Pool: Thread-safe SQLite singleton connection manager                   |
|  - scan_sessions: Metadata, directories scanned, elapsed time, freed capacity         |
|  - hash_cache: Incremental scan speedups (indexed on path + last_modified + size)     |
|  - audit_log: Atomic transaction log of every deletion, trash, or hard-link operation |
+---------------------------------------------------------------------------------------+

⚡ Key Features & Algorithms
1. Multi-Stage Pipeline (Exact Matching)
To maximize throughput and prevent disk thrashing, files flow through a three-stage filtration funnel:
$$\text{All Scanned Files} \xrightarrow[\text{Group by exact byte length}]{\text{Stage 1: Size Match}} \text{Candidates} \xrightarrow[\text{Read first 4096 bytes}]{\text{Stage 2: 4KB Prefix}} \text{Likely Matches} \xrightarrow[\text{Full cryptographic read}]{\text{Stage 3: SHA-256}} \text{Exact Duplicates}$$
Stage 1 (Size Partitioning): Traverses the filesystem using Java NIO Files.walk(). Files are bucketed into a Map<Long, List<FileRecord>>. Any file with a unique size across the entire target folder is discarded immediately (O(1) overhead, zero bytes read).
Stage 2 (Prefix Sampling): For size-matched candidates, only the first 4,096 bytes are read via FileChannel into a direct ByteBuffer. If the headers differ, the pair is immediately pruned.
Stage 3 (Full Digest): Only candidates matching in both Size and Prefix Hash are read in their entirety to generate a full SHA-256 digest.
2. Perceptual Difference Hashing (Fuzzy Visual Matching)
To detect identical photos saved in different formats (PNG vs. JPG), compressed, or resized:
Downsample & Grayscale: Images are scaled down to a standardized 98 grayscale matrix.
Gradient Computation: Adjacent pixels horizontally across each row are compared: $$\text{bit}(x, y) = \begin{cases} 1 & \text{if } \text{pixel}(x, y) > \text{pixel}(x+1, y) \\ 0 & \text{otherwise} \end{cases}$$ This produces an exact 64-bit integer fingerprint (long).
Hamming Distance Check: Two image fingerprints are compared using bitwise XOR:
long xorResult = hashA ^ hashB;
int hammingDistance = Long.bitCount(xorResult);
If $\text{Hamming Distance} \le 5$, the images are flagged as duplicates with an associated visual similarity percentage badge.
3. Interactive Storage Treemap
A custom JavaFX Canvas component that calculates recursive directory weights and partitions the viewport into nested, color-coded bounding boxes:
Block dimensions correspond directly to file size on disk.
Red-highlighted clusters flag high-density duplicate groups.
Clicking any block triggers zoom-in navigation and reveals internal directory structure.
4. Zero-Copy Hard-Link Reclaiming
In addition to traditional deletion or moving files to the system Recycle Bin:
Hard-Link Strategy: Replaces the duplicate file with an OS-level NTFS / POSIX hard-link (java.nio.file.Files.createLink()) pointing to the original inode/file cluster.
Benefit: Frees physical disk clusters while keeping all directory paths and filenames intact, preventing broken paths in external projects.

🗄 Database Schema (JDBC / SQLite)
The embedded SQLite relational database ensures fast subsequent scans and full audit protection:
-- Tracks every scan execution
CREATE TABLE IF NOT EXISTS scan_sessions (
    session_id INTEGER PRIMARY KEY AUTOINCREMENT,
    root_path TEXT NOT NULL,
    total_files_scanned INTEGER NOT NULL,
    total_duplicates_found INTEGER NOT NULL,
    total_bytes_wasted INTEGER NOT NULL,
    scan_timestamp DATETIME DEFAULT CURRENT_TIMESTAMP
);

-- Fast lookup cache to prevent redundant re-hashing of unchanged files
CREATE TABLE IF NOT EXISTS hash_cache (
    file_path TEXT PRIMARY KEY,
    file_size INTEGER NOT NULL,
    last_modified INTEGER NOT NULL,
    partial_hash TEXT,
    full_sha256 TEXT,
    perceptual_hash INTEGER
);

-- Deletion and link audit history
CREATE TABLE IF NOT EXISTS cleanup_audit_log (
    audit_id INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id INTEGER,
    original_path TEXT NOT NULL,
    action_type TEXT NOT NULL, -- 'TRASH', 'DELETE', 'HARDLINK'
    reclaimed_bytes INTEGER NOT NULL,
    execution_timestamp DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY(session_id) REFERENCES scan_sessions(session_id)
);

📂 Project Directory Structure
omnivault/
├── src/
│   └── main/
│       ├── java/
│       │   └── com/
│       │       └── omnivault/
│       │           ├── MainApp.java
│       │           ├── core/
│       │           │   ├── engine/
│       │           │   │   ├── ScanEngine.java               # Abstract base scan pipeline
│       │           │   │   ├── ExactMatchEngine.java         # 3-stage size/prefix/SHA256
│       │           │   │   └── PerceptualMatchEngine.java    # dHash + Hamming distance
│       │           │   ├── model/
│       │           │   │   ├── FileRecord.java
│       │           │   │   ├── DuplicateCluster.java
│       │           │   │   └── Enums.java                    # ScanState, FileCategory
│       │           │   ├── strategy/
│       │           │   │   ├── ReclaimStrategy.java          # Strategy interface
│       │           │   │   ├── TrashBinStrategy.java
│       │           │   │   └── HardLinkStrategy.java
│       │           │   └── exception/
│       │           │       ├── StorageLockedException.java
│       │           │       └── InaccessibleDirectoryException.java
│       │           ├── db/
│       │           │   ├── DatabaseManager.java              # Thread-safe SQLite singleton
│       │           │   ├── HashCacheDAO.java
│       │           │   └── AuditLogDAO.java
│       │           └── ui/
│       │               ├── controller/
│       │               │   ├── DashboardController.java
│       │               │   ├── ScanProgressController.java
│       │               │   └── ResultsWorkspaceController.java
│       │               └── view/
│       │                   └── TreemapCanvas.java            # Custom JavaFX canvas renderer
│       └── resources/
│           ├── fxml/
│           │   ├── dashboard.fxml
│           │   ├── scan_progress.fxml
│           │   └── results_workspace.fxml
│           ├── styles/
│           │   └── dark_theme.css
│           └── schema/
│               └── migrations.sql
├── pom.xml
└── README.md

🚀 Getting Started & Installation
Prerequisites
Java Development Kit (JDK): Version 17 or higher
JavaFX SDK: Version 17+ (or configured via Maven plugins)
Build Tool: Maven 3.8+
SQLite JDBC Driver: Included as dependency (org.xerial:sqlite-jdbc)
Build & Run via Maven
# Clone the repository
git clone https://github.com/your-username/omnivault.git
cd omnivault

# Compile and package
mvn clean package

# Run the JavaFX Application
mvn javafx:run

🖥 Live Demonstration Guide
To showcase the system's capabilities effectively during a presentation or review:
The Modern Dashboard: Launch OmniVault to show the storage health gauge and drag-and-drop ingestion zone.
Execute an Incremental Scan: Select a directory with large files and photo bursts. Point out the live progress meter running on a background worker thread (Task<Void>), maintaining a fluid 60 FPS interface.
Showcase Multi-Stage Optimization: Explain the size-filter and 4KB header sampling stages to highlight how the engine avoids reading gigabytes of unique files.
Demonstrate Perceptual Matching: Highlight duplicate image pairs detected via dHash despite differences in file extension, resolution, or compression.
Inspect & Reclaim Space: Use the interactive Treemap canvas to pinpoint disk bottlenecks, review side-by-side previews, and execute a safe hard-link or trash operation, verifying the recorded transaction in the SQLite audit log.

📄 License
This project is licensed under the MIT License.
