package ru.coursework.analyzer.io;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Проверки форматов и ограничений чтения документов. */
class DocumentReaderTest {
    @TempDir Path directory;

    /** UTF-8 BOM удаляется, исходный файл остается неизменным. */
    @Test void readsUtf8AndRemovesBomWithoutWriting() throws Exception {
        Path file = directory.resolve("text.TXT");
        byte[] bytes = "\ufeffПривет\nмир".getBytes(StandardCharsets.UTF_8);
        Files.write(file, bytes);
        assertEquals("Привет\nмир", new DocumentReader().read(file));
        assertArrayEquals(bytes, Files.readAllBytes(file));
    }

    /** Windows-1251 требует явного выбора кодировки. */
    @Test void readsExplicitWindows1251ButRejectsItAsUtf8() throws Exception {
        Path file = directory.resolve("legacy.txt");
        Files.write(file, "Привет".getBytes(Charset.forName("windows-1251")));
        assertThrows(IOException.class, () -> new DocumentReader().read(file));
        assertEquals("Привет", new DocumentReader().read(file, Charset.forName("windows-1251")));
    }

    /** Настоящий DOCX создается POI во временном каталоге. */
    @Test void readsGeneratedDocx() throws Exception {
        Path file = directory.resolve("document.docx");
        try (XWPFDocument document = new XWPFDocument(); var output = Files.newOutputStream(file)) {
            document.createParagraph().createRun().setText("Текст документа");
            document.write(output);
        }
        assertTrue(new DocumentReader().read(file).contains("Текст документа"));
    }

    /** Выбор кодировки запрещен для DOCX даже при корректном содержимом файла. */
    @Test void rejectsExplicitCharsetForDocx() throws Exception {
        Path file = directory.resolve("charset.docx");
        try (XWPFDocument document = new XWPFDocument(); var output = Files.newOutputStream(file)) {
            document.createParagraph().createRun().setText("Valid DOCX");
            document.write(output);
        }
        IOException error = assertThrows(IOException.class,
                () -> new DocumentReader().read(file, Charset.forName("windows-1251")));
        assertTrue(error.getMessage().contains("только для TXT"));
    }

    /** Официальный DOC Apache POI и созданный DOCX дают одинаковый текст абзаца. */
    @Test void readsOfficialDocFixtureAndEquivalentDocx() throws Exception {
        String expected = "This is a simple file created with Word 97-SR2.";
        Path doc = directory.resolve("simple.doc");
        try (var input = DocumentReaderTest.class.getResourceAsStream("/io/simple.doc")) {
            assertNotNull(input, "Официальный fixture Apache POI должен находиться в test resources");
            Files.copy(input, doc);
        }
        byte[] original = Files.readAllBytes(doc);
        String docText = new DocumentReader().read(doc).strip();
        assertEquals(expected, docText);
        assertArrayEquals(original, Files.readAllBytes(doc));

        Path docx = directory.resolve("equivalent.docx");
        try (XWPFDocument document = new XWPFDocument(); var output = Files.newOutputStream(docx)) {
            document.createParagraph().createRun().setText(expected);
            document.write(output);
        }
        assertEquals(docText, new DocumentReader().read(docx).strip());
    }

    /** Отсутствующие файлы, каталоги и неизвестные расширения отклоняются. */
    @Test void rejectsMissingUnsupportedAndDirectory() throws Exception {
        assertThrows(IOException.class, () -> new DocumentReader().read(directory.resolve("missing.txt")));
        Path unsupported = Files.writeString(directory.resolve("text.pdf"), "text");
        assertThrows(IOException.class, () -> new DocumentReader().read(unsupported));
        assertThrows(IOException.class, () -> new DocumentReader().read(directory));
    }

    /** Поврежденные офисные документы дают IOException, а не исключения POI. */
    @Test void wrapsCorruptOfficeDocuments() throws Exception {
        for (String extension : new String[]{"doc", "docx"}) {
            Path file = Files.writeString(directory.resolve("broken." + extension), "not an office document");
            IOException error = assertThrows(IOException.class, () -> new DocumentReader().read(file));
            assertTrue(error.getMessage().contains("документ"));
        }
    }

    /** Оба ограничения проверяются независимо. */
    @Test void rejectsOversizeInputAndExtractedText() throws Exception {
        Path large = directory.resolve("large.txt");
        try (var file = new java.io.RandomAccessFile(large.toFile(), "rw")) {
            file.setLength(20L * 1024 * 1024 + 1);
        }
        assertThrows(IOException.class, () -> new DocumentReader().read(large));
        Path text = Files.writeString(directory.resolve("long.txt"), "x".repeat(5_000_001));
        assertThrows(IOException.class, () -> new DocumentReader().read(text));
    }
}
