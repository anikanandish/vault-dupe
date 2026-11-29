package com.vaultdupe.ui;

import com.vaultdupe.core.engine.ScanProgress;
import com.vaultdupe.core.engine.ScanResult;
import com.vaultdupe.core.engine.StorageEngineService;
import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.MatchType;
import com.vaultdupe.core.model.ReclaimAction;
import com.vaultdupe.core.model.ScanState;
import com.vaultdupe.core.strategy.ReclaimResult;
import com.vaultdupe.db.DatabaseManager;
import com.vaultdupe.db.ScanSessionSummary;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Bounds;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.AmbientLight;
import javafx.scene.DepthTest;
import javafx.scene.Group;
import javafx.scene.PerspectiveCamera;
import javafx.scene.PointLight;
import javafx.scene.SubScene;
import javafx.scene.SceneAntialiasing;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.Node;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.DrawMode;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.Sphere;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.transform.Rotate;
import javafx.util.Duration;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** JavaFX dashboard connected to the scan, history, and audited recovery services. */
public final class VaultDupeFxApplication extends Application {
    private final ObservableList<ClusterRow> clusterRows = FXCollections.observableArrayList();
    private final TableView<ClusterRow> clusterTable = new TableView<>();
    private final TableView<FileEntry> fileTable = new TableView<>();
    private final TableView<FileRecord> allFilesTable = new TableView<>();
    private final TabPane views = new TabPane();
    private final PieChart driveUsageChart = new PieChart();
    private final Label drivePercent = new Label("—%");
    private final Label driveCaption = new Label("scan a folder");
    private final Label driveScope = new Label("Scan results will show possible duplicate space in the selected folder.");
    private ScrollPane pageScroll;
    private final ComboBox<FileEntry> keeperPicker = new ComboBox<>();
    private final Label folderLabel = new Label("Choose a folder to begin");
    private final Label statusLabel = new Label("Ready");
    private final Label filesMetric = new Label("—");
    private final Label groupsMetric = new Label("—");
    private final Label spaceMetric = new Label("—");
    private final Label selectedDetails = new Label("Select a duplicate group and file to inspect it.");
    private final Label keeperDetails = new Label("Choose which copy to keep.");
    private final Label matchExplanation = new Label("Choose a match group to see what VaultDupe found.");
    private final ImageView selectedPreview = preview();
    private final ImageView keeperPreview = preview();
    private final Label selectedFileIcon = fileTypeIcon();
    private final Label keeperFileIcon = fileTypeIcon();
    private final ProgressBar progressBar = new ProgressBar(0);
    private final StorageTreemapView storageTreemap = new StorageTreemapView();
    private final CategoryAxis typeAxis = new CategoryAxis();
    private final NumberAxis typeValueAxis = new NumberAxis();
    private final BarChart<Number, String> typeChart = new BarChart<>(typeValueAxis, typeAxis);
    private final ComboBox<String> typeMetricPicker = new ComboBox<>();
    private final VBox typeBreakdown = new VBox(6);
    private java.util.Map<com.vaultdupe.core.model.FileCategory, Long> typeByteTotals = java.util.Map.of();
    private java.util.Map<com.vaultdupe.core.model.FileCategory, Long> typeFileCounts = java.util.Map.of();
    private final Button scanButton = new Button("Start scan");
    private final Button demoButton = new Button("Scan demo");
    private final Button cancelButton = new Button("Cancel");
    private final Button trashButton = new Button("Move selected to Recycle Bin");
    private final Button hardLinkButton = new Button("Replace with hard link");
    private Button activeNavButton;

    private DatabaseManager database;
    private StorageEngineService engine;
    private ExecutorService actions;
    private Path selectedRoot;
    private long scannedFolderBytes;
    private long movedFromFolderBytes;
    private long activeSessionId = -1;
    private boolean scanRunning;
    private boolean actionRunning;
    private final AtomicLong lastProgressUpdate = new AtomicLong();

