# VaultDupe requirements and design

## Project problem

Files accumulate in user-selected folders, and names or sizes alone cannot establish whether two files contain the same content. Removing the wrong copy can lose important work. VaultDupe scans a chosen folder, explains the evidence behind possible matches, and leaves the cleanup decision to the user.

## Objectives

1. Find byte-identical files in a selected folder and its subfolders.
2. Offer clearly labeled image and document similarity suggestions without presenting them as proof.
3. Show file paths, sizes, previews, scan progress, warnings, and estimated duplicate bytes before an action.
4. Keep scans read-only; require a user-selected keeper and target for cleanup.
5. Keep scan history, caches, and recovery-action outcomes in a local SQLite database.

## Scope and boundaries

The application is a local Java desktop tool. It does not scan the whole drive unless the user explicitly selects that drive as the root. Exact matching uses SHA-256. Image matching uses a sampled difference hash; document matching uses extracted text. Similarity results need human review. The app does not automatically delete files. Moving a target to the operating-system Recycle Bin is reversible; that file continues to occupy drive capacity until the bin is emptied. The project does not claim cloud synchronization, server-side processing, automatic permanent deletion, or guaranteed similarity accuracy.

## Functional requirements

| ID | Requirement | Current implementation evidence |
|---|---|---|
| FR-01 | Select a folder or use the bundled demonstration folder. | JavaFX folder chooser and demo action in `VaultDupeFxApplication`. |
| FR-02 | Recursively discover regular files, avoid following symbolic links, and report inaccessible entries. | `FileWalker` and `ScanSnapshot`. |
| FR-03 | Identify byte-identical files using a full SHA-256 digest after candidate reduction. | `ExactDuplicateScanner`. |
| FR-04 | Reuse hash work only when cached path, size, and modification time still match. | `HashCacheDao` and `ImageHashCacheDao`. |
| FR-05 | Suggest visually similar supported images and document text. | `PerceptualDuplicateScanner`, `DifferenceHashCalculator`, `SimilarDocumentScanner`. |
| FR-06 | Label exact matches separately from approximate suggestions and show paths, sizes, previews, and match evidence. | Duplicate review UI and match models. |
| FR-07 | Report scan progress, support cancellation, and persist scan sessions and results. | `StorageEngineService`, JavaFX task/progress bindings, SQLite DAOs. |
| FR-08 | Require explicit keeper/target choice and confirmation before a recovery action. | Duplicate review controls and `ReclaimService`. |
| FR-09 | Move a chosen target to the system Recycle Bin or replace an exact duplicate with a verified hard link where supported. | `TrashBinStrategy`, `HardLinkStrategy`, `ReclaimService`. |
| FR-10 | Record attempted recovery actions and outcomes. | `AuditLogDao` and `deletion_audit_log`. |
| FR-11 | Show folder storage summaries, file-type breakdown, and scan history. | JavaFX storage views, `ScanSessionDao`, SQLite scan records. |

## Non-functional requirements and constraints

- **Safety:** scanning is read-only; approximate matches cannot be treated as proof; no fallback to permanent deletion if the system trash operation fails.
- **Privacy:** file names, content, hashes, and history stay local in the app's selected folders and local SQLite database; no remote service is required.
- **Responsiveness:** long traversal and comparison work runs away from the JavaFX application thread and can report progress or cancellation.
- **Integrity:** hashes are computed from streams; the scanner checks file metadata to detect changes during processing.
- **Compatibility:** Java 17, JavaFX, SQLite/JDBC. Filesystem trash and hard links depend on operating-system/filesystem support.
- **Similarity limits:** dHash is a visual similarity heuristic, not a probability. Document similarity is based on extracted text and cannot compare visual layout or image-only documents.

## Use cases

```mermaid
flowchart LR
  U[User]
  UC1([Choose folder])
  UC2([Scan files])
  UC3([Review exact and similar matches])
  UC4([Select keeper and target])
  UC5([Move target to Recycle Bin])
  UC6([Replace exact duplicate with hard link])
  UC7([Review history and storage summary])
  U --> UC1 --> UC2 --> UC3 --> UC4
  UC4 --> UC5
  UC4 --> UC6
  U --> UC7
```

## Scan activity

```mermaid
flowchart TD
  A[Choose scan root] --> B{Valid directory?}
  B -- No --> C[Return specific error and record failed scan]
  B -- Yes --> D[Walk regular files without following links]
  D --> E[Group candidate files by size]
  E --> F[Compare prefix digests]
  F --> G[Compute or reuse full SHA-256]
  G --> H[Group byte-identical files]
  H --> I[Run image and document similarity passes]
  I --> J[Persist results and history]
  J --> K[Show results for human review]
  K --> L{User chooses action?}
  L -- No --> M[Finish without changing files]
  L -- Yes --> N[Validate keeper and target]
  N --> O[Confirm and execute selected recovery strategy]
  O --> P[Record outcome in audit log]
```

