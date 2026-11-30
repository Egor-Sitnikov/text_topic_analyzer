package ru.coursework.analyzer.core;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Subject vocabulary must cover common terms without treating generic keys as cryptography. */
class CryptographyVocabularyTest {
    /** New vocabulary entries are distinct and load through the normal TSV contract. */
    @Test void commonCryptographyVocabulary() throws IOException {
        var dictionary = new DictionaryLoader().loadBuiltIn();
        for (String expression : List.of("расшифрование", "криптограмма", "блоковый шифр",
                "блоковое шифрование", "схема Файстеля", "структура Файстеля",
                "сеть Файстеля", "раундовый ключ", "лавинный эффект", "режим сцепления блоков")) {
            assertEquals(1, dictionary.stream().filter(entry -> entry.topic() == Topic.CRYPTOGRAPHY
                    && entry.expression().equals(expression)).count(), expression);
        }
        assertTrue(new TextAnalyzer().analyze("ключ дверь таблица функция", dictionary, true).winners().isEmpty());
    }

    /** Inflected technical phrases match and overlapping expressions cannot inflate coverage. */
    @Test void inflectedTechnicalPhrases() throws IOException {
        var dictionary = new DictionaryLoader().loadBuiltIn();
        var result = new TextAnalyzer().analyze(
                "Расшифрования криптограмм блоковыми шифрами в схемах Файстеля", dictionary, true);
        assertEquals(List.of(Topic.CRYPTOGRAPHY), result.winners());
        assertEquals(6, result.scores().stream().filter(score -> score.topic() == Topic.CRYPTOGRAPHY)
                .findFirst().orElseThrow().coveredWords());
        assertEquals(7, result.totalWords());
        for (String expression : List.of("расшифрование", "криптограмма", "блоковый шифр", "схема Файстеля")) {
            assertEquals(1, result.entries().stream().filter(entry -> entry.expression().equals(expression))
                    .findFirst().orElseThrow().count(), expression);
        }
    }
}