    @Override public void start(Stage stage) throws Exception {
        database = new DatabaseManager(Path.of("data", "vaultdupe.db"));
        engine = new StorageEngineService(database);
        actions = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "vaultdupe-recovery");
            thread.setDaemon(true);
            return thread;
        });
        configureTables();
        BorderPane root = new BorderPane();
        root.getStyleClass().add("app-root");
        root.setTop(buildHeader(stage));
        root.setLeft(buildSidebar(stage));
        pageScroll = new ScrollPane(buildMainContent());
        pageScroll.setFitToWidth(true);
        pageScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pageScroll.getStyleClass().add("page-scroll");
        root.setCenter(pageScroll);
        Scene scene = new Scene(root, 1180, 800);
        var css = getClass().getResource("/com/vaultdupe/ui/vaultdupe.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
        stage.setTitle("VaultDupe — Storage Analyzer");
        stage.setMinWidth(760);
        stage.setMinHeight(680);
        stage.setScene(scene);
        stage.show();
        Path demoRoot = Path.of("demo-files").toAbsolutePath().normalize();
        if (demoRoot.toFile().isDirectory()) {
            selectedRoot = demoRoot;
            folderLabel.setText(demoRoot.toString());
            statusLabel.setText("Demo folder ready — click Scan demo");
        }
        updateFolderSpace();
        updateActionButtons();
    }

    private HBox buildHeader(Stage stage) {
        Label mark = new Label("V");
        mark.getStyleClass().add("brand-mark");
        Label title = new Label("VaultDupe");
        title.getStyleClass().add("brand-title");
        Label subtitle = new Label("Storage analyzer");
        subtitle.getStyleClass().add("muted");
        VBox identity = new VBox(1, title, subtitle);
        HBox brand = new HBox(12, mark, identity);
        brand.setAlignment(Pos.CENTER_LEFT);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button history = new Button("Scan history");
        history.getStyleClass().add("secondary-button");
        history.setOnAction(event -> showHistory(stage));
        Button minimize = new Button("—");
        minimize.getStyleClass().add("window-control");
        minimize.setAccessibleText("Minimize window");
        minimize.setOnAction(event -> stage.setIconified(true));
        Button maximize = new Button("□");
        maximize.getStyleClass().add("window-control");
        maximize.setAccessibleText("Maximize or restore window");
        maximize.setOnAction(event -> stage.setMaximized(!stage.isMaximized()));
        Button close = new Button("×");
        close.getStyleClass().add("window-control");
        close.setAccessibleText("Close VaultDupe");
        close.setOnAction(event -> stage.close());
        HBox controls = new HBox(6, minimize, maximize, close);
        controls.setAlignment(Pos.CENTER_RIGHT);
        HBox header = new HBox(16, brand, spacer, history, controls);
        header.setPadding(new Insets(20, 28, 18, 28));
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("top-header");
        return header;
    }

    private VBox buildMainContent() {
        Label pageTitle = new Label("Find duplicate files");
        pageTitle.getStyleClass().add("page-title");
        Label description = new Label("Compare files safely, review the matches, then choose an action.");
        description.getStyleClass().add("muted");
        HBox metrics = new HBox(14,
                metricCard("FILES SCANNED", filesMetric),
                metricCard("DUPLICATE GROUPS", groupsMetric),
                metricCard("POSSIBLE SPACE (REVIEW FIRST)", spaceMetric));
        metrics.getChildren().forEach(node -> HBox.setHgrow(node, Priority.ALWAYS));

        Button browse = new Button("Choose folder");
        browse.getStyleClass().add("secondary-button");
        browse.setOnAction(event -> chooseFolder());
        demoButton.getStyleClass().addAll("secondary-button", "violet-button");
        demoButton.setOnAction(event -> scanDemo());
        folderLabel.getStyleClass().add("path-label");
        HBox folderBar = new HBox(12, browse, demoButton, folderLabel);
        folderBar.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(folderLabel, Priority.ALWAYS);
        scanButton.getStyleClass().add("primary-button");
        cancelButton.getStyleClass().add("secondary-button");
        cancelButton.setDisable(true);
        scanButton.setOnAction(event -> startScan());
        cancelButton.setOnAction(event -> {
            engine.cancelScan();
            statusLabel.setText("Cancelling scan after the current file...");
            cancelButton.setDisable(true);
        });
        progressBar.setMaxWidth(Double.MAX_VALUE);
        progressBar.setPrefWidth(340);
        HBox scanControls = new HBox(12, scanButton, cancelButton, progressBar, statusLabel);
        scanControls.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(progressBar, Priority.ALWAYS);
        statusLabel.getStyleClass().add("muted");

        Label resultsHeading = new Label("Duplicate groups");
        resultsHeading.getStyleClass().add("section-title");
        VBox results = new VBox(12, resultsHeading, clusterTable);
        VBox.setVgrow(clusterTable, Priority.ALWAYS);
        VBox details = buildDetailsPanel();
        VBox workArea = new VBox(16, results, details);
        VBox.setVgrow(results, Priority.ALWAYS);
        Tab duplicatesTab = new Tab("Duplicate review", workArea);
        duplicatesTab.setClosable(false);
        Tab storageTab = new Tab("Storage map", storageTreemap);
        storageTab.setClosable(false);
        Tab filesTab = new Tab("All files", buildAllFilesView());
        filesTab.setClosable(false);
        views.getTabs().setAll(duplicatesTab, filesTab, storageTab);
        VBox.setVgrow(views, Priority.ALWAYS);

        Label safetyNote = new Label("Scans are read-only. Recovery actions happen only when you choose them.");
        safetyNote.getStyleClass().add("safety-note");
        VBox chartPanel = buildTypeChartPanel();
        VBox donutPanel = buildDonutPanel();
        HBox visualizations = new HBox(16, chartPanel, donutPanel);
        HBox.setHgrow(chartPanel, Priority.ALWAYS);
        donutPanel.setPrefWidth(270);
        VBox content = new VBox(16, buildHeroPanel(pageTitle, description), metrics, folderBar, scanControls,
                visualizations, views, safetyNote);
        content.setPadding(new Insets(10, 28, 24, 28));
        return content;
    }

    private HBox buildHeroPanel(Label pageTitle, Label description) {
        Label eyebrow = new Label("VAULTDUPE  /  STORAGE INTELLIGENCE");
        eyebrow.getStyleClass().add("hero-kicker");
        VBox copy = new VBox(7, eyebrow, pageTitle, description);
        copy.setAlignment(Pos.CENTER_LEFT);
        Region spacer = new Region();
        HBox.setHgrow(copy, Priority.ALWAYS);
        HBox.setHgrow(spacer, Priority.ALWAYS);
        SubScene orb = buildInteractiveOrb();
        HBox hero = new HBox(10, copy, spacer, orb);
        hero.getStyleClass().add("hero-panel");
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.setMinHeight(150);
        hero.setPrefHeight(150);
        hero.setPadding(new Insets(16, 22, 16, 22));
        return hero;
    }

    private SubScene buildInteractiveOrb() {
        Group rotating = new Group();
        Rotate pitch = new Rotate(-10, Rotate.X_AXIS);
        Rotate yaw = new Rotate(16, Rotate.Y_AXIS);
        Rotate idleSpin = new Rotate(0, Rotate.Y_AXIS);
        rotating.getTransforms().addAll(pitch, yaw, idleSpin);
        Timeline spin = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(idleSpin.angleProperty(), 0)),
                new KeyFrame(Duration.seconds(32), new KeyValue(idleSpin.angleProperty(), 360)));
        spin.setCycleCount(Animation.INDEFINITE);
        spin.play();

        PhongMaterial coreMaterial = new PhongMaterial(Color.web("#147c9d"));
        coreMaterial.setSpecularColor(Color.web("#b9f8ff"));
        coreMaterial.setSpecularPower(38);
        Sphere core = new Sphere(42, 48);
        core.setMaterial(coreMaterial);
        rotating.getChildren().add(core);

        MeshView outerRing = torus(75, 1.6, Color.web("#29d8ed"));
        outerRing.getTransforms().addAll(new Rotate(63, Rotate.X_AXIS), new Rotate(-17, Rotate.Y_AXIS));
        MeshView middleRing = torus(62, 1.05, Color.web("#5ca9ec"));
        middleRing.getTransforms().add(new Rotate(78, Rotate.Y_AXIS));
        rotating.getChildren().addAll(outerRing, middleRing);

        AmbientLight ambient = new AmbientLight(Color.web("#8cbdd0"));
        PointLight cyanLight = new PointLight(Color.web("#6beeff"));
        cyanLight.setTranslateX(-75);
        cyanLight.setTranslateY(-65);
        cyanLight.setTranslateZ(-115);
        PointLight blueLight = new PointLight(Color.web("#537fff"));
        blueLight.setTranslateX(70);
        blueLight.setTranslateY(30);
        blueLight.setTranslateZ(-70);
        Group world = new Group(rotating, ambient, cyanLight, blueLight);
        world.setDepthTest(DepthTest.ENABLE);

        SubScene scene = new SubScene(world, 210, 145, true, SceneAntialiasing.BALANCED);
        scene.setFill(Color.TRANSPARENT);
        PerspectiveCamera camera = new PerspectiveCamera(true);
        camera.setNearClip(0.1);
        camera.setFarClip(1200);
        camera.setTranslateZ(-310);
        scene.setCamera(camera);
        double[] lastPointer = {105, 72};
        scene.setOnMouseMoved(event -> {
            double nx = event.getX() / Math.max(scene.getWidth(), 1) - 0.5;
            double ny = event.getY() / Math.max(scene.getHeight(), 1) - 0.5;
            yaw.setAngle(16 + nx * 44);
            pitch.setAngle(-10 - ny * 34);
        });
        scene.setOnMousePressed(event -> {
            lastPointer[0] = event.getX();
            lastPointer[1] = event.getY();
        });
        scene.setOnMouseDragged(event -> {
            yaw.setAngle(yaw.getAngle() + (event.getX() - lastPointer[0]) * 0.8);
            pitch.setAngle(pitch.getAngle() - (event.getY() - lastPointer[1]) * 0.8);
            lastPointer[0] = event.getX();
            lastPointer[1] = event.getY();
        });
        scene.setOnMouseExited(event -> {
            yaw.setAngle(16);
            pitch.setAngle(-10);
        });
        scene.setAccessibleText("Interactive 3D VaultDupe orb. Move the pointer to tilt it.");
        return scene;
    }

    private MeshView torus(double majorRadius, double tubeRadius, Color color) {
        int around = 72;
        int tube = 10;
        TriangleMesh mesh = new TriangleMesh();
        float[] points = new float[around * tube * 3];
        int pointCursor = 0;
        for (int i = 0; i < around; i++) {
            double u = Math.PI * 2 * i / around;
            for (int j = 0; j < tube; j++) {
                double v = Math.PI * 2 * j / tube;
                points[pointCursor++] = (float) ((majorRadius + tubeRadius * Math.cos(v)) * Math.cos(u));
                points[pointCursor++] = (float) (tubeRadius * Math.sin(v));
                points[pointCursor++] = (float) ((majorRadius + tubeRadius * Math.cos(v)) * Math.sin(u));
            }
        }
        mesh.getPoints().setAll(points);
        mesh.getTexCoords().setAll(0, 0);
        int[] faces = new int[around * tube * 12];
        int faceCursor = 0;
        for (int i = 0; i < around; i++) {
            int nextI = (i + 1) % around;
            for (int j = 0; j < tube; j++) {
                int nextJ = (j + 1) % tube;
                int a = i * tube + j;
                int b = nextI * tube + j;
                int c = nextI * tube + nextJ;
                int d = i * tube + nextJ;
                int[] quad = {a, 0, b, 0, c, 0, a, 0, c, 0, d, 0};
                for (int value : quad) faces[faceCursor++] = value;
            }
        }
        mesh.getFaces().setAll(faces);
        MeshView view = new MeshView(mesh);
        PhongMaterial material = new PhongMaterial(color);
        material.setSpecularColor(Color.web("#d8fbff"));
        material.setSpecularPower(48);
        view.setMaterial(material);
        view.setCullFace(CullFace.NONE);
        view.setDrawMode(DrawMode.FILL);
        return view;
    }

    private VBox buildSidebar(Stage stage) {
        Label brand = new Label("◈  VaultDupe");
        brand.getStyleClass().add("sidebar-brand");
        Label mainMenu = new Label("MAIN MENU");
        mainMenu.getStyleClass().add("sidebar-caption");
        Button overview = navButton("⌂   Overview", () -> {
            views.getSelectionModel().select(0);
            pageScroll.setVvalue(0);
        });
        VBox menu = new VBox(8, mainMenu,
                overview,
                navButton("≡   Files", () -> navigateToView(1)),
                navButton("⌕   Duplicate Scanner", () -> navigateToView(0)),
                navButton("◉   Storage", () -> navigateToView(2)));
        activeNavButton = overview;
        overview.getStyleClass().add("active");
        Label workspace = new Label("WORKSPACE");
        workspace.getStyleClass().add("sidebar-caption");
        Button activity = navButton("◷   Activity", () -> showHistory(stage));
        VBox sidebar = new VBox(28, brand, menu, workspace, activity);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(205);
        sidebar.setMinWidth(175);
        return sidebar;
    }

    private Button navButton(String text, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("sidebar-nav");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(event -> {
            action.run();
            if (activeNavButton != null) activeNavButton.getStyleClass().remove("active");
            activeNavButton = button;
            if (!button.getStyleClass().contains("active")) button.getStyleClass().add("active");
        });
        return button;
    }

    private void navigateToView(int index) {
        views.getSelectionModel().select(index);
        Platform.runLater(() -> {
            Node content = pageScroll.getContent();
            double scrollRange = content.getBoundsInLocal().getHeight() - pageScroll.getViewportBounds().getHeight();
            if (scrollRange <= 0) return;
            Bounds tabBounds = views.getBoundsInParent();
            double target = Math.max(0, Math.min(1, tabBounds.getMinY() / scrollRange));
            pageScroll.setVvalue(target);
        });
    }

    private VBox buildAllFilesView() {
        Label heading = new Label("All scanned files");
        heading.getStyleClass().add("section-title");
        Label help = new Label("Files found in the most recent scan. Duplicate groups remain available in Duplicate review.");
        help.getStyleClass().add("muted");
        TableColumn<FileRecord, String> path = new TableColumn<>("File path");
        path.setCellValueFactory(row -> new SimpleStringProperty(row.getValue().path().toString()));
        TableColumn<FileRecord, String> size = new TableColumn<>("Size");
        size.setCellValueFactory(row -> new SimpleStringProperty(row.getValue().formattedSize()));
        TableColumn<FileRecord, String> category = new TableColumn<>("Type");
        category.setCellValueFactory(row -> new SimpleStringProperty(fileTypeCode(row.getValue().path()) + " · " + row.getValue().category().name()));
        allFilesTable.getColumns().setAll(List.of(path, size, category));
        allFilesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        allFilesTable.setPlaceholder(new Label("Scan a folder to list its files"));
        VBox page = new VBox(14, heading, help, allFilesTable);
        page.setPadding(new Insets(22));
        VBox.setVgrow(allFilesTable, Priority.ALWAYS);
        return page;
    }

    private VBox buildDetailsPanel() {
        Label heading = new Label("Review this match");
        heading.getStyleClass().add("section-title");
        matchExplanation.setWrapText(true);
        matchExplanation.getStyleClass().add("muted-small");
        Label keeperLabel = new Label("1. Choose the copy to keep");
        keeperLabel.getStyleClass().add("field-label");
        keeperPicker.setMaxWidth(Double.MAX_VALUE);
        keeperPicker.setPromptText("Choose a file to keep");
        keeperPicker.setOnAction(event -> updateComparison());

        Label selectedLabel = new Label("2. Choose the file to act on");
        selectedLabel.getStyleClass().add("field-label");
        HBox previews = new HBox(12,
                imageCard("KEEP THIS FILE", keeperPreview, keeperFileIcon, keeperDetails),
                imageCard("FILE TO ACT ON", selectedPreview, selectedFileIcon, selectedDetails));
        previews.getChildren().forEach(node -> HBox.setHgrow(node, Priority.ALWAYS));
        fileTable.setPlaceholder(new Label("Choose a match group, then select a file here"));
        fileTable.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> updateComparison());
        Label actionHeading = new Label("Recovery action");
        actionHeading.getStyleClass().add("field-label");
        trashButton.getStyleClass().addAll("secondary-button", "warning-button");
        hardLinkButton.getStyleClass().add("primary-button");
        trashButton.setOnAction(event -> confirmReclaim(ReclaimAction.TRASH));
        hardLinkButton.setOnAction(event -> confirmReclaim(ReclaimAction.HARDLINK));
        trashButton.setMaxWidth(Double.MAX_VALUE);
        hardLinkButton.setMaxWidth(Double.MAX_VALUE);
        VBox actionButtons = new VBox(8, trashButton, hardLinkButton);
        Label actionHelp = new Label("A scan never deletes anything. Move to Recycle Bin is reversible. Hard link is available only for byte-identical files. Similar-looking images are suggestions; compare them before acting.");
        actionHelp.getStyleClass().add("muted-small");
        actionHelp.setWrapText(true);
        VBox panel = new VBox(10, heading, matchExplanation, keeperLabel, keeperPicker, selectedLabel, fileTable,
                previews, actionHeading, actionButtons, actionHelp);
        panel.getStyleClass().add("details-panel");
        panel.setPadding(new Insets(16));
        panel.setMaxWidth(Double.MAX_VALUE);
        VBox.setVgrow(fileTable, Priority.ALWAYS);
        return panel;
    }

    private VBox buildTypeChartPanel() {
        Label chartTitle = new Label("Storage by file type");
        chartTitle.getStyleClass().add("section-title");
        typeMetricPicker.setItems(FXCollections.observableArrayList("Total size", "File count"));
        typeMetricPicker.setValue("File count");
        typeMetricPicker.setOnAction(event -> renderTypeChart());
        typeMetricPicker.setPrefWidth(130);
        Label measureLabel = new Label("Measure");
        measureLabel.getStyleClass().add("field-label");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox chartHeading = new HBox(10, chartTitle, spacer, measureLabel, typeMetricPicker);
        chartHeading.setAlignment(Pos.CENTER_LEFT);
        Label chartHelp = new Label("Switch measures to compare total space or number of files. The rows show exact sizes and counts; hover over a bar for details.");
        chartHelp.getStyleClass().add("muted");
        chartHelp.setWrapText(true);
        typeAxis.setLabel("File type");
        typeValueAxis.setLabel("Total space (auto-scaled)");
        typeChart.setLegendVisible(false);
        typeChart.setAnimated(true);
        typeChart.setCategoryGap(22);
        typeChart.setBarGap(5);
        typeChart.setMinHeight(260);
        typeChart.setPrefHeight(340);
        VBox chartPanel = new VBox(10, chartHeading, chartHelp, typeBreakdown, typeChart);
        chartPanel.getStyleClass().add("details-panel");
        chartPanel.setPadding(new Insets(18));
        VBox.setVgrow(typeChart, Priority.ALWAYS);
        chartPanel.setMaxWidth(Double.MAX_VALUE);
        return chartPanel;
    }

    private VBox buildDonutPanel() {
        driveUsageChart.setLabelsVisible(false);
        driveUsageChart.setLegendVisible(false);
        driveUsageChart.setAnimated(false);
        driveUsageChart.setStartAngle(90);
        driveUsageChart.setClockwise(true);
        Tooltip.install(driveUsageChart, new Tooltip("Estimated duplicate space remaining in the latest folder scan. Similar-image matches are suggestions, not confirmed savings."));
        driveUsageChart.setPrefSize(250, 240);
        driveUsageChart.setMinSize(220, 220);
        Circle hole = new Circle(62, javafx.scene.paint.Color.web("#14243a"));
        drivePercent.getStyleClass().add("donut-percent");
        driveCaption.getStyleClass().add("muted-small");
        VBox center = new VBox(1, drivePercent, driveCaption);
        center.setAlignment(Pos.CENTER);
        StackPane donut = new StackPane(driveUsageChart, hole, center);
        driveScope.getStyleClass().add("muted-small");
        driveScope.setWrapText(true);
        driveScope.setMaxWidth(250);
        driveScope.setAlignment(Pos.CENTER);
        Label driveTitle = new Label("Selected-folder cleanup");
        driveTitle.getStyleClass().add("section-title");
        VBox driveCard = new VBox(8, driveTitle, donut, driveScope);
        driveCard.getStyleClass().add("details-panel");
        driveCard.setAlignment(Pos.CENTER);
        driveCard.setPadding(new Insets(16));
        return driveCard;
    }

    private void updateFolderSpace() {
        if (scannedFolderBytes <= 0) {
            driveUsageChart.setData(FXCollections.observableArrayList());
            drivePercent.setText("—%");
            driveCaption.setText("scan a folder");
            driveScope.setText("The circle will show estimated duplicate space after a scan.");
            return;
        }
        long possible = clusterRows.stream().mapToLong(ClusterRow::wastedBytes).sum();
        possible = Math.min(possible, scannedFolderBytes);
        long other = scannedFolderBytes - possible;
        driveUsageChart.setData(FXCollections.observableArrayList(
                new PieChart.Data("Possible duplicate space", possible),
                new PieChart.Data("Other scanned files", other)));
        drivePercent.setText(String.format(Locale.ROOT, "%.1f%%", possible * 100.0 / scannedFolderBytes));
        driveCaption.setText("possible");
        String detail = String.format(Locale.ROOT, "%s possible of %s scanned", formatBytes(possible), formatBytes(scannedFolderBytes));
        if (movedFromFolderBytes > 0) {
            detail += String.format(Locale.ROOT, "\nMoved from folder this session: %s", formatBytes(movedFromFolderBytes))
                    + "\nIn Recycle Bin; empty it to free drive space.";
        } else {
            detail += "\nEstimate only · review matches before acting.";
        }
        driveScope.setText(detail);
    }

    private void resetScanDisplay() {
        activeSessionId = -1;
        scannedFolderBytes = 0;
        movedFromFolderBytes = 0;
        clusterRows.clear();
        fileTable.getItems().clear();
        keeperPicker.getItems().clear();
        allFilesTable.getItems().clear();
        filesMetric.setText("—");
        groupsMetric.setText("—");
        spaceMetric.setText("—");
        storageTreemap.showFiles(selectedRoot, List.of());
        updateTypeChart(List.of());
        updateFolderSpace();
        updateActionButtons();
    }

    private VBox metricCard(String caption, Label value) {
        Label title = new Label(caption);
        title.getStyleClass().add("metric-caption");
        value.getStyleClass().add("metric-value");
        VBox card = new VBox(7, title, value);
        String explanation = switch (caption) {
            case "FILES SCANNED" -> "Number of files the latest scan examined in the selected folder.";
            case "DUPLICATE GROUPS" -> "Sets of files the scanner matched. Exact matches are byte-identical; similar-image matches are suggestions to review.";
            case "POSSIBLE SPACE (REVIEW FIRST)" -> "Estimated size of extra copies if you keep one file per group. Image matches can be false positives, so review them before acting.";
            default -> null;
        };
        if (explanation != null) {
            Tooltip tooltip = new Tooltip(explanation);
            tooltip.setWrapText(true);
            tooltip.setMaxWidth(340);
            Tooltip.install(card, tooltip);
        }
        card.getStyleClass().add("metric-card");
        card.getStyleClass().add(switch (caption) {
            case "FILES SCANNED" -> "metric-files";
            case "DUPLICATE GROUPS" -> "metric-groups";
            case "POSSIBLE SPACE (REVIEW FIRST)" -> "metric-space";
            default -> "";
        });
        card.setPadding(new Insets(14, 16, 14, 16));
        return card;
    }

    private VBox imageCard(String title, ImageView image, Label fileIcon, Label details) {
        Label caption = new Label(title);
        caption.getStyleClass().add("metric-caption");
        details.getStyleClass().add("muted-small");
        details.setWrapText(true);
        StackPane preview = new StackPane(image, fileIcon);
        preview.setMinHeight(130);
        VBox card = new VBox(7, caption, preview, details);
        card.getStyleClass().add("image-card");
        card.setPadding(new Insets(10));
        VBox.setVgrow(details, Priority.ALWAYS);
        return card;
    }

    private void configureTables() {
        // Keep each column strongly typed so selection data stays in the JavaFX model.
        clusterTable.setItems(clusterRows);
        clusterTable.setPlaceholder(new Label("Choose a folder and start a scan"));
        TableColumn<ClusterRow, String> matchColumn = new TableColumn<>("Match");
        matchColumn.setCellValueFactory(value -> new SimpleStringProperty(value.getValue().matchType()));
        matchColumn.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
            private final Label badge = new Label();
            { badge.getStyleClass().add("match-badge"); }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                badge.getStyleClass().removeAll("match-exact", "match-image", "match-document");
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    badge.setText(item);
                    String lower = item.toLowerCase(java.util.Locale.ROOT);
                    badge.getStyleClass().add(lower.contains("exact") || lower.contains("identical")
                            ? "match-exact" : lower.contains("image") || lower.contains("visual")
                            ? "match-image" : "match-document");
                    setGraphic(badge);
                    setText(null);
                }
            }
        });
        TableColumn<ClusterRow, String> similarityColumn = new TableColumn<>("Match detail");
        similarityColumn.setCellValueFactory(value -> new SimpleStringProperty(value.getValue().similarity()));
        TableColumn<ClusterRow, Number> countColumn = new TableColumn<>("Files");
        countColumn.setCellValueFactory(value -> new SimpleIntegerProperty(value.getValue().files.size()));
        TableColumn<ClusterRow, String> spaceColumn = new TableColumn<>("Possible space*");
        spaceColumn.setCellValueFactory(value -> new SimpleStringProperty(formatBytes(value.getValue().wastedBytes())));
        clusterTable.getColumns().setAll(List.of(matchColumn, similarityColumn, countColumn, spaceColumn));
        matchColumn.setPrefWidth(140);
        similarityColumn.setPrefWidth(90);
        countColumn.setPrefWidth(55);
        spaceColumn.setPrefWidth(130);
        clusterTable.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> showCluster(newValue));

        TableColumn<FileEntry, String> fileColumn = new TableColumn<>("File path");
        fileColumn.setCellValueFactory(value -> new SimpleStringProperty(value.getValue().record.path().toString()));
        TableColumn<FileEntry, String> kindColumn = new TableColumn<>("Kind");
        kindColumn.setCellValueFactory(value -> new SimpleStringProperty(fileTypeCode(value.getValue().record.path())));
        kindColumn.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
            private final Label badge = new Label();
            { badge.getStyleClass().add("file-type-badge"); }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(null);
                if (empty || item == null) setGraphic(null);
                else { badge.setText(item); setGraphic(badge); }
            }
        });
        kindColumn.setPrefWidth(72);
        TableColumn<FileEntry, String> sizeColumn = new TableColumn<>("Size");
        sizeColumn.setCellValueFactory(value -> new SimpleStringProperty(value.getValue().record.formattedSize()));
        fileTable.getColumns().setAll(List.of(kindColumn, fileColumn, sizeColumn));
        fileColumn.setPrefWidth(340);
        sizeColumn.setPrefWidth(90);
        fileTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private void chooseFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose a folder to scan");
        if (selectedRoot != null && selectedRoot.toFile().isDirectory()) chooser.setInitialDirectory(selectedRoot.toFile());
        var folder = chooser.showDialog(getPrimaryStage());
        if (folder != null) {
            selectedRoot = folder.toPath().toAbsolutePath().normalize();
            folderLabel.setText(selectedRoot.toString());
            resetScanDisplay();
            statusLabel.setText("Folder selected");
        }
    }

    private void scanDemo() {
        Path demoRoot = Path.of("demo-files").toAbsolutePath().normalize();
        if (!demoRoot.toFile().isDirectory()) {
            showError("Demo folder not found", "Run the app from the VaultDupe project folder so it can find demo-files.");
            return;
        }
        selectedRoot = demoRoot;
        folderLabel.setText(demoRoot.toString());
        startScan();
    }

    private Stage getPrimaryStage() { return (Stage) scanButton.getScene().getWindow(); }

    private void startScan() {
        if (selectedRoot == null) { chooseFolder(); if (selectedRoot == null) return; }
        resetScanDisplay();
        scanRunning = true;
        filesMetric.setText("0");
        groupsMetric.setText("0");
        spaceMetric.setText("0 B");
        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        scanButton.setDisable(true);
        cancelButton.setDisable(false);
        statusLabel.setText("Starting scan...");
        updateActionButtons();
        var future = engine.startScan(selectedRoot, progress -> {
            long now = System.currentTimeMillis();
            if (progress.stage() == ScanProgress.Stage.COMPLETE || now - lastProgressUpdate.get() > 250) {
                lastProgressUpdate.set(now);
                Platform.runLater(() -> {
                    String path = progress.currentPath() == null ? "" : " — " + progress.currentPath().getFileName();
                    statusLabel.setText(progress.stage() + " " + progress.completed() + path);
                });
            }
        });
        future.whenComplete((result, error) -> Platform.runLater(() -> {
            scanRunning = false;
            scanButton.setDisable(false);
            cancelButton.setDisable(true);
            progressBar.setProgress(1);
            if (error != null) {
                statusLabel.setText("Scan failed");
                showError("Scan failed", rootMessage(error));
            } else {
                showScanResult(result);
            }
            updateActionButtons();
        }));
    }

    private void showScanResult(ScanResult result) {
        activeSessionId = result.sessionId();
        allFilesTable.setItems(FXCollections.observableArrayList(result.scannedFiles()));
        filesMetric.setText(Long.toString(result.filesScanned()));
        groupsMetric.setText(Integer.toString(result.clusters().size()));
        spaceMetric.setText(formatBytes(result.estimatedWastedBytes()));
        for (DuplicateCluster cluster : result.clusters()) clusterRows.add(new ClusterRow(cluster));
        scannedFolderBytes = result.scannedFiles().stream().mapToLong(FileRecord::sizeBytes).sum();
        movedFromFolderBytes = 0;
        storageTreemap.showFiles(result.root(), result.scannedFiles());
        updateTypeChart(result.scannedFiles());
        updateFolderSpace();
        if (!clusterRows.isEmpty()) clusterTable.getSelectionModel().select(0);
        statusLabel.setText(result.state() + (result.filesSkipped() == 0 ? "" : " · " + result.filesSkipped() + " skipped"));
        if (result.state() == ScanState.FAILED) showError("Scan failed", String.join("\n", result.warnings()));
        else if (!result.warnings().isEmpty()) showInformation("Scan completed with warnings", String.join("\n", result.warnings()));
    }

    private void updateTypeChart(List<FileRecord> files) {
        java.util.Map<com.vaultdupe.core.model.FileCategory, Long> totals = new java.util.EnumMap<>(com.vaultdupe.core.model.FileCategory.class);
        java.util.Map<com.vaultdupe.core.model.FileCategory, Long> counts = new java.util.EnumMap<>(com.vaultdupe.core.model.FileCategory.class);
        for (FileRecord file : files) {
            totals.merge(file.category(), file.sizeBytes(), Math::addExact);
            counts.merge(file.category(), 1L, Math::addExact);
        }
        typeBreakdown.getChildren().clear();
        totals.entrySet().stream().sorted(java.util.Map.Entry.<com.vaultdupe.core.model.FileCategory, Long>comparingByValue().reversed())
                .forEach(entry -> {
                    var category = entry.getKey();
                    long bytes = entry.getValue();
                    long count = counts.getOrDefault(category, 0L);
                    Label kind = new Label(category.name());
                    kind.getStyleClass().add("type-breakdown-kind");
                    Label fileCount = new Label(count + (count == 1 ? " file" : " files"));
                    fileCount.getStyleClass().add("muted-small");
                    Region spacer = new Region();
                    HBox.setHgrow(spacer, Priority.ALWAYS);
                    Label size = new Label(formatBytes(bytes));
                    size.getStyleClass().add("type-breakdown-size");
                    HBox row = new HBox(10, kind, fileCount, spacer, size);
                    row.getStyleClass().add("type-breakdown-row");
                    row.getStyleClass().add(category.name().toLowerCase(java.util.Locale.ROOT));
                    row.setAlignment(Pos.CENTER_LEFT);
                    typeBreakdown.getChildren().add(row);
                });
        typeByteTotals = java.util.Map.copyOf(totals);
        typeFileCounts = java.util.Map.copyOf(counts);
        renderTypeChart();
    }

    private void renderTypeChart() {
        boolean byCount = "File count".equals(typeMetricPicker.getValue());
        java.util.Map<com.vaultdupe.core.model.FileCategory, Long> values = byCount ? typeFileCounts : typeByteTotals;
        long largestCategory = values.values().stream().mapToLong(Long::longValue).max().orElse(0L);
        double divisor;
        String unit;
        if (byCount) {
            divisor = 1.0;
            unit = "files";
        } else if (largestCategory >= 1024L * 1024 * 1024) {
            divisor = 1024.0 * 1024 * 1024;
            unit = "GB";
        } else if (largestCategory >= 1024L * 1024) {
            divisor = 1024.0 * 1024;
            unit = "MB";
        } else if (largestCategory >= 1024L) {
            divisor = 1024.0;
            unit = "KB";
        } else {
            divisor = 1.0;
            unit = "B";
        }
        typeChart.setTitle(byCount ? "File count by type" : "Total size by type");
        typeValueAxis.setLabel(byCount ? "Number of files" : "Total space (" + unit + ")");
        typeValueAxis.setForceZeroInRange(true);
        XYChart.Series<Number, String> series = new XYChart.Series<>();
        values.entrySet().stream().sorted(java.util.Map.Entry.<com.vaultdupe.core.model.FileCategory, Long>comparingByValue().reversed())
                .forEach(entry -> {
                    var category = entry.getKey();
                    long count = typeFileCounts.getOrDefault(category, 0L);
                    long bytes = typeByteTotals.getOrDefault(category, 0L);
                    XYChart.Data<Number, String> bar = new XYChart.Data<>(entry.getValue() / divisor, category.name());
                    String color = switch (category.name()) {
                        case "DOCUMENT" -> "#25c6dc";
                        case "IMAGE" -> "#438dd0";
                        case "VIDEO" -> "#657ce0";
                        case "AUDIO" -> "#39b9b5";
                        case "ARCHIVE" -> "#287f9f";
                        default -> "#71869a";
                    };
                    bar.nodeProperty().addListener((observable, oldNode, node) -> {
                        if (node != null) {
                            node.setStyle("-fx-bar-fill: " + color + ";");
                            Tooltip.install(node, new Tooltip(category.name() + " · " + count
                                    + (count == 1 ? " file · " : " files · ") + formatBytes(bytes)));
                        }
                    });
                    series.getData().add(bar);
                });
        typeChart.getData().setAll(List.of(series));
    }

    private void showCluster(ClusterRow row) {
        if (row == null) {
            fileTable.getItems().clear();
            keeperPicker.getItems().clear();
            selectedDetails.setText("Select a duplicate group and file to inspect it.");
            keeperDetails.setText("Choose which copy to keep.");
            matchExplanation.setText("Choose a match group to see what VaultDupe found.");
            updateActionButtons();
            return;
        }
        matchExplanation.setText(switch (row.cluster.matchType()) {
            case EXACT_BINARY -> "Exact match: SHA-256 confirms these files have identical contents. SHA-256 can detect changes against a trusted earlier hash; VaultDupe currently uses it to compare copies, not as a separate tamper-check feature.";
            case PERCEPTUAL_IMAGE -> "Image suggestion: these pictures have similar visual hashes. The score is a similarity signal, not proof they are duplicates. Compare the previews before taking action.";
            case SIMILAR_PRESENTATION -> "Presentation suggestion: slide text is substantially similar after normalization. Images, charts, formatting, and speaker notes are not compared. Review both decks before taking action.";
            case SIMILAR_DOCUMENT -> "Document suggestion: extracted text is substantially similar after normalization. Images, layout, tables, and formatting may differ. Review both documents before taking action.";
        });
        fileTable.setItems(row.files);
        keeperPicker.setItems(row.files);
        keeperPicker.getSelectionModel().clearSelection();
        fileTable.getSelectionModel().clearSelection();
        keeperDetails.setText("Choose the file you want to keep.");
        selectedDetails.setText("Choose a file in the list above to act on.");
        updateComparison();
    }

    private void updateComparison() {
        showFile(keeperPicker.getValue(), keeperDetails, keeperPreview, keeperFileIcon);
        showFile(fileTable.getSelectionModel().getSelectedItem(), selectedDetails, selectedPreview, selectedFileIcon);
        updateActionButtons();
    }

    private void showFile(FileEntry entry, Label details, ImageView imageView, Label fileIcon) {
        if (entry == null) {
            details.setText("No file selected");
            imageView.setImage(null);
            imageView.setVisible(false);
            imageView.setManaged(false);
            fileIcon.setVisible(false);
            fileIcon.setManaged(false);
            return;
        }
        FileRecord file = entry.record;
        details.setText(file.path() + "\n" + file.formattedSize());
        imageView.setImage(null);
        if (file.category() == com.vaultdupe.core.model.FileCategory.IMAGE) {
            imageView.setVisible(true);
            imageView.setManaged(true);
            fileIcon.setVisible(false);
            fileIcon.setManaged(false);
            Image image = new Image(file.path().toUri().toString(), 240, 130, true, true, true);
            if (!image.isError()) imageView.setImage(image);
        } else {
            imageView.setVisible(false);
            imageView.setManaged(false);
            fileIcon.setText(fileTypeCode(file.path()) + "\n" + file.category().name());
            fileIcon.setVisible(true);
            fileIcon.setManaged(true);
        }
    }

    private static Label fileTypeIcon() {
        Label icon = new Label();
        icon.getStyleClass().add("file-type-icon");
        icon.setAlignment(Pos.CENTER);
        icon.setMinSize(108, 76);
        icon.setPrefSize(108, 76);
        icon.setMaxSize(108, 76);
        icon.setWrapText(true);
        icon.setVisible(false);
        icon.setManaged(false);
        return icon;
    }

    private static String fileTypeCode(Path path) {
        Path name = path.getFileName();
        if (name == null) return "FILE";
        String value = name.toString();
        int dot = value.lastIndexOf('.');
        if (dot <= 0 || dot == value.length() - 1) return "FILE";
        return value.substring(dot + 1).toUpperCase(Locale.ROOT);
    }

    private void updateActionButtons() {
        ClusterRow cluster = clusterTable.getSelectionModel().getSelectedItem();
        FileEntry target = fileTable.getSelectionModel().getSelectedItem();
        FileEntry keeper = keeperPicker.getValue();
        boolean eligibleTarget = cluster != null && target != null && keeper != null && target != keeper
                && cluster.files.size() > 1 && activeSessionId > 0 && !scanRunning && !actionRunning;
        trashButton.setDisable(!eligibleTarget);
        hardLinkButton.setDisable(!eligibleTarget || cluster.cluster.matchType() != MatchType.EXACT_BINARY);
        scanButton.setDisable(scanRunning || actionRunning);
        demoButton.setDisable(scanRunning || actionRunning);
    }

    private void confirmReclaim(ReclaimAction action) {
        ClusterRow cluster = clusterTable.getSelectionModel().getSelectedItem();
        FileEntry target = fileTable.getSelectionModel().getSelectedItem();
        FileEntry keeper = keeperPicker.getValue();
        if (cluster == null || target == null || keeper == null) return;
        String explanation = action == ReclaimAction.TRASH
                ? "Move this item to the system Recycle Bin? You can restore it from there."
                : "Replace this exact duplicate with a hard link to the keeper? Its path remains, but its independent data copy is replaced.";
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION, "", ButtonType.CANCEL, ButtonType.OK);
        confirmation.setTitle("Confirm recovery action");
        confirmation.setHeaderText(action == ReclaimAction.TRASH
                ? "Move “" + target.record.path().getFileName() + "” to Recycle Bin?"
                : "Create a hard link for “" + target.record.path().getFileName() + "”?" );
        Label explanationLabel = new Label(explanation);
        explanationLabel.setWrapText(true);
        VBox actionDetails = new VBox(12,
                explanationLabel,
                actionFileDetails(action == ReclaimAction.TRASH ? "ITEM TO MOVE" : "DUPLICATE ITEM", target),
                actionFileDetails("COPY TO KEEP", keeper));
        confirmation.getDialogPane().setContent(actionDetails);
        confirmation.getDialogPane().setPrefWidth(560);
        confirmation.initOwner(getPrimaryStage());
        if (confirmation.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;

        actionRunning = true;
        updateActionButtons();
        statusLabel.setText("Applying " + action.name().toLowerCase(Locale.ROOT) + " action...");
        long sessionId = activeSessionId;
        CompletableFuture.supplyAsync(() -> {
            try { return engine.reclaim(sessionId, target.record, keeper.record, action); }
            catch (IOException ex) { throw new java.util.concurrent.CompletionException(ex); }
        }, actions).whenComplete((result, error) -> Platform.runLater(() -> {
            actionRunning = false;
            if (error != null) {
                statusLabel.setText("Recovery outcome not confirmed; verify the file before retrying");
                showError("Recovery action failed", rootMessage(error));
            } else {
                statusLabel.setText(action == ReclaimAction.TRASH
                        ? "Moved to Recycle Bin · " + formatBytes(result.reclaimedBytes())
                        : "Hard link created · " + formatBytes(result.reclaimedBytes()) + " estimated");
                if (action == ReclaimAction.TRASH) removeTrashedFile(cluster, target);
                else fileTable.refresh();
            }
            updateActionButtons();
        }));
    }

    private VBox actionFileDetails(String heading, FileEntry entry) {
        Label title = new Label(heading);
        title.getStyleClass().add("field-label");
        Label name = new Label(entry.record.path().getFileName().toString());
        name.getStyleClass().add("section-title");
        name.setWrapText(true);
        Label path = new Label(entry.record.path().toString());
        path.getStyleClass().add("muted-small");
        path.setWrapText(true);
        Label size = new Label(entry.record.formattedSize());
        size.getStyleClass().add("muted-small");
        return new VBox(3, title, name, path, size);
    }

    private void removeTrashedFile(ClusterRow cluster, FileEntry entry) {
        movedFromFolderBytes += entry.record.sizeBytes();
        scannedFolderBytes = Math.max(0, scannedFolderBytes - entry.record.sizeBytes());
        cluster.files.remove(entry);
        allFilesTable.getItems().removeIf(file -> file.path().equals(entry.record.path()));
        if (cluster.files.size() < 2) clusterRows.remove(cluster);
        else clusterTable.refresh();
        if (!clusterRows.isEmpty() && clusterTable.getSelectionModel().getSelectedItem() == null)
            clusterTable.getSelectionModel().select(0);
        if (clusterRows.isEmpty()) {
            fileTable.getItems().clear();
            keeperPicker.getItems().clear();
        }
        filesMetric.setText(Integer.toString(allFilesTable.getItems().size()));
        groupsMetric.setText(Integer.toString(clusterRows.size()));
        long currentWasted = clusterRows.stream().mapToLong(ClusterRow::wastedBytes).sum();
        spaceMetric.setText(formatBytes(currentWasted));
        updateTypeChart(allFilesTable.getItems());
        storageTreemap.showFiles(selectedRoot, allFilesTable.getItems());
        updateFolderSpace();
    }

    private void showHistory(Stage owner) {
        try {
            List<ScanSessionSummary> history = engine.recentScans(100);
            TableView<ScanSessionSummary> table = new TableView<>(FXCollections.observableArrayList(history));
            TableColumn<ScanSessionSummary, Number> id = historyNumberColumn("ID", item -> item.sessionId(), 55);
            TableColumn<ScanSessionSummary, String> state = historyStringColumn("State", ScanSessionSummary::state, 90);
            TableColumn<ScanSessionSummary, Number> files = historyNumberColumn("Files", ScanSessionSummary::filesScanned, 75);
            TableColumn<ScanSessionSummary, Number> groups = historyNumberColumn("Groups", ScanSessionSummary::duplicateGroups, 75);
            TableColumn<ScanSessionSummary, Number> potentialSpace = historyNumberColumn("Possible space*", ScanSessionSummary::estimatedWastedBytes, 140);
            potentialSpace.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
                @Override protected void updateItem(Number item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty || item == null ? null : formatBytes(item.longValue()));
                }
            });
            TableColumn<ScanSessionSummary, String> folder = historyStringColumn("Folder", ScanSessionSummary::rootPath, 420);
            TableColumn<ScanSessionSummary, String> started = historyStringColumn("Started", ScanSessionSummary::startedAt, 190);
            table.getColumns().setAll(List.of(id, state, files, groups, potentialSpace, folder, started));
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            javafx.scene.control.Dialog<Void> dialog = new javafx.scene.control.Dialog<>();
            dialog.initOwner(owner);
            dialog.setTitle("Scan history");
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            table.setPrefSize(960, 520);
            dialog.getDialogPane().setContent(table);
            dialog.showAndWait();
        } catch (IOException ex) { showError("Could not load scan history", ex.getMessage()); }
    }

    private static TableColumn<ScanSessionSummary, String> historyStringColumn(
            String title, java.util.function.Function<ScanSessionSummary, String> value, double width) {
        TableColumn<ScanSessionSummary, String> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new SimpleStringProperty(value.apply(row.getValue())));
        column.setPrefWidth(width);
        return column;
    }

    private static TableColumn<ScanSessionSummary, Number> historyNumberColumn(
            String title, java.util.function.ToLongFunction<ScanSessionSummary> value, double width) {
        TableColumn<ScanSessionSummary, Number> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new SimpleLongProperty(value.applyAsLong(row.getValue())));
        column.setPrefWidth(width);
        return column;
    }

    private void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message == null ? "Unknown error" : message, ButtonType.OK);
        alert.initOwner(getPrimaryStage());
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    private void showInformation(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        alert.initOwner(getPrimaryStage());
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        return current.getMessage() == null ? current.toString() : current.getMessage();
    }

    private static ImageView preview() {
        ImageView view = new ImageView();
        view.setFitWidth(240);
        view.setFitHeight(130);
        view.setPreserveRatio(true);
        return view;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        do { value /= 1024.0; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }

    @Override public void stop() throws Exception {
        if (engine != null) engine.close();
        if (actions != null) actions.shutdown();
        if (database != null) database.close();
        super.stop();
    }

    private static final class ClusterRow {
        final DuplicateCluster cluster;
        final ObservableList<FileEntry> files;
        ClusterRow(DuplicateCluster cluster) {
            this.cluster = cluster;
            this.files = FXCollections.observableArrayList(cluster.files().stream().map(FileEntry::new).toList());
        }
        String matchType() { return switch (cluster.matchType()) {
            case EXACT_BINARY -> "Identical files";
            case PERCEPTUAL_IMAGE -> "Similar images";
            case SIMILAR_PRESENTATION -> "Similar presentations";
            case SIMILAR_DOCUMENT -> "Similar documents";
        }; }
        String similarity() {
            if (cluster.matchType() == MatchType.EXACT_BINARY) return "SHA-256 same";
            String measure = switch (cluster.matchType()) {
                case PERCEPTUAL_IMAGE -> "image hash";
                case SIMILAR_PRESENTATION -> "slide text";
                case SIMILAR_DOCUMENT -> "text";
                case EXACT_BINARY -> "";
            };
            return String.format(Locale.ROOT, "%.1f%% %s", cluster.similarityScore(), measure);
        }
        long wastedBytes() {
            if (files.size() < 2) return 0;
            if (cluster.matchType() == MatchType.EXACT_BINARY)
                return files.get(0).record.sizeBytes() * (files.size() - 1L);
            long total = files.stream().mapToLong(file -> file.record.sizeBytes()).sum();
            long keeper = files.stream().mapToLong(file -> file.record.sizeBytes()).max().orElse(0);
            return total - keeper;
        }
    }

    private static final class FileEntry {
        final FileRecord record;
        FileEntry(FileRecord record) { this.record = record; }
        @Override public String toString() {
            return record.path().getFileName() + " — " + record.formattedSize();
        }
    }
}

