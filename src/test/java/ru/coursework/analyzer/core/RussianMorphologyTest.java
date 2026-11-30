package ru.coursework.analyzer.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/** Synthetic public-domain fixtures specifying optional Russian stemming behavior. */
class RussianMorphologyTest {
    private final TextAnalyzer analyzer = new TextAnalyzer();

    private record Forms(Topic topic, String expression, String inflected) { }

    private static final List<Forms> FORMS = List.of(
            new Forms(Topic.MEDICINE, "медицинское лечение", "медицинскими лечениями"),
            new Forms(Topic.HISTORY, "историческое исследование", "историческими исследованиями"),
            new Forms(Topic.PROGRAMMING, "объектное программирование", "объектного программирования"),
            new Forms(Topic.NETWORKS, "сетевая маршрутизация", "сетевой маршрутизации"),
            new Forms(Topic.CRYPTOGRAPHY, "криптографическое шифрование", "криптографического шифрования"),
            new Forms(Topic.FINANCE, "финансовое инвестирование", "финансового инвестирования"));

    @Test void inflectedPhrasesMatchSymmetricallyForAllSixTopics() {
        for (Forms forms : FORMS) {
            var dictionary = List.of(new DictionaryEntry(forms.topic(), forms.expression()));
            var result = analyzer.analyze(forms.inflected(), dictionary, true);
            assertEquals(1, result.entries().getFirst().count(), forms.topic().name());
            assertEquals(2, result.scores().get(forms.topic().ordinal()).coveredWords());
            assertEquals(List.of(forms.topic()), result.winners());
            assertEquals(1, analyzer.analyze(forms.expression(),
                    List.of(new DictionaryEntry(forms.topic(), forms.inflected())), true)
                    .entries().getFirst().count());
            assertEquals(0, analyzer.analyze(forms.inflected(), dictionary, false)
                    .entries().getFirst().count(), "Exact mode must not stem");
        }
    }

    @Test void encryptionRegressionAndUnrelatedWholeWords() {
        var dictionary = List.of(new DictionaryEntry(Topic.CRYPTOGRAPHY, "шифрование"));
        var result = analyzer.analyze("шифрование шифрования шифрованием шифрованиями шифровка дешифрование банк", dictionary, true);
        assertEquals(4, result.entries().getFirst().count());
        assertEquals(4, result.scores().get(Topic.CRYPTOGRAPHY.ordinal()).coveredWords());
        assertEquals(1, analyzer.analyze("шифрование шифрования", dictionary, false).entries().getFirst().count());
    }

    @Test void stemmingPreservesSentenceBarriersAndUniqueCoverage() {
        var dictionary = List.of(new DictionaryEntry(Topic.CRYPTOGRAPHY, "шифрование шифрование"),
                new DictionaryEntry(Topic.CRYPTOGRAPHY, "шифрование"));
        var result = analyzer.analyze("шифрования шифрованием шифрование. шифрования", dictionary, true);
        assertEquals(List.of(2, 4), result.entries().stream().map(EntryStatistics::count).toList());
        assertEquals(100, result.entries().getFirst().frequency());
        assertEquals(4, result.scores().get(Topic.CRYPTOGRAPHY.ordinal()).coveredWords());
        assertEquals(100, result.scores().get(Topic.CRYPTOGRAPHY.ordinal()).percentage());
        for (String barrier : List.of(".", "!", "?")) {
            assertEquals(0, analyzer.analyze("шифрования" + barrier + "шифрованием",
                    dictionary.subList(0, 1), true).entries().getFirst().count());
        }
    }

    @Test void unicodeExactModeAndEmptyTextRemainStable() {
        var dictionary = List.of(new DictionaryEntry(Topic.HISTORY, "ёлка café java 中文"));
        for (boolean stemming : List.of(false, true)) {
            assertEquals(1, analyzer.analyze("Е\u0308ЛКА cafe\u0301 ＪＡＶＡ 中文 😀", dictionary, stemming)
                    .entries().getFirst().count());
            assertEquals(0, analyzer.analyze("😀 123", dictionary, stemming).totalWords());
            assertEquals(0, analyzer.analyze("", dictionary, stemming).totalWords());
            assertThrows(NullPointerException.class, () -> analyzer.analyze(null, dictionary, stemming));
            assertThrows(IllegalArgumentException.class, () -> analyzer.analyze("текст",
                    List.of(new DictionaryEntry(Topic.HISTORY, "а ".repeat(13))), stemming));
        }
    }

    @Test void cancellationInStemmingModePreservesInterrupt() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> analyzer.analyze("шифрования ".repeat(10001),
                    List.of(new DictionaryEntry(Topic.CRYPTOGRAPHY, "шифрование")), true));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test void concurrentStemmingAndExactRunsDoNotShareMutableState() throws Exception {
        try (var executor = Executors.newFixedThreadPool(6)) {
            var tasks = new ArrayList<Callable<Void>>();
            for (int run = 0; run < 36; run++) {
                Forms forms = FORMS.get(run % FORMS.size());
                tasks.add(() -> {
                    var dictionary = List.of(new DictionaryEntry(forms.topic(), forms.expression()));
                    var result = analyzer.analyze((forms.inflected() + ". ").repeat(334), dictionary, true);
                    assertEquals(334, result.entries().getFirst().count());
                    assertEquals(100, result.scores().get(forms.topic().ordinal()).percentage());
                    assertEquals(0, analyzer.analyze(forms.inflected(), dictionary, false).entries().getFirst().count());
                    return null;
                });
            }
            for (var future : executor.invokeAll(tasks)) future.get();
        }
        var large = analyzer.analyze("шифрования ".repeat(10001),
                List.of(new DictionaryEntry(Topic.CRYPTOGRAPHY, "шифрование")), true);
        assertEquals(10001, large.entries().getFirst().count());
        assertEquals(100, large.scores().get(Topic.CRYPTOGRAPHY.ordinal()).percentage());
    }
}
