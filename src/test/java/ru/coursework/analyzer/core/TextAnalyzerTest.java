package ru.coursework.analyzer.core;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import static org.junit.jupiter.api.Assertions.*;

/** Behavioral specification of normalized matching and position-based scoring. */
class TextAnalyzerTest {
    private final TextAnalyzer analyzer = new TextAnalyzer();

    /** Creates a medicine entry for concise fixtures. */
    private DictionaryEntry entry(String text) { return new DictionaryEntry(Topic.MEDICINE, text); }

    /** Cancellation propagates without clearing the interrupted status or contaminating other tests. */
    @Test void cooperativeCancellation() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> analyzer.analyze("врач ".repeat(10001), List.of(entry("врач")), false));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    /** Empty and punctuation-only text has no winners or numeric anomalies. */
    @Test void empty() {
        for (String text : List.of("", "  ", ".!? 😀 123")) {
            AnalysisResult result = analyzer.analyze(text, List.of(entry("врач")), false);
            assertEquals(0, result.totalWords());
            assertTrue(result.winners().isEmpty());
            assertEquals("Нет текста для анализа", result.conclusion());
            assertEquals(0, result.entries().get(0).frequency());
        }
    }

    /** Matching uses whole Unicode words, compatibility normalization, and yo folding. */
    @Test void unicodeAndBoundaries() {
        AnalysisResult result = analyzer.analyze("ВРАЧ врачебный ёлка е\u0308лка ＪＡＶＡ café cafe\u0301 中文 😀", List.of(
                entry("врач"), entry("елка"), entry("java"), entry("café"), entry("中文")), false);
        assertEquals(8, result.totalWords());
        assertEquals(List.of(1, 2, 1, 2, 1), result.entries().stream().map(EntryStatistics::count).toList());
    }

    /** Overlapping matches count separately but covered positions are deduplicated per topic. */
    @Test void overlapAndWindows() {
        AnalysisResult result = analyzer.analyze("врач врач врач. отдых", List.of(entry("врач врач"), entry("врач"), entry("нет совпадения")), false);
        assertEquals(2, result.entries().get(0).count());
        assertEquals(100, result.entries().get(0).frequency());
        assertEquals(75, result.scores().get(0).percentage());
        assertEquals(3, result.scores().get(0).coveredWords());
        assertEquals(0, result.entries().get(2).count());
    }

    /** Frequency denominators exclude blocked windows, not merely total word count. */
    @Test void fractionalFrequencyAndShortText() {
        var result = analyzer.analyze("a b c. a b", List.of(entry("a b"), entry("a b c a b c")), false);
        assertEquals(2, result.entries().get(0).count());
        assertEquals(200.0 / 3, result.entries().get(0).frequency(), 1e-10);
        assertEquals(0, result.entries().get(1).frequency());
        assertEquals(80, result.scores().get(0).percentage());
    }

    /** Newlines and commas permit phrases, sentence punctuation never does. */
    @Test void sentenceBoundaries() {
        for (String separator : List.of("\n", ", ", "\r\n", "—"))
            assertEquals(1, analyzer.analyze("сердечный" + separator + "ритм", List.of(entry("сердечный ритм")), false).entries().get(0).count());
        for (String separator : List.of(".", "!", "?", "...\n")) {
            EntryStatistics stat = analyzer.analyze("сердечный" + separator + "ритм", List.of(entry("сердечный ритм")), false).entries().get(0);
            assertEquals(0, stat.count());
            assertEquals(0, stat.frequency());
        }
    }

    /** Ties use covered integer positions and deterministic enum order. */
    @Test void conclusionsAndTies() {
        var dictionary = List.of(entry("врач"), new DictionaryEntry(Topic.FINANCE, "банк"));
        var tied = analyzer.analyze("банк врач", dictionary, false);
        assertEquals(List.of(Topic.MEDICINE, Topic.FINANCE), tied.winners());
        assertEquals("Неоднозначно: Медицина, Финансы", tied.conclusion());
        assertEquals("Тематика не определена", analyzer.analyze("тишина", dictionary, false).conclusion());
        assertEquals("Медицина", analyzer.analyze("врач", dictionary, false).conclusion());
        assertEquals(6, tied.scores().size());
    }

    /** Stemming is opt-in and symmetric for dictionary and input words. */
    @Test void optionalStemming() {
        assertEquals(0, analyzer.analyze("программы врача", List.of(entry("программа врач")), false).entries().get(0).count());
        assertEquals(1, analyzer.analyze("программы врача", List.of(entry("программа врач")), true).entries().get(0).count());
    }

    /** Null inputs and malformed dictionary expressions are rejected explicitly. */
    @Test void invalidInputsAndImmutableResults() {
        assertThrows(NullPointerException.class, () -> analyzer.analyze(null, List.of(), false));
        assertThrows(NullPointerException.class, () -> analyzer.analyze("a", null, false));
        assertThrows(IllegalArgumentException.class, () -> analyzer.analyze("a", List.of(entry("!!!")), false));
        assertThrows(IllegalArgumentException.class, () -> analyzer.analyze("a", List.of(entry("a ".repeat(13))), false));
        assertThrows(IllegalArgumentException.class, () -> analyzer.analyze("a", List.of(entry("a.b")), false));
        assertThrows(NullPointerException.class, () -> new DictionaryEntry(null, "a"));
        assertThrows(NullPointerException.class, () -> new DictionaryEntry(Topic.HISTORY, null));
        var result = analyzer.analyze("a", List.of(), false);
        assertThrows(UnsupportedOperationException.class, () -> result.scores().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.entries().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.winners().clear());
    }

    /** Independent concurrent runs remain deterministic on a large text. */
    @Test void largeAndConcurrent() {
        var first = CompletableFuture.supplyAsync(() -> analyzer.analyze("врач ".repeat(10001), List.of(entry("врач")), false));
        var second = CompletableFuture.supplyAsync(() -> analyzer.analyze("банк", List.of(entry("врач")), false));
        assertEquals(10001, first.join().entries().get(0).count());
        assertEquals(100, first.join().scores().get(0).percentage());
        assertTrue(second.join().winners().isEmpty());
    }
}
