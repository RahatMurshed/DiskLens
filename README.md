# DiskLens

Desktop storage analyzer and SHA-256 duplicate file finder built in **Pure Standard Java (JDK) & Java Swing** (zero external libraries or databases).

## Features
- **Local Drive & Full PC Scan:** Auto-detects local drives with used/free space bars and scans folders or all drives in parallel using `ForkJoinPool` + `Files.walkFileTree`.
- **Interactive Visualizations (`Graphics2D`):** Switch between **Cluster Map**, **Sunburst Ring**, and **Storage Bars**, with click-to-zoom and hover tooltips.
- **File Explorer Sidebar:** Lazy-loaded `JTree` synced with the visual map, plus right-click actions (`Preview`, `Open`, `Show in Explorer`, `Copy Path`).
- **SHA-256 Duplicate Hunter:** Detects exact duplicate files concurrently using size grouping, 8 KB head/tail pre-hashing, and `MessageDigest` SHA-256 verification.
- **In-App Quick Preview & Safe Delete:** Preview images, code/text, or file metadata inside the app, delete safely with custom confirmation dialogs, and track reclaimed space with rank badges.

## Project Structure
- `src/model/` — Composite Design Pattern (`FileNode`, `FileLeaf`, `FolderComposite`)
- `src/service/` — Background `SwingWorker` + parallel scan/hash workers (`DiskScannerWorker`, `DuplicateHunterWorker`)
- `src/util/` — Dark Swing theme, formatting, drive detection, and custom dialogs (`DiskUtils`)
- `src/ui/` — Swing panels & main window (`MainFrame`, `WelcomePanel`, `ExplorerTreePanel`, `StorageVisualPanel`, `ScanLoaderPanel`, `FilePreviewDialog`)

## How to Run
Open `src/ui/MainFrame.java` in IntelliJ IDEA / VS Code and click **Run**, or run from terminal:

```bash
javac -d out src/model/*.java src/util/*.java src/service/*.java src/ui/*.java
java -cp out ui.MainFrame
```
