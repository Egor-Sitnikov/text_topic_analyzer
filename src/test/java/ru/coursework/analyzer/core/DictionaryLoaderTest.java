package ru.coursework.analyzer.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** TSV integration tests use temporary local files rather than external services. */
class DictionaryLoaderTest {
    @TempDir Path directory;
    private final DictionaryLoader loader = new DictionaryLoader();

    /** Writes UTF-8 fixture content to a test-owned path. */
    private Path file(String content) throws IOException {
        return Files.writeString(directory.resolve("dictionary.tsv"), content, StandardCharsets.UTF_8);
    }

    /** Built-in dictionaries contain at least 25 distinct entries for every topic. */
    @Test void builtIn() throws IOException {
        var entries = loader.loadBuiltIn();
        for (Topic topic : Topic.values()) assertTrue(entries.stream().filter(e -> e.topic() == topic).count() >= 25);
    }

    /** Comments, BOM, Russian names and normalized duplicates are supported. */
    @Test void loadAndMerge() throws IOException {
        var entries = loader.load(file("\ufeff# учебный\n\nMEDICINE\tЁлка\nМедицина\tе\u0308лка\nФинансы\tбанк\n"));
        assertEquals(2, entries.size());
        assertEquals(Topic.FINANCE, entries.get(1).topic());
        var merged = loader.merge(entries, List.of(new DictionaryEntry(Topic.MEDICINE, "ЕЛКА"), new DictionaryEntry(Topic.HISTORY, "елка")));
        assertEquals(3, merged.size());
        assertThrows(UnsupportedOperationException.class, () -> merged.clear());
        assertTrue(loader.load(file("#comment\n\n")).isEmpty());
    }

    /** Every malformed row reports its physical line, including skipped rows. */
    @Test void invalidRows() throws IOException {
        for (String row : List.of("UNKNOWN\tврач", "MEDICINE", "MEDICINE\t", "\tврач", "MEDICINE\tврач\textra", "MEDICINE\t!!!", "MEDICINE\ta.b", "MEDICINE\t" + "a ".repeat(13))) {
            Path path = file("# comment\n\n" + row);
            assertTrue(assertThrows(IOException.class, () -> loader.load(path)).getMessage().contains("3"), row);
        }
    }

    /** Size, entry-count and maximum phrase-length boundaries are enforced. */
    @Test void limits() throws IOException {
        assertEquals(1, loader.load(file("MEDICINE\t" + "a ".repeat(12))).size());
        assertThrows(IOException.class, () -> loader.load(file("#".repeat(1024 * 1024 + 1))));
        assertTrue(loader.load(file("#".repeat(1024 * 1024))).isEmpty());
        assertEquals(1, loader.load(file("MEDICINE\tврач\n".repeat(10000))).size());
        assertThrows(IOException.class, () -> loader.load(file("MEDICINE\tврач\n".repeat(10001))));
    }

    /** Missing files and malformed UTF-8 fail rather than silently replace content. */
    @Test void ioFailures() throws IOException {
        assertThrows(IOException.class, () -> loader.load(directory.resolve("missing")));
        Path invalid = directory.resolve("invalid.tsv");
        Files.write(invalid, new byte[]{(byte) 0xc3, 0x28});
        assertThrows(IOException.class, () -> loader.load(invalid));
        assertThrows(NullPointerException.class, () -> loader.merge(null, List.of()));
    }
}
