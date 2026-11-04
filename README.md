# Vault Dupe 🔐
### Intelligent Storage Analyzer & Deduplication Engine

Vault Dupe is a Java-based desktop storage intelligence and deduplication system that identifies redundant files, detects visually similar images, and helps reclaim wasted disk space.

It combines multi-stage file filtration, perceptual image hashing, and interactive storage visualization for efficient and safer storage management.

## ✨ Features

- **Multi-Stage Deduplication:** Size grouping, 4 KB prefix sampling, and SHA-256 verification.
- **Perceptual Image Matching:** dHash and Hamming Distance to identify visually similar images.
- **Interactive Storage Treemap:** Dynamic visualization of disk space distribution.
- **Asynchronous Scanning:** Background processing keeps the JavaFX interface responsive.
- **Incremental Scanning:** SQLite-based hash caching avoids redundant processing.
- **Storage Reclamation:** Trash, deletion, and hard-link strategies with an audit trail.

## 🏛 System Architecture

Vault Dupe follows a decoupled three-tier architecture:

```text
+--------------------------------------------------------------------------+
|                       PRESENTATION TIER (JavaFX)                         |
|                                                                          |
|   Dashboard View     Live Scanning HUD       Inspection Workspace       |
|   - Storage Health   - Worker Progress       - Duplicate Clusters      |
|   - File Selection   - Throughput Metrics    - Image Comparison        |
|   - Storage Treemap  - Scan Status           - Cleanup Controls        |
|                                                                          |
+--------------------------------------------------------------------------+
                                  |
                                  v
+--------------------------------------------------------------------------+
|                        CORE ENGINE TIER (Java NIO)                       |
|                                                                          |
|   +-------------------------------+  +--------------------------------+ |
|   |       ExactMatchEngine        |  |     PerceptualMatchEngine      | |
|   |                               |  |                                | |
|   |   1. Size-Based Grouping      |  |   1. Image Downsampling        | |
|   |   2. 4 KB Prefix Sampling     |  |   2. Grayscale Conversion      | |
|   |   3. SHA-256 Verification     |  |   3. dHash Generation          | |
|   |                               |  |   4. Hamming Distance          | |
|   +-------------------------------+  +--------------------------------+ |
|                                                                          |
|   Concurrency: ExecutorService + JavaFX Platform.runLater()              |
|                                                                          |
+--------------------------------------------------------------------------+
                                  |
                                  v
+--------------------------------------------------------------------------+
|                      PERSISTENCE TIER (JDBC + SQLite)                    |
|                                                                          |
|       +----------------+  +----------------+  +----------------+        |
|       |  Scan Sessions |  |   Hash Cache   |  |   Audit Log    |        |
|       |                |  |                |  |                |        |
|       | Scan Metadata  |  | File Signatures|  | Cleanup History|        |
|       | Scan Statistics|  | Incremental    |  | Reclaim Records|        |
|       |                |  | Scan Support   |  |                |        |
|       +----------------+  +----------------+  +----------------+        |
|                                                                          |
+--------------------------------------------------------------------------+
```

## 🛠 Tech Stack

| Component | Technology |
|---|---|
| Language | Java 17+ |
| UI | JavaFX |
| File Operations | Java NIO |
| Concurrency | ExecutorService |
| Database | SQLite |
| Connectivity | JDBC |
| Build Tool | Maven |

## ⚙️ How It Works

**Exact Duplicate Detection**

```text
File Scanning → Size Grouping → 4 KB Prefix
              → SHA-256 Verification → Duplicates
```

**Perceptual Image Detection**

```text
Image Input → Grayscale → 9 × 8 Downsampling
            → 64-bit dHash → Hamming Distance
            → Visual Similarity Detection
```

## 🚀 Getting Started

**Prerequisites:** JDK 17+, Maven 3.8+, JavaFX 17+.

```bash
git clone https://github.com/your-username/vault-dupe.git
cd vault-dupe
mvn clean package
mvn javafx:run
```

## 📁 Project Structure

```text
vault-dupe/
├── src/main/java/com/vaultdupe/
│   ├── core/
│   │   ├── engine/
│   │   ├── model/
│   │   ├── strategy/
│   │   └── exception/
│   ├── db/
│   ├── ui/
│   └── MainApp.java
├── src/main/resources/
│   ├── fxml/
│   ├── styles/
│   └── schema/
├── pom.xml
└── README.md
```

## 📸 Demo

*Screenshots and application demonstrations coming soon.*

## 📄 License

MIT License

---

**Vault Dupe — Smarter Storage. Faster Scanning. Safer Cleanup.**
