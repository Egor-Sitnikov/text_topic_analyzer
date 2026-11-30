package ru.coursework.analyzer.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class MainTest {
    @TempDir Path directory;

    /** CLI forwards the explicit stem option and exports the same combined word-form count. */
    @Test void snowballWordFormsReachCsv() throws Exception {
        Path input = directory.resolve("forms.txt");
        Path output = directory.resolve("forms.csv");
        Files.writeString(input, "Шифрование шифрования шифрованием шифровании.");
        var text = new ByteArrayOutputStream();
        assertEquals(0, Main.run(new String[]{input.toString(), "--stem", "--csv", output.toString()},
                new PrintStream(text, true, StandardCharsets.UTF_8), System.err));
        String report = Files.readString(output);
        assertTrue(report.contains("\"Выражение\";\"Криптография\";\"шифрование\";\"4\";"));
        assertTrue(report.contains("\"Оценка темы\";\"Криптография\";\"\";\"\";\"\";\"4\";\"100.0\""));
    }

    @Test void helpSucceeds() {
        var output = new ByteArrayOutputStream();
        assertEquals(0, Main.run(new String[]{"--help"}, new PrintStream(output, true, StandardCharsets.UTF_8), System.err));
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("--dictionary"));
    }

    @Test void missingInputFails() {
        assertEquals(2, Main.run(new String[]{}, System.out, System.err));
        assertEquals(2, Main.run(new String[]{"missing.txt"}, System.out, System.err));
    }

    @Test void unknownOptionFails() {
        assertEquals(2, Main.run(new String[]{"--bogus"}, System.out, System.err));
    }

    @Test void analyzesAndExports() throws Exception {
        Path input = directory.resolve("input.txt");
        Path output = directory.resolve("result.csv");
        Files.writeString(input, "Врач назначает лечение. Медицина и диагностика.");
        var text = new ByteArrayOutputStream();
        assertEquals(0, Main.run(new String[]{input.toString(), "--csv", output.toString()},
                new PrintStream(text, true, StandardCharsets.UTF_8), System.err));
        assertTrue(text.toString(StandardCharsets.UTF_8).contains("Медицин"));
        assertTrue(Files.size(output) > 0);
    }

    @Test void refusesOverwritingSource() throws Exception {
        Path input = directory.resolve("input.txt");
        Files.writeString(input, "Врач");
        assertEquals(2, Main.run(new String[]{input.toString(), "--csv", input.toString()},
                System.out, System.err));
        assertEquals("Врач", Files.readString(input));
    }

    @Test void validatesMissingValuesAndEncoding() {
        for (String option : new String[]{"--csv", "--dictionary", "--encoding"}) {
            assertEquals(2, Main.run(new String[]{"file.txt", option}, System.out, System.err));
        }
        assertEquals(2, Main.run(new String[]{"file.txt", "--encoding", "bogus"}, System.out, System.err));
    }

    @Test void supportsLegacyEncodingAndCustomDictionary() throws Exception {
        Path input = directory.resolve("legacy.txt");
        Path dictionary = directory.resolve("custom.tsv");
        Files.writeString(input, "Ксенобиология", java.nio.charset.Charset.forName("windows-1251"));
        Files.writeString(dictionary, "MEDICINE\tксенобиология\n");
        assertEquals(0, Main.run(new String[]{input.toString(), "--encoding", "cp1251",
                "--dictionary", dictionary.toString(), "--stem"}, System.out, System.err));
    }

    @Test void existingExportRequiresExplicitOverwrite() throws Exception {
        Path input = Files.writeString(directory.resolve("input.txt"), "Врач");
        Path output = Files.writeString(directory.resolve("old.csv"), "old");
        String[] args = {input.toString(), "--csv", output.toString()};
        assertEquals(2, Main.run(args, System.out, System.err));
        assertEquals("old", Files.readString(output));
        assertEquals(0, Main.run(new String[]{input.toString(), "--csv", output.toString(), "--overwrite"},
                System.out, System.err));
    }

    @Test void readsDocxThroughAutomaticReader() throws Exception {
        Path input = directory.resolve("input.docx");
        try (var document = new org.apache.poi.xwpf.usermodel.XWPFDocument();
             var stream = Files.newOutputStream(input)) {
            document.createParagraph().createRun().setText("Врач и лечение");
            document.write(stream);
        }
        assertEquals(0, Main.run(new String[]{input.toString()}, System.out, System.err));
    }
}
