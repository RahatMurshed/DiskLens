package ui;

import model.FileLeaf;
import model.FileNode;
import model.FileNode.FileCategory;
import model.FolderComposite;
import service.DiskScannerWorker;
import service.DuplicateHunterWorker;
import service.DuplicateHunterWorker.DuplicateEntry;
import ui.StorageVisualPanel.ViewMode;
import util.DiskUtils;
import util.DiskUtils.DriveInfo;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

public class MainFrame extends JFrame {

    private static final String VIEW_HOME = "HOME";
    private static final String VIEW_LOADING = "LOADING";
    private static final String VIEW_ANALYZER = "ANALYZER";
    private static final String TAB_DUPES = "DUPES";
    private static final String TAB_LARGEST = "LARGEST";

    private FolderComposite rootFolder;
    private DiskScannerWorker activeScanner;
    private long reclaimedBytes = 0;
    private FileLeaf selectedFile;
    private final List<DuplicateEntry> duplicateEntries = new ArrayList<>();
    private final List<FileLeaf> largestFiles = new ArrayList<>();

    private final CardLayout rootCards = new CardLayout();
    private final JPanel mainContent = new JPanel(rootCards);
    private final WelcomePanel welcomePanel;
    private final ScanLoaderPanel fullScanLoader = new ScanLoaderPanel(false);

    private final JButton homeBtn;
    private final JButton browseBtn;
    private final JButton backBtn;
    private final JButton stopBtn;
    private final JLabel rankBadge;
    private final JLabel statusLabel;

    private final JLabel kpiSizeVal = createKpiValueLabel("0 B");
    private final JLabel kpiFilesVal = createKpiValueLabel("0");
    private final JLabel kpiWasteVal = createKpiValueLabel("0 B");
    private CategoryBarPanel categoryBarPanel;

    private final ExplorerTreePanel explorerPanel = new ExplorerTreePanel();
    private final StorageVisualPanel visualPanel = new StorageVisualPanel();
    private final JPanel breadcrumbPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private JButton clusterModeBtn;
    private JButton sunburstModeBtn;
    private JButton barsModeBtn;

    // Quick Selected File Action Bar
    private JPanel quickActionBar;
    private JLabel quickFileNameLbl;
    private JLabel quickFilePathLbl;
    private JButton quickCopyBtn;

    private final CardLayout inspectorCards = new CardLayout();
    private final JPanel inspectorBody = new JPanel(inspectorCards);
    private JButton dupesTabBtn;
    private JButton largestTabBtn;

    private final DefaultTableModel dupeTableModel;
    private final JTable dupeTable;
    private final JLabel dupeSummaryLabel = new JLabel("No duplicates found");
    private final JButton autoSelectBtn;
    private final JButton deleteDupeBtn;

    private final DefaultTableModel largestTableModel;
    private final JTable largestTable;
    private final JButton openLargestBtn;
    private final JButton deleteLargestBtn;

    public MainFrame() {
        super("DiskLens — Storage Analyzer & Duplicate Hunter");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1340, 820);
        setMinimumSize(new Dimension(1024, 650));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        getContentPane().setBackground(DiskUtils.BG_BASE);

