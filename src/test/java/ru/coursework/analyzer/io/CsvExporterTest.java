package ru.coursework.analyzer.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.coursework.analyzer.core.AnalysisResult;
import ru.coursework.analyzer.core.EntryStatistics;
import ru.coursework.analyzer.core.Topic;
import ru.coursework.analyzer.core.TopicScore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/** Проверки безопасного и полного CSV-экспорта. */
class CsvExporterTest {
    @TempDir Path directory;

    @Test void noReplaceModePreservesExistingDestination() throws Exception {
        Path target = Files.writeString(directory.resolve("existing.csv"), "keep");
        var result = new AnalysisResult(0, List.of(), List.of(), List.of());
        assertThrows(IOException.class, () -> new CsvExporter().write(result, target, false));
        assertEquals("keep", Files.readString(target));
        Path fresh = directory.resolve("fresh.csv");
        new CsvExporter().write(result, fresh, false);
        assertTrue(Files.size(fresh) > 0);
    }

    /** CSV содержит BOM, нулевые записи, все темы и независимые от локали числа. */
    @Test void exportsAllRowsAndSummaryWithRootDecimals() throws Exception {
        Topic topic = Topic.values()[0];
        AnalysisResult result = new AnalysisResult(10,
                List.of(new EntryStatistics(topic, "отсутствует", 0, 0.0)),
                List.of(new TopicScore(topic, 3, 30.5)), List.of(topic));
        Path target = directory.resolve("result.csv");
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            new CsvExporter().write(result, target);
        } finally {
            Locale.setDefault(previous);
        }
        byte[] bytes = Files.readAllBytes(target);
        assertArrayEquals(new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf}, java.util.Arrays.copyOf(bytes, 3));
        String csv = Files.readString(target);
        assertTrue(csv.contains("отсутствует"));
        assertTrue(csv.contains("30.5"));
        assertTrue(csv.contains(result.conclusion()));
        assertTrue(csv.contains("10"));
        try (var paths = Files.list(directory)) {
            assertEquals(1, paths.count());
        }
    }

    /** Формулы нейтрализуются, разделители, кавычки и переводы строк экранируются. */
    @Test void neutralizesFormulaInjectionAndEscapesCsv() throws Exception {
        Topic topic = Topic.values()[0];
        List<EntryStatistics> entries = List.of("=SUM(1)", "+cmd", "-cmd", "@cmd", "\tcmd", "\rcmd", "a;\"b\nc")
                .stream().map(text -> new EntryStatistics(topic, text, 0, 0.0)).toList();
        Path target = directory.resolve("safe.csv");
        new CsvExporter().write(new AnalysisResult(0, entries, List.of(), List.of()), target);
        String csv = Files.readString(target);
        for (String formula : List.of("=SUM(1)", "+cmd", "-cmd", "@cmd", "\tcmd", "\rcmd")) {
            assertTrue(csv.contains("'" + formula));
        }
        assertTrue(csv.contains("\"a;\"\"b\nc\""));
    }

    /** Успешный экспорт заменяет старый файл, ошибка не удаляет чужие файлы. */
    @Test void replacesExistingFileAndCleansOnlyOwnTemporaryFile() throws Exception {
        Path target = Files.writeString(directory.resolve("result.csv"), "old");
        Path sentinel = Files.writeString(directory.resolve("keep.tmp"), "keep");
        new CsvExporter().write(new AnalysisResult(0, List.of(), List.of(), List.of()), target);
        assertNotEquals("old", Files.readString(target));
        Path blocked = Files.createDirectory(directory.resolve("blocked.csv"));
        Files.writeString(blocked.resolve("child"), "keep");
        assertThrows(IOException.class, () -> new CsvExporter().write(
                new AnalysisResult(0, List.of(), List.of(), List.of()), blocked));
        assertEquals("keep", Files.readString(sentinel));
        try (var paths = Files.list(directory)) {
            assertEquals(3, paths.count());
        }
    }
}
