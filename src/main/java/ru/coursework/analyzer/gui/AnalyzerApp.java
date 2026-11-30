package ru.coursework.analyzer.gui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TableCell;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.coursework.analyzer.core.AnalysisResult;
import ru.coursework.analyzer.core.DictionaryEntry;
import ru.coursework.analyzer.core.DictionaryLoader;
import ru.coursework.analyzer.core.EntryStatistics;
import ru.coursework.analyzer.core.TextAnalyzer;
import ru.coursework.analyzer.core.TopicScore;
import ru.coursework.analyzer.io.CsvExporter;
import ru.coursework.analyzer.io.DocumentReader;

/** Native desktop workspace for document topic research. */
public final class AnalyzerApp extends Application {
    private static final Logger LOGGER = LogManager.getLogger(AnalyzerApp.class);
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "analyzer-background");
        thread.setDaemon(true);
        return thread;
    });
    private final ComboBox<String> encoding = new ComboBox<>();
    private final CheckBox stemming = new CheckBox("Поиск по _основам");
    private final CheckBox matchesOnly = new CheckBox("Только _совпадения");
    private final TextField search = new TextField();
    private final Label documentLabel = new Label("Документ не выбран");
    private final Label dictionaryLabel = new Label("Встроенный словарь");
    private final Label status = new Label();
    private final Label wordCount = new Label("—");
    private final Label conclusion = new Label("Выберите документ и запустите анализ.");
    private final ProgressIndicator progress = new ProgressIndicator();
    private final Button analyze = button("_Анализировать", "Запустить анализ документа");
    private final Button cancel = button("_Отменить", "Отменить текущую операцию");
    private final Button csv = button("Экспорт _CSV", "Сохранить все строки результата в CSV");
    private final Button png = button("Диаграмма _PNG", "Сохранить диаграмму в PNG");
    private final TableView<EntryStatistics> table = new TableView<>();
    private final ObservableList<EntryStatistics> backing = FXCollections.observableArrayList();
    private final FilteredList<EntryStatistics> filtered = new FilteredList<>(backing);
    private final BarChart<String, Number> chart = new ShareBarChart();
    private Stage stage;
    private VBox inputs;
    private Path document;
    private Path dictionary;
    private AnalysisResult result;
    private Task<?> activeTask;
    private boolean busy;
    private boolean closing;
    private boolean writing;

    /** Creates a JavaFX application with an isolated background executor. */
    public AnalyzerApp() { }

    /** Starts the JavaFX launcher. @param args command-line arguments */
    public static void main(String[] args) {
        launch(args);
    }

    /** Creates the primary application window. @param primaryStage application stage */
    @Override
    public void start(Stage primaryStage) {
        stage = primaryStage;
        BorderPane root = new BorderPane();
        root.getStyleClass().add("workspace");
        root.setTop(header());
        root.setLeft(sidebar());
        root.setCenter(resultsPane());
        root.setBottom(statusPane());
        Scene scene = new Scene(root, 1160, 820);
        var stylesheet = AnalyzerApp.class.getResource("/gui.css");
        if (stylesheet != null) {
            scene.getStylesheets().add(stylesheet.toExternalForm());
        }
        stage.setTitle("Анализатор тем текста");
        stage.setMinWidth(1000);
        stage.setMinHeight(720);
        stage.setScene(scene);
        stage.setOnCloseRequest(event -> {
            if (writing) {
                event.consume();
                status.setText("Дождитесь завершения экспорта, затем закройте окно.");
            } else {
                stopWork();
            }
        });
        wireActions();
        clearResult("Готово к работе. Выберите текстовый документ.");
        stage.show();
    }

    /** Creates the application heading. @return heading node */
    private Node header() {
        Label title = new Label("Анализатор тем текста");
        title.getStyleClass().add("app-title");
        Label subtitle = new Label("Исследование тематической лексики · локальная обработка документов");
        subtitle.getStyleClass().add("muted");
        VBox box = new VBox(5, title, subtitle);
        box.getStyleClass().add("header");
        return box;
    }

    /** Creates document and analysis controls. @return sidebar node */
    private Node sidebar() {
        Button chooseDocument = button("Выбрать _документ…", "Выбрать исходный текстовый документ");
        chooseDocument.setOnAction(event -> chooseDocument());
        Button chooseDictionary = button("Внешний _TSV…", "Выбрать дополнительный словарь TSV");
        chooseDictionary.setOnAction(event -> chooseDictionary());
        Button resetDictionary = button("_Встроенный словарь", "Убрать внешний словарь");
        resetDictionary.setOnAction(event -> {
            dictionary = null;
            dictionaryLabel.setText("Встроенный словарь");
            invalidate();
        });
        encoding.getItems().setAll("UTF-8", "windows-1251");
        encoding.getSelectionModel().selectFirst();
        encoding.setMaxWidth(Double.MAX_VALUE);
        encoding.setAccessibleText("Кодировка исходного документа");
        Label encodingLabel = labelFor("_Кодировка TXT", encoding);
        stemming.setMnemonicParsing(true);
        stemming.setAccessibleText("Поиск русских словоформ по основам Snowball");
        stemming.setTooltip(new Tooltip("Русский Snowball: шифрование, шифрования, шифрованием учитываются вместе. Не полная лемматизация; синонимы добавляются в словарь."));
        documentLabel.setWrapText(true);
        dictionaryLabel.setWrapText(true);
        documentLabel.getStyleClass().add("path-label");
        dictionaryLabel.getStyleClass().add("path-label");
        Label hint = new Label("Внешний TSV дополняет встроенный словарь. Кодировка применяется только к TXT; DOC и DOCX читаются автоматически. Словарь — UTF-8.");
        hint.setWrapText(true);
        hint.getStyleClass().add("muted");
        inputs = new VBox(12, sectionTitle("ИСТОЧНИК"), chooseDocument, documentLabel,
                encodingLabel, encoding, sectionTitle("СЛОВАРЬ"), chooseDictionary,
                dictionaryLabel, resetDictionary, hint, sectionTitle("ПАРАМЕТРЫ"), stemming);
        for (Node child : inputs.getChildren()) {
            if (child instanceof Button button) {
                button.setMaxWidth(Double.MAX_VALUE);
            }
        }
        analyze.setMaxWidth(Double.MAX_VALUE);
        analyze.getStyleClass().add("primary");
        cancel.setMaxWidth(Double.MAX_VALUE);
        VBox box = new VBox(16, inputs, analyze, cancel);
        box.setPadding(new Insets(22));
        box.setPrefWidth(290);
        box.setMinWidth(265);
        box.getStyleClass().add("sidebar");
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        scroll.setPrefWidth(290);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    /** Creates the summary, chart and sortable full dictionary table. @return result workspace */
    private Node resultsPane() {
        Label countCaption = new Label("СЛОВ В ДОКУМЕНТЕ");
        countCaption.getStyleClass().add("eyebrow");
        wordCount.getStyleClass().add("word-count");
        wordCount.setAccessibleText("Количество слов в документе");
        conclusion.setWrapText(true);
        conclusion.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        conclusion.getStyleClass().add("conclusion");
        VBox summary = new VBox(7, countCaption, wordCount, conclusion);
        summary.getStyleClass().add("surface");
        chart.setTitle("Доля слов, покрытых каждой темой, %");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(420);
        chart.setMinHeight(420);
        chart.setMaxHeight(420);
        chart.setVerticalGridLinesVisible(false);
        chart.setHorizontalZeroLineVisible(false);
        NumberAxis percentageAxis = (NumberAxis) chart.getYAxis();
        percentageAxis.setMinorTickVisible(false);
        percentageAxis.setMinorTickCount(1);
        chart.setAccessibleText("Диаграмма долей тематической лексики от 0 до 100 процентов. Числа над столбцами — доли; точки отмечают ненулевые значения, размер точек не отражает долю. Значения также приведены в итоговом сообщении.");
        chart.getXAxis().setLabel("Тема");
        chart.getXAxis().setTickLabelRotation(-25);
        chart.getYAxis().setLabel("Доля, %");
        chart.getStyleClass().add("surface");
        configureTable();
        search.setPromptText("Выражение или тема");
        search.setAccessibleText("Поиск по выражению и теме");
        HBox.setHgrow(search, Priority.ALWAYS);
        matchesOnly.setMnemonicParsing(true);
        HBox filters = new HBox(12, labelFor("_Поиск", search), search, matchesOnly);
        filters.getStyleClass().add("filter-bar");
        HBox exports = new HBox(10, csv, png);
        Label tableTitle = new Label("Словарные выражения");
        tableTitle.getStyleClass().add("section-title");
        Label chartHint = new Label("Точка отмечает ненулевую долю; её размер не отражает процент. Шкала столбцов: 0–100%.");
        chartHint.getStyleClass().add("muted");
        chartHint.setWrapText(true);
        VBox box = new VBox(12, summary, chart, chartHint, tableTitle, filters, table, exports);
        box.setPadding(new Insets(20));
        box.setMinHeight(970);
        VBox.setVgrow(table, Priority.ALWAYS);
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    /** Configures typed cell values and sortable numeric columns. */
    private void configureTable() {
        TableColumn<EntryStatistics, String> topic = new TableColumn<>("Тема");
        topic.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().topic().displayName()));
        topic.setPrefWidth(150);
        TableColumn<EntryStatistics, String> expression = new TableColumn<>("Выражение");
        expression.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().expression()));
        expression.setPrefWidth(230);
        TableColumn<EntryStatistics, Integer> count = new TableColumn<>("Количество");
        count.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().count()));
        count.setPrefWidth(105);
        TableColumn<EntryStatistics, Double> frequency = new TableColumn<>("Частота, %");
        frequency.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().frequency()));
        frequency.setCellFactory(column -> new TableCell<>() {
            /** Shows readable percentages while retaining numeric column sorting. */
            @Override
            protected void updateItem(Double value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty || value == null ? null : String.format(Locale.forLanguageTag("ru"), "%.2f", value));
            }
        });
        frequency.setPrefWidth(115);
        table.getColumns().add(topic);
        table.getColumns().add(expression);
        table.getColumns().add(count);
        table.getColumns().add(frequency);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("Нет строк для отображения"));
        table.setAccessibleText("Статистика всех словарных выражений. Заголовки столбцов позволяют сортировать строки.");
        table.setMinHeight(140);
        SortedList<EntryStatistics> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
    }

    /** Creates a persistent operation status area. @return status node */
    private Node statusPane() {
        progress.setPrefSize(22, 22);
        progress.setMaxSize(22, 22);
        progress.setAccessibleText("Операция выполняется");
        status.setWrapText(true);
        status.setAccessibleText("Состояние приложения");
        HBox box = new HBox(12, progress, status);
        box.getStyleClass().add("status-bar");
        return box;
    }

    /** Registers event handlers and stale-result invalidation. */
    private void wireActions() {
        analyze.setOnAction(event -> analyzeDocument());
        analyze.setDefaultButton(true);
        cancel.setOnAction(event -> cancelOperation());
        csv.setOnAction(event -> export(false));
        png.setOnAction(event -> export(true));
        encoding.valueProperty().addListener((observable, oldValue, newValue) -> invalidate());
        stemming.selectedProperty().addListener((observable, oldValue, newValue) -> invalidate());
        matchesOnly.selectedProperty().addListener((observable, oldValue, newValue) -> filterRows());
        search.textProperty().addListener((observable, oldValue, newValue) -> filterRows());
    }

    /** Selects a document without reading its content on the FX thread. */
    private void chooseDocument() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Выберите текстовый документ");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Документы TXT, DOC, DOCX", "*.txt", "*.doc", "*.docx", "*.TXT", "*.DOC", "*.DOCX"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Все файлы", "*.*"));
        var file = chooser.showOpenDialog(stage);
        if (file != null) {
            document = file.toPath().toAbsolutePath().normalize();
            documentLabel.setText(document.getFileName().toString());
            documentLabel.setTooltip(new Tooltip(document.toString()));
            invalidate();
        }
    }

    /** Selects an optional external dictionary. */
    private void chooseDictionary() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Выберите дополнительный словарь UTF-8");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Словарь TSV", "*.tsv"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Все файлы", "*.*"));
        var file = chooser.showOpenDialog(stage);
        if (file != null) {
            dictionary = file.toPath().toAbsolutePath().normalize();
            dictionaryLabel.setText(dictionary.getFileName().toString());
            dictionaryLabel.setTooltip(new Tooltip(dictionary.toString()));
            invalidate();
        }
    }

    /** Captures immutable options and performs all source I/O and analysis in a worker. */
    private void analyzeDocument() {
        if (busy || document == null) {
            return;
        }
        InputSnapshot snapshot = new InputSnapshot(document, dictionary,
                "UTF-8".equals(encoding.getValue()) ? StandardCharsets.UTF_8 : Charset.forName("windows-1251"),
                stemming.isSelected());
        clearResult("Анализ выполняется…");
        Task<AnalysisResult> task = new Task<>() {
            /** Reads sources and computes the snapshot result. @return analysis result @throws IOException if input cannot be read */
            @Override
            protected AnalysisResult call() throws IOException {
                DocumentReader reader = new DocumentReader();
                String text = snapshot.document().getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt")
                        ? reader.read(snapshot.document(), snapshot.charset()) : reader.read(snapshot.document());
                checkCancelled();
                DictionaryLoader loader = new DictionaryLoader();
                List<DictionaryEntry> entries = loader.loadBuiltIn();
                if (snapshot.dictionary() != null) {
                    entries = loader.merge(entries, loader.load(snapshot.dictionary()));
                }
                checkCancelled();
                AnalysisResult analysis = new TextAnalyzer().analyze(text, List.copyOf(entries), snapshot.stemming());
                checkCancelled();
                return analysis;
            }

            /** Stops processing between worker phases when cancellation is requested. */
            private void checkCancelled() {
                if (isCancelled() || Thread.currentThread().isInterrupted()) {
                    throw new CancellationException();
                }
            }
        };
        task.setOnSucceeded(event -> {
            if (!closing) {
                finishOperation();
                displayResult(task.getValue());
            }
        });
        task.setOnFailed(event -> operationFailed(task.getException(), "Не удалось выполнить анализ. Проверьте файл, кодировку и формат словаря TSV."));
        task.setOnCancelled(event -> operationCancelled());
        beginOperation(task, "Чтение документа и анализ…");
    }

    /** Presents a completed result and retains every dictionary row. @param analysis completed result */
    private void displayResult(AnalysisResult analysis) {
        result = analysis;
        wordCount.setText(String.format(Locale.forLanguageTag("ru"), "%,d", analysis.totalWords()));
        StringBuilder summary = new StringBuilder(analysis.conclusion()).append("\n");
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (TopicScore score : analysis.scores()) {
            series.getData().add(new XYChart.Data<>(score.topic().displayName(), score.percentage()));
            summary.append(String.format(Locale.forLanguageTag("ru"), "%s: %.2f%%.  ", score.topic().displayName(), score.percentage()));
        }
        conclusion.setText(summary.toString());
        conclusion.setTooltip(new Tooltip(summary.toString()));
        chart.getData().setAll(List.of(series));
        backing.setAll(analysis.entries());
        filterRows();
        status.setText(analysis.totalWords() == 0
                ? "Документ не содержит распознанных слов. Показана нулевая статистика."
                : "Анализ завершён. CSV экспортирует все строки, независимо от фильтров.");
        updateControls();
    }

    /** Applies view-only filters without changing the retained export result. */
    private void filterRows() {
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        filtered.setPredicate(entry -> (!matchesOnly.isSelected() || entry.count() > 0)
                && (query.isEmpty() || entry.expression().toLowerCase(Locale.ROOT).contains(query)
                || entry.topic().displayName().toLowerCase(Locale.ROOT).contains(query)));
    }

    /** Clears invalid statistics after source or analysis-option changes. */
    private void invalidate() {
        clearResult("Параметры изменены. Запустите анализ, чтобы получить актуальный результат.");
    }

    /** Removes stale result data and refreshes action availability. @param message status explanation */
    private void clearResult(String message) {
        result = null;
        wordCount.setText("—");
        conclusion.setText("Выберите документ и запустите анализ.");
        backing.clear();
        chart.getData().clear();
        status.setText(message);
        updateControls();
    }

    /** Chooses an export destination, confirms replacement, and starts asynchronous output. @param image whether to export PNG instead of CSV */
    private void export(boolean image) {
        if (busy || result == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        String extension = image ? ".png" : ".csv";
        chooser.setTitle(image ? "Сохранить диаграмму" : "Сохранить статистику");
        chooser.setInitialFileName("topic-analysis" + extension);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(image ? "Изображение PNG" : "Таблица CSV", "*" + extension));
        var selected = chooser.showSaveDialog(stage);
        if (selected == null) {
            return;
        }
        Path target = selected.toPath().toAbsolutePath().normalize();
        if (!target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(extension)) {
            target = target.resolveSibling(target.getFileName() + extension);
        }
        // All filesystem inspection, including real-path comparisons, runs on the worker.
        prepareExport(target, image);
    }

    /** Validates export paths in the background before any overwrite decision. @param target output path @param image PNG mode */
    private void prepareExport(Path target, boolean image) {
        InputSnapshot snapshot = new InputSnapshot(document, dictionary, StandardCharsets.UTF_8, false);
        Task<Boolean> validation = new Task<>() {
            /** Checks protected paths and existence. @return whether output exists @throws IOException when validation fails */
            @Override
            protected Boolean call() throws IOException {
                validateDestination(target, snapshot);
                return Files.exists(target);
            }
        };
        validation.setOnSucceeded(event -> {
            finishOperation();
            if (closing) {
                return;
            }
            if (validation.getValue()) {
                Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                        "Файл «" + target.getFileName() + "» уже существует. Заменить его?", ButtonType.YES, ButtonType.NO);
                confirmation.initOwner(stage);
                confirmation.setTitle("Подтверждение замены");
                confirmation.setHeaderText("Заменить существующий файл?");
                confirmation.getDialogPane().lookupButton(ButtonType.NO).requestFocus();
                if (confirmation.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                    status.setText("Экспорт отменён. Существующий файл не изменён.");
                    return;
                }
            }
            writeExport(target, image, snapshot, validation.getValue());
        });
        validation.setOnFailed(event -> operationFailed(validation.getException(),
                "Нельзя сохранить файл. Не выбирайте исходный документ или словарь; проверьте доступ к папке."));
        validation.setOnCancelled(event -> operationCancelled());
        beginOperation(validation, "Проверка пути экспорта…");
    }

    /** Captures chart pixels on the FX thread and writes output on the worker.
     * @param target output path @param image PNG mode @param sources protected source paths
     * @param replace whether replacing an existing destination was confirmed
     */
    private void writeExport(Path target, boolean image, InputSnapshot sources, boolean replace) {
        AnalysisResult exportResult = result;
        WritableImage pixels;
        try {
            pixels = image ? chart.snapshot(null, null) : null;
        } catch (RuntimeException exception) {
            operationFailed(exception, "Не удалось получить изображение диаграммы. Повторите экспорт.");
            return;
        }
        Task<Void> writing = new Task<>() {
            /** Validates once more and performs output. @return no value @throws IOException when writing fails */
            @Override
            protected Void call() throws IOException {
                validateDestination(target, sources);
                if (image) {
                    BufferedImage buffered = SwingFXUtils.fromFXImage(pixels, null);
                    Path temporary = Files.createTempFile(target.getParent(), ".analyzer-chart-", ".tmp");
                    try {
                        if (!ImageIO.write(buffered, "png", temporary.toFile())) {
                            throw new IOException("PNG encoder unavailable");
                        }
                        validateDestination(target, sources);
                        if (replace) {
                            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                        } else {
                            Files.move(temporary, target);
                        }
                    } finally {
                        Files.deleteIfExists(temporary);
                    }
                } else {
                    new CsvExporter().write(exportResult, target, replace);
                }
                return null;
            }
        };
        writing.setOnSucceeded(event -> {
            finishOperation();
            if (!closing) {
                status.setText("Экспорт завершён: " + target.getFileName());
            }
        });
        writing.setOnFailed(event -> operationFailed(writing.getException(),
                "Не удалось сохранить файл. Проверьте права доступа и свободное место. Файл мог быть записан частично."));
        // Output is intentionally non-cancellable: a cancellation cannot undo a filesystem write.
        this.writing = true;
        beginOperation(writing, "Сохранение файла… Дождитесь завершения записи.");
        cancel.setDisable(true);
    }

    /** Rejects normalized, symbolic-link and hard-link aliases of source files. @param target output file @param sources selected input files @throws IOException if a protected source would be overwritten */
    private static void validateDestination(Path target, InputSnapshot sources) throws IOException {
        if (sameFile(target, sources.document()) || sameFile(target, sources.dictionary())) {
            throw new IOException("Export destination is a protected source");
        }
    }

    /** Compares paths using real filesystem identity wherever available. @param target output path @param source protected input path @return whether both denote the same file @throws IOException on filesystem identity errors */
    private static boolean sameFile(Path target, Path source) throws IOException {
        if (source == null) {
            return false;
        }
        Path normalizedTarget = target.toAbsolutePath().normalize();
        Path normalizedSource = source.toAbsolutePath().normalize();
        if (normalizedTarget.equals(normalizedSource)) {
            return true;
        }
        if (Files.exists(normalizedTarget) && Files.exists(normalizedSource)) {
            return normalizedTarget.toRealPath().equals(normalizedSource.toRealPath())
                    || Files.isSameFile(normalizedTarget, normalizedSource);
        }
        return false;
    }

    /** Submits one worker operation and locks mutable inputs. @param task worker operation @param message loading status */
    private void beginOperation(Task<?> task, String message) {
        activeTask = task;
        busy = true;
        status.setText(message);
        updateControls();
        executor.execute(task);
    }

    /** Restores controls after a terminal worker event. */
    private void finishOperation() {
        writing = false;
        activeTask = null;
        busy = false;
        updateControls();
    }

    /** Requests cooperative task cancellation. */
    private void cancelOperation() {
        if (activeTask != null) {
            activeTask.cancel(true);
        }
    }

    /** Presents cancellation without implying a successful analysis. */
    private void operationCancelled() {
        if (!closing) {
            finishOperation();
            status.setText("Операция отменена. Результат анализа не изменён.");
        }
    }

    /** Logs only exception type and presents a content-free actionable message. @param error worker failure @param message user-facing recovery advice */
    private void operationFailed(Throwable error, String message) {
        LOGGER.warn("GUI operation failed ({})", error == null ? "unknown" : error.getClass().getSimpleName());
        if (closing) {
            return;
        }
        finishOperation();
        String detail = error instanceof IOException || error instanceof IllegalArgumentException
                ? error.getMessage() : null;
        String explanation = message + (detail == null || detail.isBlank() ? "" : "\n" + detail);
        status.setText("Ошибка. " + explanation);
        Alert alert = new Alert(Alert.AlertType.ERROR, explanation, ButtonType.OK);
        alert.initOwner(stage);
        alert.setTitle("Ошибка операции");
        alert.setHeaderText("Операция не завершена");
        alert.showAndWait();
    }

    /** Keeps operation controls consistent with current application state. */
    private void updateControls() {
        if (inputs != null) {
            inputs.setDisable(busy);
        }
        analyze.setDisable(busy || document == null);
        cancel.setDisable(!busy);
        csv.setDisable(busy || result == null);
        png.setDisable(busy || result == null);
        progress.setVisible(busy);
        progress.setManaged(busy);
    }

    /** Creates a labelled mnemonic-enabled button. @param text visible text @param accessible accessible name @return configured button */
    private static Button button(String text, String accessible) {
        Button button = new Button(text);
        button.setMnemonicParsing(true);
        button.setAccessibleText(accessible);
        return button;
    }

    /** Associates a mnemonic label with its control. @param text visible label @param control labelled control @return configured label */
    private static Label labelFor(String text, Node control) {
        Label label = new Label(text);
        label.setMnemonicParsing(true);
        label.setLabelFor(control);
        return label;
    }

    /** Creates a sidebar section caption. @param text section name @return styled caption */
    private static Label sectionTitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("eyebrow");
        return label;
    }

    /** Cancels pending processing and shuts down the daemon worker on window close. */
    private void stopWork() {
        closing = true;
        if (activeTask != null) {
            activeTask.cancel(true);
        }
        executor.shutdownNow();
    }

    /** Releases background resources when the application terminates. */
    @Override
    public void stop() {
        stopWork();
    }

    /** Immutable selection and option values passed to the background worker. */
    private record InputSnapshot(Path document, Path dictionary, Charset charset, boolean stemming) { }
}
