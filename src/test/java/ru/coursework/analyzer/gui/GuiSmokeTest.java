package ru.coursework.analyzer.gui;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import ru.coursework.analyzer.core.AnalysisResult;
import ru.coursework.analyzer.core.DictionaryLoader;
import ru.coursework.analyzer.core.EntryStatistics;
import ru.coursework.analyzer.core.Topic;

import static org.junit.jupiter.api.Assertions.*;

/** Opt-in smoke checks using the real native JavaFX toolkit, not a headless mock. */
@EnabledIfSystemProperty(named = "guiSmoke", matches = "true")
class GuiSmokeTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Path ARTIFACTS = Path.of("build", "gui-smoke").toAbsolutePath();
    private AnalyzerApp app;
    private Stage stage;
    private Timeline dialogCloser;

    @TempDir
    Path temporary;

    /** Tiny nonzero shares remain legible without inflating the chart's numeric values. */
    @Test
    void smallChartSharesHaveVisibleLabels() throws Exception {
        fx(() -> {
            var chart = field("chart", javafx.scene.chart.BarChart.class);
            var series = new javafx.scene.chart.XYChart.Series<String, Number>();
            series.getData().add(new javafx.scene.chart.XYChart.Data<>("Медицина", 0.1));
            series.getData().add(new javafx.scene.chart.XYChart.Data<>("История", 0));
            series.getData().add(new javafx.scene.chart.XYChart.Data<>("Криптография", 100));
            series.getData().add(new javafx.scene.chart.XYChart.Data<>("Финансы", 0.001));
            chart.getData().setAll(List.of(series));
            chart.applyCss();
            chart.layout();
            var labels = chart.lookupAll(".share-value").stream()
                    .map(node -> ((javafx.scene.text.Text) node).getText()).toList();
            assertTrue(labels.contains("0,10%"), labels.toString());
            assertTrue(labels.contains("0%"), labels.toString());
            assertTrue(labels.contains("100,00%"), labels.toString());
            assertTrue(labels.contains("<0,01%"), labels.toString());
            assertEquals(0.1, series.getData().getFirst().getYValue().doubleValue());
            var markers = chart.lookupAll(".share-marker");
            assertEquals(3, markers.stream().filter(javafx.scene.Node::isVisible).count());
            assertEquals(100, ((javafx.scene.chart.NumberAxis) chart.getYAxis()).getUpperBound());
            return null;
        });
        screenshot("small-shares-1160x820.png", 1160, 820, true);
    }

    /** Starts JavaFX once for this test class and keeps it alive between stages. */
    @BeforeAll
    static void startToolkit() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            ready.countDown();
        });
        assertTrue(ready.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS), "JavaFX startup timed out");
        Files.createDirectories(ARTIFACTS);
    }

    /** Constructs both application controls and the native stage on the FX thread. */
    @BeforeEach
    void openWorkspace() throws Exception {
        fx(() -> {
            app = new AnalyzerApp();
            stage = new Stage();
            app.start(stage);
            return null;
        });
    }

    /** Stops workers and closes all owned windows even after a failed assertion. */
    @AfterEach
    void closeWorkspace() throws Exception {
        fx(() -> {
            if (dialogCloser != null) {
                dialogCloser.stop();
            }
            if (app != null) {
                app.stop();
            }
            for (Window window : List.copyOf(Window.getWindows())) {
                if (window == stage || window instanceof Stage child && child.getOwner() == stage) {
                    window.hide();
                }
            }
            return null;
        });
    }

    /** Checks medicine analysis, view-only filtering, real screenshots, exports and invalidation. */
    @Test
    void medicineWorkspaceAndExports() throws Exception {
        fx(() -> {
            assertNull(field("result", AnalysisResult.class));
            assertTrue(field("analyze", Button.class).isDisabled());
            assertTrue(field("csv", Button.class).isDisabled());
            return null;
        });
        screenshot("empty-1160x820.png", 1160, 820, true);
        Path medicine = Path.of("examples", "medicine.txt").toAbsolutePath();
        assertTrue(Files.isRegularFile(medicine), "Run the test from the project directory");
        analyze(medicine);
        AnalysisResult result = awaitResult();
        assertTrue(result.totalWords() > 0);
        assertEquals(List.of(Topic.MEDICINE), result.winners());
        assertEquals(new DictionaryLoader().loadBuiltIn().size(), result.entries().size());
        fx(() -> {
            assertEquals(result.entries(), rows());
            assertTrue(rows().stream().anyMatch(entry -> entry.count() == 0));
            return null;
        });
        screenshot("medicine-1160x820.png", 1160, 820, true);
        screenshot("medicine-1000x720.png", 1000, 720, false);
        fx(() -> {
            javafx.scene.chart.BarChart<?, ?> chart = field("chart", javafx.scene.chart.BarChart.class);
            assertTrue(chart.getHeight() >= 420, "Chart must not collapse in a small window");
            javafx.scene.chart.NumberAxis axis = (javafx.scene.chart.NumberAxis) chart.getYAxis();
            assertFalse(axis.isMinorTickVisible());
            assertEquals(20.0, axis.getTickUnit());
            return null;
        });
        fx(() -> {
            field("matchesOnly", CheckBox.class).setSelected(true);
            field("search", TextField.class).setText("__no_dictionary_expression__");
            assertTrue(rows().isEmpty());
            assertSame(result, field("result", AnalysisResult.class));
            return null;
        });

        // New destinations avoid native overwrite-confirmation dialogs on repeated runs.
        Path exportDirectory = Files.createTempDirectory(ARTIFACTS, "exports-");
        Path csv = exportDirectory.resolve("medicine.csv");
        export(csv, false);
        String report = Files.readString(csv, StandardCharsets.UTF_8);
        assertTrue(report.startsWith("\ufeff"), "CSV must have its UTF-8 BOM");
        assertEquals(result.entries().size(), report.lines()
                .filter(line -> line.startsWith("\"Выражение\";")).count());
        assertTrue(report.contains("\"Победитель\";\"" + Topic.MEDICINE.displayName() + "\""));
        Path png = exportDirectory.resolve("medicine-chart.png");
        export(png, true);
        assertPng(png);
        Files.copy(csv, ARTIFACTS.resolve("medicine.csv"), StandardCopyOption.REPLACE_EXISTING);
        Files.copy(png, ARTIFACTS.resolve("medicine-chart.png"), StandardCopyOption.REPLACE_EXISTING);

        fx(() -> {
            assertSame(result, field("result", AnalysisResult.class));
            field("search", TextField.class).clear();
            field("matchesOnly", CheckBox.class).setSelected(false);
            assertEquals(result.entries(), rows());
            field("stemming", CheckBox.class).setSelected(true);
            assertNull(field("result", AnalysisResult.class));
            assertTrue(rows().isEmpty());
            assertTrue(field("csv", Button.class).isDisabled());
            assertTrue(field("png", Button.class).isDisabled());
            assertEquals("—", field("wordCount", Label.class).getText());
            return null;
        });
    }

    /** The actual GUI option reaches Snowball and aggregates inflected forms. */
    @Test
    void russianWordFormsAreCombined() throws Exception {
        Path document = Files.writeString(temporary.resolve("forms.txt"),
                "Шифрование шифрования шифрованием шифровании.", StandardCharsets.UTF_8);
        fx(() -> {
            field("stemming", CheckBox.class).setSelected(true);
            return null;
        });
        analyze(document);
        AnalysisResult result = awaitResult();
        assertEquals(4, result.totalWords());
        assertEquals(List.of(Topic.CRYPTOGRAPHY), result.winners());
        assertEquals(4, result.entries().stream().filter(entry -> entry.expression().equals("шифрование"))
                .findFirst().orElseThrow().count());
    }

    /** Ensures an empty file produces zero statistics rather than stale medicine data. */
    @Test
    void emptyDocumentHasZeroStatistics() throws Exception {
        Path empty = Files.writeString(temporary.resolve("empty.txt"), "", StandardCharsets.UTF_8);
        analyze(empty);
        AnalysisResult result = awaitResult();
        assertEquals(0, result.totalWords());
        assertTrue(result.winners().isEmpty());
        assertTrue(result.entries().stream().allMatch(entry -> entry.count() == 0));
        fx(() -> {
            assertEquals(result.entries(), rows());
            assertTrue(field("status", Label.class).getText().contains("не содержит"));
            return null;
        });
    }

    /** Keeps nonempty unrelated text distinct from both empty text and a winning topic. */
    @Test
    void unknownDocumentHasNoWinner() throws Exception {
        Path unknown = Files.writeString(temporary.resolve("unknown.txt"),
                "квазибублик шмякозавр фырфыр", StandardCharsets.UTF_8);
        analyze(unknown);
        AnalysisResult result = awaitResult();
        assertTrue(result.totalWords() > 0);
        assertTrue(result.winners().isEmpty());
        assertEquals("Тематика не определена", result.conclusion());
        assertTrue(result.entries().stream().allMatch(entry -> entry.count() == 0));
        fx(() -> {
            assertEquals(result.entries(), rows());
            assertFalse(field("csv", Button.class).isDisabled());
            return null;
        });
    }

    /** Exercises the close-request guard directly while export writing is marked active. */
    @Test
    void closeRequestIsRejectedWhileWriting() throws Exception {
        fx(() -> {
            Field writing = AnalyzerApp.class.getDeclaredField("writing");
            writing.setAccessible(true);
            writing.setBoolean(app, true);
            try {
                stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
                assertTrue(stage.isShowing());
                assertFalse(field("closing", Boolean.class));
                assertTrue(field("status", Label.class).getText().contains("Дождитесь"));
            } finally {
                writing.setBoolean(app, false);
            }
            stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
            assertTrue(field("closing", Boolean.class));
            stage.hide();
            return null;
        });
    }

    /** Rejects malformed external TSV, records the recoverable state and successfully retries. */
    @Test
    void malformedDictionaryReportsRecoverableError() throws Exception {
        Path malformed = Files.writeString(temporary.resolve("malformed.tsv"),
                "not-a-valid-tsv-row", StandardCharsets.UTF_8);
        AtomicBoolean observedDialog = dismissErrorDialogs();
        fx(() -> {
            Field dictionary = AnalyzerApp.class.getDeclaredField("dictionary");
            dictionary.setAccessible(true);
            dictionary.set(app, malformed);
            return null;
        });
        analyze(Path.of("examples", "medicine.txt").toAbsolutePath());
        await("malformed TSV error", () -> observedDialog.get() && !field("busy", Boolean.class));
        fx(() -> {
            assertNull(field("result", AnalysisResult.class));
            assertTrue(field("status", Label.class).getText().startsWith("Ошибка."));
            assertFalse(field("analyze", Button.class).isDisabled());
            return null;
        });
        screenshot("malformed-tsv-recoverable-1160x820.png", 1160, 820, true);
        fx(() -> {
            Field dictionary = AnalyzerApp.class.getDeclaredField("dictionary");
            dictionary.setAccessible(true);
            dictionary.set(app, null);
            return null;
        });
        analyze(Path.of("examples", "medicine.txt").toAbsolutePath());
        assertEquals(List.of(Topic.MEDICINE), awaitResult().winners());
    }

    /** Cancels queued analysis deterministically before its worker can finish. */
    @Test
    void cancellationRestoresControls() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch occupied = new CountDownLatch(1);
        ExecutorService executor = fx(() -> field("executor", ExecutorService.class));
        executor.submit(() -> {
            occupied.countDown();
            try {
                if (!release.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Cancellation test worker barrier timed out");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            assertTrue(occupied.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS));
            analyze(Path.of("examples", "medicine.txt").toAbsolutePath());
            fx(() -> {
                assertTrue(field("busy", Boolean.class));
                assertFalse(field("cancel", Button.class).isDisabled());
                field("cancel", Button.class).fire();
                return null;
            });
            await("cancelled operation", () -> !field("busy", Boolean.class)
                    && field("status", Label.class).getText().contains("отменена"));
            fx(() -> {
                assertNull(field("result", AnalysisResult.class));
                assertFalse(field("analyze", Button.class).isDisabled());
                assertTrue(field("cancel", Button.class).isDisabled());
                return null;
            });
        } finally {
            release.countDown();
        }
    }

    /** Exercises missing-input failure and automatically dismisses its native modal alert. */
    @Test
    void missingDocumentReportsRecoverableError() throws Exception {
        AtomicBoolean observedDialog = dismissErrorDialogs();
        analyze(temporary.resolve("does-not-exist.txt"));
        await("missing-file error dialog", () -> observedDialog.get()
                && !field("busy", Boolean.class));
        fx(() -> {
            assertNull(field("result", AnalysisResult.class));
            assertTrue(field("status", Label.class).getText().startsWith("Ошибка."));
            assertFalse(field("analyze", Button.class).isDisabled());
            assertTrue(field("csv", Button.class).isDisabled());
            return null;
        });
    }

    /** Installs an FX timer that observes and dismisses only this workspace's error alerts. */
    private AtomicBoolean dismissErrorDialogs() throws Exception {
        AtomicBoolean observedDialog = new AtomicBoolean();
        fx(() -> {
            dialogCloser = new Timeline(new KeyFrame(javafx.util.Duration.millis(50), event -> {
                for (Window window : List.copyOf(Window.getWindows())) {
                    if (window instanceof Stage dialog && dialog.getOwner() == stage
                            && "Ошибка операции".equals(dialog.getTitle())) {
                        observedDialog.set(true);
                        dialog.hide();
                    }
                }
            }));
            dialogCloser.setCycleCount(Timeline.INDEFINITE);
            dialogCloser.play();
            return null;
        });
        return observedDialog;
    }

    /** Selects a source and invokes the real private analysis action on the FX thread. */
    private void analyze(Path source) throws Exception {
        fx(() -> {
            Field document = AnalyzerApp.class.getDeclaredField("document");
            document.setAccessible(true);
            document.set(app, source);
            field("documentLabel", Label.class).setText(source.getFileName().toString());
            invoke("invalidate", new Class<?>[0]);
            invoke("analyzeDocument", new Class<?>[0]);
            return null;
        });
    }

    /** Waits for a successful terminal analysis state without blocking the FX event loop. */
    private AnalysisResult awaitResult() throws Exception {
        await("analysis result", () -> !field("busy", Boolean.class)
                && field("result", AnalysisResult.class) != null);
        return fx(() -> field("result", AnalysisResult.class));
    }

    /** Invokes the production validation/write chain and waits for its final success status. */
    private void export(Path target, boolean image) throws Exception {
        assertFalse(Files.exists(target));
        fx(() -> {
            invoke("prepareExport", new Class<?>[] {Path.class, boolean.class}, target, image);
            return null;
        });
        await("export " + target.getFileName(), () -> !field("busy", Boolean.class)
                && field("status", Label.class).getText().equals("Экспорт завершён: " + target.getFileName()));
        assertTrue(Files.isRegularFile(target));
        assertTrue(Files.size(target) > 0);
    }

    /** Waits for native content resize, lays out that content and verifies saved scene pixels. */
    private void screenshot(String name, int width, int height, boolean contentSize) throws Exception {
        double[] expectedScene = fx(() -> {
            double decorationWidth = stage.getWidth() - stage.getScene().getWidth();
            double decorationHeight = stage.getHeight() - stage.getScene().getHeight();
            stage.setWidth(width + (contentSize ? decorationWidth : 0));
            stage.setHeight(height + (contentSize ? decorationHeight : 0));
            return new double[] {width - (contentSize ? 0 : decorationWidth),
                    height - (contentSize ? 0 : decorationHeight)};
        });
        await("window resize", () -> Math.abs((contentSize ? stage.getScene().getWidth() : stage.getWidth()) - width) <= 1
                && Math.abs((contentSize ? stage.getScene().getHeight() : stage.getHeight()) - height) <= 1);
        // Stage dimensions can change before the native resize reaches its Scene.
        await("scene content resize", () -> Math.abs(stage.getScene().getWidth() - expectedScene[0]) <= 1
                && Math.abs(stage.getScene().getHeight() - expectedScene[1]) <= 1);
        int[] actualScene = fx(() -> new int[] {(int) Math.ceil(stage.getScene().getWidth()),
                (int) Math.ceil(stage.getScene().getHeight())});
        BufferedImage pixels = fx(() -> {
            var scene = stage.getScene();
            var root = scene.getRoot();
            root.resize(scene.getWidth(), scene.getHeight());
            root.applyCss();
            root.layout();
            assertEquals(scene.getWidth(), root.getLayoutBounds().getWidth(), 0.01);
            assertEquals(scene.getHeight(), root.getLayoutBounds().getHeight(), 0.01);
            assertEquals(actualScene[0], (int) Math.ceil(scene.getWidth()));
            assertEquals(actualScene[1], (int) Math.ceil(scene.getHeight()));
            return SwingFXUtils.fromFXImage(scene.snapshot(
                    new WritableImage(actualScene[0], actualScene[1])), null);
        });
        assertEquals(actualScene[0], pixels.getWidth());
        assertEquals(actualScene[1], pixels.getHeight());
        if (contentSize) {
            assertEquals(width, pixels.getWidth());
            assertEquals(height, pixels.getHeight());
        } else {
            assertTrue(pixels.getWidth() <= width && pixels.getHeight() <= height);
            assertTrue(pixels.getWidth() < 1160 && pixels.getHeight() < 820,
                    "Minimum-window snapshot must not retain the initial root dimensions");
        }
        Path target = ARTIFACTS.resolve(name);
        assertTrue(ImageIO.write(pixels, "png", target.toFile()));
        assertPng(target);
        BufferedImage saved = ImageIO.read(target.toFile());
        assertEquals(actualScene[0], saved.getWidth());
        assertEquals(actualScene[1], saved.getHeight());
        Files.writeString(ARTIFACTS.resolve(name + ".txt"),
                "Requested " + (contentSize ? "content" : "outer window") + ": " + width + "x" + height
                        + System.lineSeparator() + "Actual scene/snapshot: " + saved.getWidth() + "x"
                        + saved.getHeight() + System.lineSeparator(), StandardCharsets.UTF_8);
    }

    /** Verifies PNG signature and decoded image dimensions rather than just file existence. */
    private static void assertPng(Path target) throws Exception {
        byte[] bytes = Files.readAllBytes(target);
        assertTrue(bytes.length > 8);
        assertArrayEquals(new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10},
                java.util.Arrays.copyOf(bytes, 8));
        BufferedImage image = ImageIO.read(target.toFile());
        assertNotNull(image);
        assertTrue(image.getWidth() > 0 && image.getHeight() > 0);
    }

    /** Copies the typed table items while confined to the FX thread. */
    private List<EntryStatistics> rows() throws Exception {
        TableView<?> table = field("table", TableView.class);
        return table.getItems().stream().map(EntryStatistics.class::cast).toList();
    }

    /** Reads a private application field; callers must already be on the FX thread. */
    private <T> T field(String name, Class<T> type) throws Exception {
        Field field = AnalyzerApp.class.getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(app));
    }

    /** Invokes an existing private application action without modifying production code. */
    private void invoke(String name, Class<?>[] types, Object... arguments) throws Exception {
        Method method = AnalyzerApp.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        method.invoke(app, arguments);
    }

    /** Polls FX-owned state with a deadline; all sleeping occurs on the JUnit thread. */
    private void await(String description, Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            if (fx(condition)) {
                return;
            }
            Thread.sleep(25);
        }
        fail("Timed out waiting for " + description + "; status="
                + fx(() -> field("status", Label.class).getText()));
    }

    /** Executes FX work with bounded waiting and propagates assertion failures to JUnit. */
    private static <T> T fx(Callable<T> action) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return action.call();
        }
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
    }
}