## Architecture

```mermaid
flowchart LR
  FX[JavaFX views and controllers] --> S[StorageEngineService]
  S --> W[FileWalker]
  S --> X[ExactDuplicateScanner<br/>SHA-256]
  S --> I[PerceptualDuplicateScanner<br/>dHash]
  S --> T[SimilarDocumentScanner<br/>text shingles]
  S --> DAO[SQLite DAOs]
  DAO --> DB[(Local SQLite database)]
  FX --> R[ReclaimService]
  R --> ST[TrashBinStrategy]
  R --> HL[HardLinkStrategy]
  ST --> OS[Operating-system Recycle Bin]
  HL --> FS[Local filesystem]
  R --> DAO
```

## Matching methods

### Exact binary duplicates

The scanner first considers files of matching size, then uses a 4 KiB prefix digest to reduce expensive full comparisons. Full SHA-256 is computed in chunks or reused from cache when the cached path, size, and modification time remain valid. Matching SHA-256 values establish byte-identical file contents. File names and paths may differ. SHA-256 can also detect a change when a current digest is compared with a trusted digest recorded earlier; VaultDupe currently uses it for duplicate comparison and does not provide a separate trusted-baseline tamper-check feature.

### Similar images

Supported images are sampled into a 64-bit difference hash. The scanner compares hashes using Hamming distance; the configured threshold is five differing bits. This is a candidate suggestion. Different images can have similar hashes, so the interface must keep previews and user review prominent.

### Similar documents

For supported DOCX, PPTX, and text-based PDF files, extracted text is normalized and split into three-word shingles. Jaccard overlap at the configured threshold (76%) creates a suggestion. This does not compare slide/page layout, embedded images, charts, animation, notes, or scanned PDF text.

## Database model

```mermaid
erDiagram
  SCAN_SESSIONS ||--o{ DUPLICATE_GROUPS : contains
  DUPLICATE_GROUPS ||--|{ DUPLICATE_ITEMS : contains
  SCAN_SESSIONS ||--o{ DELETION_AUDIT_LOG : records
  SCAN_SESSIONS {
    integer session_id PK
    text root_path
    text state
    text started_at
    text finished_at
    integer files_scanned
    integer duplicate_groups
    integer estimated_wasted_bytes
    text failure_message
  }
  DUPLICATE_GROUPS {
    text group_id PK
    integer session_id FK
    text match_type
    real similarity_score
    integer wasted_bytes
  }
  DUPLICATE_ITEMS {
    text group_id PK, FK
    text file_path PK
    integer file_size
    integer last_modified
    text file_category
  }
  DELETION_AUDIT_LOG {
    integer log_id PK
    integer session_id FK
    text file_path
    text keeper_path
    text action_type
    integer reclaimed_bytes
    text status
  }
  HASH_CACHE {
    text file_path PK
    integer file_size
    integer last_modified
    text sha256
  }
  IMAGE_HASH_CACHE {
    text file_path PK
    integer file_size
    integer last_modified
    integer dhash
  }
```

## Java concepts demonstrated

- Encapsulation and separation of responsibilities across UI, engine, matching, persistence, and recovery components.
- Interfaces and polymorphism through `ReclaimStrategy` implementations.
- Records, enums, immutable collections, generics, and Java collections.
- Checked and custom exceptions for file-system and scan-root failures.
- NIO file traversal, stream-based hashing, ZIP/XML extraction, and database resource handling.
- Background executor tasks, progress callbacks, cancellation, and JavaFX event handling.
- JDBC prepared statements, SQLite schema creation, foreign keys, indexes, and DAO classes.

## Verification evidence

Automated test results are produced by `mvn test` and Surefire reports under `target/surefire-reports`. The suite covers model invariants and space estimates, scan option invariants, exact duplicate detection and cache reuse, scan history persistence, invalid-root failures, image similarity, and text-document similarity. Report only the test count and outcome from the latest actual run; unit and integration tests do not replace a full manual GUI demonstration on the target computer.

## Known boundaries

The tool currently has no video/audio fingerprint matching, archive-content scan, fuzzy filename mode, or automatic cleanup policy. Similarity algorithms are intentionally heuristic and need user review. A Recycle Bin move does not free drive capacity until the user empties the bin. Results and estimates apply to the selected root and the files successfully read during that scan.