        // Clean Top Navigation Bar (no generic progress bar or duplicate trigger)
        JPanel topBar = new JPanel(new BorderLayout(12, 0));
        topBar.setBackground(DiskUtils.BG_SURFACE);
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DiskUtils.BORDER),
                new EmptyBorder(10, 16, 10, 16)
        ));

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);
        leftActions.add(createBrandLogo());
        leftActions.add(Box.createHorizontalStrut(8));

        homeBtn = DiskUtils.createButton("Drives", DiskUtils.BG_ELEVATED, true);
        browseBtn = DiskUtils.createButton("Browse Folder", DiskUtils.ACCENT_BLUE, false);
        backBtn = DiskUtils.createButton("Back", DiskUtils.BG_ELEVATED, true);
        backBtn.setEnabled(false);
        stopBtn = DiskUtils.createDangerButton("Stop Scan");
        stopBtn.setVisible(false);

        leftActions.add(homeBtn);
        leftActions.add(browseBtn);
        leftActions.add(backBtn);
        leftActions.add(stopBtn);

        rankBadge = new JLabel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DiskUtils.BG_ELEVATED);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.setColor(DiskUtils.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.setColor(DiskUtils.getRankColor(reclaimedBytes));
                g2.fillOval(11, (getHeight() - 8) / 2, 8, 8);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        rankBadge.setFont(new Font("Segoe UI", Font.BOLD, 12));
        rankBadge.setForeground(DiskUtils.TEXT_PRIMARY);
        rankBadge.setBorder(new EmptyBorder(6, 25, 6, 14));
        updateRankBadge();

        topBar.add(leftActions, BorderLayout.CENTER);
        topBar.add(rankBadge, BorderLayout.EAST);
        add(topBar, BorderLayout.NORTH);

        // Welcome Screen + Unified Animated Loader + Analyzer Workspace
        welcomePanel = new WelcomePanel(
                this::startFolderScan,
                this::startFullPcScan,
                this::chooseAndScanFolder
        );
        mainContent.add(welcomePanel, VIEW_HOME);
        mainContent.add(fullScanLoader, VIEW_LOADING);

        // Inspector tables
        dupeTableModel = new DefaultTableModel(new String[]{"Group", "File Name", "Size", "Path"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        dupeTable = new JTable(dupeTableModel);
        DiskUtils.styleTable(dupeTable);
        dupeTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        dupeTable.getColumnModel().getColumn(0).setMaxWidth(56);
        dupeTable.getColumnModel().getColumn(1).setPreferredWidth(135);
        dupeTable.getColumnModel().getColumn(2).setPreferredWidth(78);
        dupeTable.getColumnModel().getColumn(2).setMaxWidth(95);

        autoSelectBtn = DiskUtils.createButton("Auto-Select Extras", DiskUtils.BG_ELEVATED, true);
        autoSelectBtn.setEnabled(false);
        deleteDupeBtn = DiskUtils.createDangerButton("Delete Selected");
        deleteDupeBtn.setEnabled(false);

        largestTableModel = new DefaultTableModel(new String[]{"File Name", "Type", "Size", "Path"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        largestTable = new JTable(largestTableModel);
        DiskUtils.styleTable(largestTable);
        largestTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        largestTable.getColumnModel().getColumn(0).setPreferredWidth(140);
        largestTable.getColumnModel().getColumn(1).setMaxWidth(80);
        largestTable.getColumnModel().getColumn(2).setPreferredWidth(80);
        largestTable.getColumnModel().getColumn(2).setMaxWidth(95);

        openLargestBtn = DiskUtils.createButton("Show in Explorer", DiskUtils.BG_ELEVATED, true);
        openLargestBtn.setEnabled(false);
        deleteLargestBtn = DiskUtils.createDangerButton("Delete File");
        deleteLargestBtn.setEnabled(false);

        mainContent.add(buildAnalyzerWorkspace(), VIEW_ANALYZER);
        add(mainContent, BorderLayout.CENTER);

        // Bottom Status Bar
        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(DiskUtils.BG_SURFACE);
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DiskUtils.BORDER),
                new EmptyBorder(6, 16, 6, 16)
        ));
        statusLabel = new JLabel("Select a drive or folder to analyze storage and find duplicates.");
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(DiskUtils.TEXT_SECONDARY);
        statusBar.add(statusLabel, BorderLayout.WEST);
        add(statusBar, BorderLayout.SOUTH);

        wireEvents();
    }

    private JPanel createBrandLogo() {
        JPanel logo = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        logo.setOpaque(false);

        JComponent icon = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DiskUtils.ACCENT_BLUE);
                g2.fillOval(2, 2, 20, 20);
                g2.setColor(DiskUtils.BG_SURFACE);
                g2.fillOval(7, 7, 10, 10);
                g2.setColor(DiskUtils.ACCENT_EMERALD);
                g2.fillOval(10, 10, 4, 4);
                g2.dispose();
            }
        };
        icon.setPreferredSize(new Dimension(24, 24));

        JLabel title = new JLabel("DiskLens");
        title.setFont(new Font("Segoe UI", Font.BOLD, 16));
        title.setForeground(DiskUtils.TEXT_PRIMARY);
        logo.add(icon);
        logo.add(title);
        return logo;
    }

    private JPanel buildAnalyzerWorkspace() {
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(DiskUtils.BG_BASE);

        // Top KPI Summary Strip
        JPanel kpiStrip = new JPanel(new GridLayout(1, 4, 12, 0));
        kpiStrip.setBackground(DiskUtils.BG_BASE);
        kpiStrip.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DiskUtils.BORDER),
                new EmptyBorder(10, 14, 10, 14)
        ));

        kpiStrip.add(wrapKpiCard("SCANNED SIZE", kpiSizeVal));
        kpiStrip.add(wrapKpiCard("TOTAL FILES", kpiFilesVal));
        categoryBarPanel = new CategoryBarPanel();
        kpiStrip.add(wrapKpiCard("STORAGE MIX (BY TYPE)", categoryBarPanel));
        kpiStrip.add(wrapKpiCard("DUPLICATE WASTE", kpiWasteVal));
        workspace.add(kpiStrip, BorderLayout.NORTH);

        // Center Stage (Breadcrumbs + 3-Mode Toggle + Visual Canvas + Selected File Action Dock)
        JPanel centerStage = new JPanel(new BorderLayout());
        centerStage.setBackground(DiskUtils.BG_BASE);

        JPanel stageHeader = new JPanel(new BorderLayout(10, 0));
        stageHeader.setBackground(DiskUtils.BG_SURFACE);
        stageHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DiskUtils.BORDER),
                new EmptyBorder(7, 12, 7, 12)
        ));

        breadcrumbPanel.setOpaque(false);
        JScrollPane crumbScroll = new JScrollPane(breadcrumbPanel,
                JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        crumbScroll.setBorder(BorderFactory.createEmptyBorder());
        crumbScroll.setOpaque(false);
        crumbScroll.getViewport().setOpaque(false);

        clusterModeBtn = DiskUtils.createButton("Cluster Map", DiskUtils.ACCENT_BLUE, false);
        sunburstModeBtn = DiskUtils.createButton("Sunburst", DiskUtils.BG_BASE, false);
        barsModeBtn = DiskUtils.createButton("Storage Bars", DiskUtils.BG_BASE, false);
        JPanel modeSwitch = DiskUtils.createSegmentedGroup(clusterModeBtn, sunburstModeBtn, barsModeBtn);

        stageHeader.add(crumbScroll, BorderLayout.CENTER);
        stageHeader.add(modeSwitch, BorderLayout.EAST);

        centerStage.add(stageHeader, BorderLayout.NORTH);
        centerStage.add(visualPanel, BorderLayout.CENTER);
        centerStage.add(buildQuickActionBar(), BorderLayout.SOUTH);

        JPanel rightInspector = buildInspectorPanel();
        explorerPanel.setMinimumSize(new Dimension(240, 200));
        explorerPanel.setPreferredSize(new Dimension(255, 500));
        centerStage.setMinimumSize(new Dimension(440, 300));
        rightInspector.setMinimumSize(new Dimension(340, 300));

        JSplitPane centerRightSplit = createDarkSplitPane(centerStage, rightInspector, 0.62);
        JSplitPane fullSplit = createDarkSplitPane(explorerPanel, centerRightSplit, 0.22);

        workspace.add(fullSplit, BorderLayout.CENTER);
        return workspace;
    }

    private JPanel buildQuickActionBar() {
        quickActionBar = new JPanel(new BorderLayout(12, 0));
        quickActionBar.setBackground(DiskUtils.BG_SURFACE);
        quickActionBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, DiskUtils.BORDER),
                new EmptyBorder(8, 12, 8, 12)
        ));

        JPanel info = new JPanel(new GridLayout(2, 1, 0, 2));
        info.setOpaque(false);
        info.setMinimumSize(new Dimension(100, 32));
        quickFileNameLbl = new JLabel("No file selected");
        quickFileNameLbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        quickFileNameLbl.setForeground(DiskUtils.TEXT_PRIMARY);

        quickFilePathLbl = new JLabel("");
        quickFilePathLbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        quickFilePathLbl.setForeground(DiskUtils.TEXT_MUTED);
        info.add(quickFileNameLbl);
        info.add(quickFilePathLbl);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        btns.setOpaque(false);

        JButton previewBtn = DiskUtils.createButton("Preview", DiskUtils.ACCENT_BLUE, false);
        JButton openBtn = DiskUtils.createButton("Open", DiskUtils.BG_ELEVATED, true);
        JButton explorerBtn = DiskUtils.createButton("Explorer", DiskUtils.BG_ELEVATED, true);
        quickCopyBtn = DiskUtils.createButton("Copy Path", DiskUtils.BG_ELEVATED, true);
        JButton delBtn = DiskUtils.createDangerButton("Delete");
        for (JButton b : new JButton[]{previewBtn, openBtn, explorerBtn, quickCopyBtn, delBtn}) {
            b.setBorder(new EmptyBorder(6, 10, 6, 10));
        }

        previewBtn.addActionListener(e -> {
            if (selectedFile != null) openPreviewDialog(selectedFile);
        });
        openBtn.addActionListener(e -> {
            if (selectedFile != null) DiskUtils.openWithSystemApp(selectedFile.getPath());
        });
        explorerBtn.addActionListener(e -> {
            if (selectedFile != null) DiskUtils.showInExplorer(selectedFile.getPath());
        });
        quickCopyBtn.addActionListener(e -> {
            if (selectedFile != null) {
                DiskUtils.copyToClipboard(selectedFile.getPath().toString());
                quickCopyBtn.setText("Copied!");
            }
        });
        delBtn.addActionListener(e -> {
            if (selectedFile != null) deleteSingleFile(selectedFile);
        });

        btns.add(previewBtn);
        btns.add(openBtn);
        btns.add(explorerBtn);
        btns.add(quickCopyBtn);
        btns.add(delBtn);

        quickActionBar.add(info, BorderLayout.CENTER);
        quickActionBar.add(btns, BorderLayout.EAST);
        quickActionBar.setVisible(false);
        return quickActionBar;
    }

    private JPanel buildInspectorPanel() {
        JPanel inspector = new JPanel(new BorderLayout());
        inspector.setBackground(DiskUtils.BG_SURFACE);

        JPanel tabHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        tabHeader.setBackground(DiskUtils.BG_SURFACE);
        tabHeader.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, DiskUtils.BORDER));

        dupesTabBtn = DiskUtils.createButton("Duplicates (SHA-256)", DiskUtils.ACCENT_BLUE, false);
        largestTabBtn = DiskUtils.createButton("Largest Files", DiskUtils.BG_BASE, false);
        tabHeader.add(DiskUtils.createSegmentedGroup(dupesTabBtn, largestTabBtn));

        // Tab 1: Duplicates
        JPanel dupesPane = new JPanel(new BorderLayout());
        dupesPane.setBackground(DiskUtils.BG_BASE);

        dupeSummaryLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        dupeSummaryLabel.setForeground(DiskUtils.TEXT_SECONDARY);
        dupeSummaryLabel.setBorder(new EmptyBorder(8, 12, 8, 12));
        dupesPane.add(dupeSummaryLabel, BorderLayout.NORTH);

        JScrollPane dupeScroll = new JScrollPane(dupeTable);
        DiskUtils.styleScrollPane(dupeScroll, DiskUtils.BG_BASE);
        dupesPane.add(dupeScroll, BorderLayout.CENTER);

        JPanel dupeFooter = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        dupeFooter.setBackground(DiskUtils.BG_SURFACE);
        dupeFooter.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, DiskUtils.BORDER));
        dupeFooter.add(autoSelectBtn);
        dupeFooter.add(deleteDupeBtn);
        dupesPane.add(dupeFooter, BorderLayout.SOUTH);

        // Tab 2: Largest Files
        JPanel largestPane = new JPanel(new BorderLayout());
        largestPane.setBackground(DiskUtils.BG_BASE);

        JScrollPane largestScroll = new JScrollPane(largestTable);
        DiskUtils.styleScrollPane(largestScroll, DiskUtils.BG_BASE);
        largestPane.add(largestScroll, BorderLayout.CENTER);

        JPanel largestFooter = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        largestFooter.setBackground(DiskUtils.BG_SURFACE);
        largestFooter.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, DiskUtils.BORDER));
        largestFooter.add(openLargestBtn);
        largestFooter.add(deleteLargestBtn);
        largestPane.add(largestFooter, BorderLayout.SOUTH);

        inspectorBody.add(dupesPane, TAB_DUPES);
        inspectorBody.add(largestPane, TAB_LARGEST);

        inspector.add(tabHeader, BorderLayout.NORTH);
        inspector.add(inspectorBody, BorderLayout.CENTER);
        return inspector;
    }

    private JSplitPane createDarkSplitPane(Component left, Component right, double weight) {
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(weight);
        split.setDividerSize(3);
        split.setBorder(null);
        split.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                return new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        g.setColor(DiskUtils.BORDER);
                        g.fillRect(0, 0, getWidth(), getHeight());
                    }
                };
            }
        });
        return split;
    }

    private JPanel wrapKpiCard(String title, JComponent content) {
        JPanel card = new JPanel(new BorderLayout(0, 4)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DiskUtils.BG_SURFACE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g2.setColor(DiskUtils.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(9, 12, 9, 12));

        JLabel lbl = new JLabel(title);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 10));
        lbl.setForeground(DiskUtils.TEXT_MUTED);

        card.add(lbl, BorderLayout.NORTH);
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    private JLabel createKpiValueLabel(String initial) {
        JLabel lbl = new JLabel(initial);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 16));
        lbl.setForeground(DiskUtils.TEXT_PRIMARY);
        return lbl;
    }

    private void wireEvents() {
        homeBtn.addActionListener(e -> {
            rootCards.show(mainContent, VIEW_HOME);
            backBtn.setEnabled(false);
        });
        browseBtn.addActionListener(e -> chooseAndScanFolder());
        backBtn.addActionListener(e -> {
            FolderComposite cur = visualPanel.getCurrentFolder();
            if (cur != null && cur.getParent() != null) {
                visualPanel.zoomOut();
            } else {
                rootCards.show(mainContent, VIEW_HOME);
                backBtn.setEnabled(false);
            }
        });
        stopBtn.addActionListener(e -> {
            if (activeScanner != null) {
                activeScanner.requestStop();
            }
            stopBtn.setEnabled(false);
            statusLabel.setText("Stopping scan...");
        });

        clusterModeBtn.addActionListener(e -> switchVisualMode(ViewMode.CLUSTER));
        sunburstModeBtn.addActionListener(e -> switchVisualMode(ViewMode.SUNBURST));
        barsModeBtn.addActionListener(e -> switchVisualMode(ViewMode.BARS));

        dupesTabBtn.addActionListener(e -> switchInspectorTab(TAB_DUPES));
        largestTabBtn.addActionListener(e -> switchInspectorTab(TAB_LARGEST));

        autoSelectBtn.addActionListener(e -> autoSelectExtraCopies());
        deleteDupeBtn.addActionListener(e -> deleteSelectedDuplicates());
        openLargestBtn.addActionListener(e -> openSelectedLargestFolder());
        deleteLargestBtn.addActionListener(e -> deleteSelectedLargestFile());

        explorerPanel.setOnFolderSelected(visualPanel::setFolder);
        explorerPanel.setOnFileSelected(this::selectFileForAction);
        explorerPanel.setOnPreviewFile(this::openPreviewDialog);

        visualPanel.setOnFolderChanged(folder -> {
            updateBreadcrumbs(folder);
            explorerPanel.selectFolder(folder);
            backBtn.setEnabled(folder != null);
        });
        visualPanel.setOnFileSelected(this::selectFileForAction);
        visualPanel.setOnPreviewFile(this::openPreviewDialog);
        visualPanel.setOnDeleteFile(this::deleteSingleFile);
        visualPanel.setOnHoverStatus(statusLabel::setText);

        dupeTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                deleteDupeBtn.setEnabled(dupeTable.getSelectedRowCount() > 0);
                int row = dupeTable.getSelectedRow();
                if (row >= 0) {
                    DuplicateEntry entry = duplicateEntries.get(dupeTable.convertRowIndexToModel(row));
                    selectPathAsFileLeaf(entry.getFileName(), entry.getPath(), entry.getSize());
                }
            }
        });
        dupeTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && dupeTable.getSelectedRow() >= 0) {
                    DuplicateEntry entry = duplicateEntries.get(dupeTable.convertRowIndexToModel(dupeTable.getSelectedRow()));
                    openPreviewDialog(new FileLeaf(entry.getFileName(), entry.getPath(), null,
                            entry.getSize(), DiskUtils.detectCategory(entry.getFileName())));
                }
            }
        });

        largestTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                boolean hasSel = largestTable.getSelectedRowCount() > 0;
                openLargestBtn.setEnabled(hasSel);
                deleteLargestBtn.setEnabled(hasSel);
                int row = largestTable.getSelectedRow();
                if (row >= 0) {
                    selectFileForAction(largestFiles.get(largestTable.convertRowIndexToModel(row)));
                }
            }
        });
        largestTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && largestTable.getSelectedRow() >= 0) {
                    openPreviewDialog(largestFiles.get(largestTable.convertRowIndexToModel(largestTable.getSelectedRow())));
                }
            }
        });
    }

    private void selectPathAsFileLeaf(String name, Path path, long size) {
        selectFileForAction(new FileLeaf(name, path, null, size, DiskUtils.detectCategory(name)));
    }

    private void selectFileForAction(FileLeaf file) {
        this.selectedFile = file;
        if (file == null) {
            quickActionBar.setVisible(false);
            return;
        }
        quickFileNameLbl.setText(file.getName() + "  \u2022  " + DiskUtils.formatSize(file.getSize())
                + "  (" + file.getCategory().getLabel() + ")");
        quickFilePathLbl.setText(file.getPath().toString());
        quickCopyBtn.setText("Copy Path");
        quickActionBar.setVisible(true);
    }

    private void openPreviewDialog(FileLeaf file) {
        new FilePreviewDialog(this, file, this::deleteSingleFile).setVisible(true);
    }

    private void switchVisualMode(ViewMode mode) {
        visualPanel.setViewMode(mode);
        clusterModeBtn.setBackground(mode == ViewMode.CLUSTER ? DiskUtils.ACCENT_BLUE : DiskUtils.BG_BASE);
        sunburstModeBtn.setBackground(mode == ViewMode.SUNBURST ? DiskUtils.ACCENT_BLUE : DiskUtils.BG_BASE);
        barsModeBtn.setBackground(mode == ViewMode.BARS ? DiskUtils.ACCENT_BLUE : DiskUtils.BG_BASE);
        clusterModeBtn.repaint();
        sunburstModeBtn.repaint();
        barsModeBtn.repaint();
    }

    private void switchInspectorTab(String tab) {
        inspectorCards.show(inspectorBody, tab);
        boolean isDupes = TAB_DUPES.equals(tab);
        dupesTabBtn.setBackground(isDupes ? DiskUtils.ACCENT_BLUE : DiskUtils.BG_BASE);
        largestTabBtn.setBackground(!isDupes ? DiskUtils.ACCENT_BLUE : DiskUtils.BG_BASE);
        dupesTabBtn.repaint();
        largestTabBtn.repaint();
    }

    private void updateBreadcrumbs(FolderComposite folder) {
        breadcrumbPanel.removeAll();
        if (folder == null) {
            breadcrumbPanel.revalidate();
            breadcrumbPanel.repaint();
            return;
        }
        List<FolderComposite> chain = new ArrayList<>();
        FileNode cur = folder;
        while (cur instanceof FolderComposite) {
            chain.add(0, (FolderComposite) cur);
            cur = cur.getParent();
        }
        for (int i = 0; i < chain.size(); i++) {
            FolderComposite f = chain.get(i);
            JButton crumb = DiskUtils.createButton(f.getName(), DiskUtils.BG_ELEVATED, true);
            crumb.setBorder(new EmptyBorder(4, 9, 4, 9));
            crumb.setFont(new Font("Segoe UI", i == chain.size() - 1 ? Font.BOLD : Font.PLAIN, 11));
            crumb.addActionListener(e -> visualPanel.setFolder(f));
            breadcrumbPanel.add(crumb);

            if (i < chain.size() - 1) {
                JLabel sep = new JLabel(">");
                sep.setForeground(DiskUtils.TEXT_MUTED);
                breadcrumbPanel.add(sep);
            }
        }
        breadcrumbPanel.revalidate();
        breadcrumbPanel.repaint();
    }

    private void chooseAndScanFolder() {
        JFileChooser chooser = new JFileChooser(System.getProperty("user.home"));
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Select Folder or Drive to Analyze");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            startFolderScan(chooser.getSelectedFile().toPath());
        }
    }

    private void startFolderScan(Path targetPath) {
        long expected = 0;
        for (DriveInfo d : DiskUtils.getSystemDrives()) {
            if (d.getPath().equals(targetPath)) {
                expected = d.getUsedBytes();
                break;
            }
        }
        DiskScannerWorker worker = new DiskScannerWorker(targetPath, expected, welcomePanel.isFastMode(), this::onScanProgress);
        launchUnifiedScan(worker, targetPath.toString());
    }

    private void startFullPcScan() {
        List<DriveInfo> drives = DiskUtils.getSystemDrives();
        if (drives.isEmpty()) {
            DiskUtils.showInfoDialog(this, "No Drives Found", "No accessible local drives were detected.", true);
            return;
        }
        List<Path> roots = new ArrayList<>();
        long expected = 0;
        for (DriveInfo d : drives) {
            roots.add(d.getPath());
            expected += d.getUsedBytes();
        }
        DiskScannerWorker worker = new DiskScannerWorker(roots, "This PC", expected, welcomePanel.isFastMode(), this::onScanProgress);
        launchUnifiedScan(worker, "Full PC (" + roots.size() + " drives)");
    }

    private void onScanProgress(DiskScannerWorker.ScanProgress p) {
        String filesTxt = String.format("%,d files", p.filesCount);
        String sizeTxt = DiskUtils.formatSize(p.scannedBytes)
                + (p.hashedCount > 0 ? "  \u2022  " + String.format("%,d hashed", p.hashedCount) : "");
        int stage = p.finalizing ? 2 : 0;
        fullScanLoader.updateProgress(stage, p.percent, filesTxt, sizeTxt, p.currentPath);
        statusLabel.setText("Parallel Scan: " + filesTxt + " (" + DiskUtils.formatSize(p.scannedBytes) + ")");
    }

    private void launchUnifiedScan(DiskScannerWorker scanner, String label) {
        activeScanner = scanner;
        selectedFile = null;
        quickActionBar.setVisible(false);
        setBusyState(true);
        stopBtn.setVisible(true);
        stopBtn.setEnabled(true);

        duplicateEntries.clear();
        refreshDuplicateTable();

        fullScanLoader.start("Analyzing " + label,
                new String[]{"1. Scanning Storage", "2. Hashing Duplicates", "3. Building Map"}, true);
        rootCards.show(mainContent, VIEW_LOADING);
        statusLabel.setText("Scanning " + label + " in parallel...");

        scanner.addPropertyChangeListener(evt -> {
            if ("state".equals(evt.getPropertyName()) && SwingWorker.StateValue.DONE.equals(evt.getNewValue())) {
                activeScanner = null;
                try {
                    DiskScannerWorker.ScanResult result = scanner.get();
                    rootFolder = result.rootFolder;
                    duplicateEntries.clear();
                    duplicateEntries.addAll(result.duplicates);
                    finishUnifiedLoad(scanner.wasStoppedEarly(), scanner.getSkippedFolders());
                } catch (Exception ex) {
                    fullScanLoader.stop();
                    stopBtn.setVisible(false);
                    rootCards.show(mainContent, VIEW_HOME);
                    setBusyState(false);
                    DiskUtils.showInfoDialog(MainFrame.this, "Scan Error",
                            "Could not scan target: " + ex.getMessage(), true);
                }
            }
        });
        scanner.execute();
    }

    private void finishUnifiedLoad(boolean stoppedEarly, int skippedFolders) {
        fullScanLoader.updateProgress(2, 100,
                String.format("%,d files", rootFolder.getFileCount()),
                DiskUtils.formatSize(rootFolder.getSize()),
                "Ready!");
        fullScanLoader.stop();
        stopBtn.setVisible(false);

        explorerPanel.setRootFolder(rootFolder);
        visualPanel.setFolder(rootFolder);
        refreshKpisAndLargest();
        refreshDuplicateTable();
        rootCards.show(mainContent, VIEW_ANALYZER);
        setBusyState(false);

        String note = skippedFolders > 0 ? " (" + skippedFolders + " protected folders skipped)" : "";
        statusLabel.setText((stoppedEarly ? "Partial scan: " : "Ready: ")
                + String.format("%,d", rootFolder.getFileCount()) + " files ("
                + DiskUtils.formatSize(rootFolder.getSize()) + ")  |  "
                + duplicateEntries.size() + " duplicate files detected" + note);
    }

    private void refreshKpisAndLargest() {
        if (rootFolder == null) return;
        kpiSizeVal.setText(DiskUtils.formatSize(rootFolder.getSize()));
        kpiFilesVal.setText(String.format("%,d", rootFolder.getFileCount()));
        categoryBarPanel.setBreakdown(rootFolder.getCategoryBreakdown(), rootFolder.getSize());

        largestFiles.clear();
        largestFiles.addAll(rootFolder.getTopLargestFiles(50));
        largestTableModel.setRowCount(0);
        for (FileLeaf leaf : largestFiles) {
            largestTableModel.addRow(new Object[]{
                    leaf.getName(),
                    leaf.getCategory().getLabel(),
                    DiskUtils.formatSize(leaf.getSize()),
                    leaf.getPath().toString()
            });
        }
    }

    private void autoSelectExtraCopies() {
        dupeTable.clearSelection();
        Set<Integer> seenGroups = new HashSet<>();
        for (int i = 0; i < duplicateEntries.size(); i++) {
            int gid = duplicateEntries.get(i).getGroupId();
            if (seenGroups.contains(gid)) {
                dupeTable.addRowSelectionInterval(i, i);
            } else {
                seenGroups.add(gid);
            }
        }
    }

    private void deleteSelectedDuplicates() {
        int[] rows = dupeTable.getSelectedRows();
        if (rows.length == 0) return;

        List<DuplicateEntry> toDelete = new ArrayList<>();
        long bytesToFree = 0;
        for (int r : rows) {
            DuplicateEntry entry = duplicateEntries.get(dupeTable.convertRowIndexToModel(r));
            toDelete.add(entry);
            bytesToFree += entry.getSize();
        }

        boolean confirmed = DiskUtils.showConfirmDelete(this,
                "Delete " + toDelete.size() + " Duplicate File(s)?",
                "These files will be permanently removed from your disk and cannot be undone.\n\nReclaimable space: "
                        + DiskUtils.formatSize(bytesToFree),
                "Delete Permanently");
        if (!confirmed) return;

        long freed = 0;
        int deleted = 0;
        for (DuplicateEntry entry : toDelete) {
            try {
                if (Files.deleteIfExists(entry.getPath())) {
                    freed += entry.getSize();
                    deleted++;
                    duplicateEntries.remove(entry);
                    if (rootFolder != null) rootFolder.removeByPath(entry.getPath());
                    if (selectedFile != null && selectedFile.getPath().equals(entry.getPath())) {
                        selectFileForAction(null);
                    }
                }
            } catch (IOException ex) {
                DiskUtils.showInfoDialog(this, "Delete Failed",
                        "Cannot delete " + entry.getFileName() + ": " + ex.getMessage(), true);
            }
        }

        cleanSingletonDuplicates();
        refreshDuplicateTable();
        if (deleted > 0) onSpaceReclaimed(freed, deleted);
    }

    private void deleteSingleFile(FileLeaf leaf) {
        boolean confirmed = DiskUtils.showConfirmDelete(this,
                "Delete File?",
                leaf.getName() + " (" + DiskUtils.formatSize(leaf.getSize())
                        + ") will be permanently deleted from disk.\n\nPath: " + leaf.getPath(),
                "Delete File");
        if (!confirmed) return;

        try {
            if (Files.deleteIfExists(leaf.getPath())) {
                if (rootFolder != null) rootFolder.removeByPath(leaf.getPath());
                duplicateEntries.removeIf(e -> e.getPath().equals(leaf.getPath()));
                cleanSingletonDuplicates();
                refreshDuplicateTable();
                if (selectedFile != null && selectedFile.getPath().equals(leaf.getPath())) {
                    selectFileForAction(null);
                }
                onSpaceReclaimed(leaf.getSize(), 1);
            }
        } catch (IOException ex) {
            DiskUtils.showInfoDialog(this, "Delete Failed",
                    "Cannot delete file: " + ex.getMessage(), true);
        }
    }

    private void cleanSingletonDuplicates() {
        Map<Integer, Integer> counts = new HashMap<>();
        for (DuplicateEntry e : duplicateEntries) {
            counts.merge(e.getGroupId(), 1, Integer::sum);
        }
        duplicateEntries.removeIf(e -> counts.getOrDefault(e.getGroupId(), 0) <= 1);
    }

    private void openSelectedLargestFolder() {
        int row = largestTable.getSelectedRow();
        if (row < 0) return;
        FileLeaf leaf = largestFiles.get(largestTable.convertRowIndexToModel(row));
        DiskUtils.showInExplorer(leaf.getPath());
    }

    private void deleteSelectedLargestFile() {
        int row = largestTable.getSelectedRow();
        if (row < 0) return;
        deleteSingleFile(largestFiles.get(largestTable.convertRowIndexToModel(row)));
    }

    private void onSpaceReclaimed(long freed, int count) {
        reclaimedBytes += freed;
        updateRankBadge();
        visualPanel.refresh();
        explorerPanel.refreshTree();
        refreshKpisAndLargest();
        updateBreadcrumbs(visualPanel.getCurrentFolder());
        statusLabel.setText("Deleted " + count + " file(s) and reclaimed " + DiskUtils.formatSize(freed) + ".");
    }

    private void refreshDuplicateTable() {
        dupeTableModel.setRowCount(0);
        Map<Integer, Long> groupSizes = new HashMap<>();
        Map<Integer, Integer> groupCounts = new HashMap<>();

        for (DuplicateEntry entry : duplicateEntries) {
            dupeTableModel.addRow(new Object[]{
                    "#" + entry.getGroupId(),
                    entry.getFileName(),
                    DiskUtils.formatSize(entry.getSize()),
                    entry.getPath().toString()
            });
            groupSizes.put(entry.getGroupId(), entry.getSize());
            groupCounts.merge(entry.getGroupId(), 1, Integer::sum);
        }

        long wasted = 0;
        for (Map.Entry<Integer, Integer> g : groupCounts.entrySet()) {
            wasted += groupSizes.getOrDefault(g.getKey(), 0L) * Math.max(0, g.getValue() - 1);
        }

        if (duplicateEntries.isEmpty()) {
            dupeSummaryLabel.setText("No duplicate files found");
            kpiWasteVal.setText("0 B");
        } else {
            dupeSummaryLabel.setText(duplicateEntries.size() + " files | Reclaimable: " + DiskUtils.formatSize(wasted));
            kpiWasteVal.setText(DiskUtils.formatSize(wasted));
        }

        autoSelectBtn.setEnabled(!duplicateEntries.isEmpty());
        deleteDupeBtn.setEnabled(dupeTable.getSelectedRowCount() > 0);
    }

    private void updateRankBadge() {
        rankBadge.setText(DiskUtils.getRankTitle(reclaimedBytes)
                + "  \u2022  Reclaimed: " + DiskUtils.formatSize(reclaimedBytes));
        rankBadge.repaint();
    }

    private void setBusyState(boolean busy) {
        homeBtn.setEnabled(!busy);
        browseBtn.setEnabled(!busy);
        backBtn.setEnabled(!busy && visualPanel.getCurrentFolder() != null);
    }

    private static class CategoryBarPanel extends JPanel {
        private Map<FileCategory, Long> breakdown = Collections.emptyMap();
        private long total = 0;

        CategoryBarPanel() {
            setOpaque(false);
            setLayout(new BorderLayout(0, 6));
            setPreferredSize(new Dimension(210, 32));
            JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            legend.setOpaque(false);
            FileCategory[] cats = {FileCategory.VIDEO, FileCategory.IMAGE, FileCategory.DOCUMENT, FileCategory.CODE, FileCategory.OTHER};
            for (FileCategory c : cats) {
                JLabel dot = new JLabel("\u25CF " + c.getLabel());
                dot.setFont(new Font("Segoe UI", Font.PLAIN, 10));
                dot.setForeground(c.getColor());
                legend.add(dot);
            }
            add(legend, BorderLayout.SOUTH);
        }

        void setBreakdown(Map<FileCategory, Long> breakdown, long total) {
            this.breakdown = breakdown;
            this.total = total;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int barH = 8;
            int barW = getWidth();
            g2.setColor(DiskUtils.BG_BASE);
            g2.fillRoundRect(0, 2, barW, barH, 4, 4);

            if (total > 0 && !breakdown.isEmpty()) {
                FileCategory[] order = {FileCategory.VIDEO, FileCategory.IMAGE, FileCategory.DOCUMENT, FileCategory.CODE, FileCategory.OTHER};
                int x = 0;
                for (FileCategory c : order) {
                    long val = breakdown.getOrDefault(c, 0L);
                    if (val <= 0) continue;
                    int segW = Math.max(2, (int) Math.round((val * (double) barW) / total));
                    g2.setColor(c.getColor());
                    g2.fillRect(x, 2, Math.min(segW, barW - x), barH);
                    x += segW;
                }
            }
            g2.dispose();
        }
    }

    public static void main(String[] args) {
        DiskUtils.applyDarkTheme();
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }
}
