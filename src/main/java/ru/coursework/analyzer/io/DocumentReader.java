package ru.coursework.analyzer.io;

import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Читает TXT, DOC и DOCX без изменения исходного файла. */
public final class DocumentReader {
    private static final int MAX_INPUT_BYTES = 20 * 1024 * 1024;
    private static final int MAX_TEXT_CHARACTERS = 5_000_000;

    /**
     * Извлекает текст; TXT декодируется строго как UTF-8, без автоматического угадывания.
     *
     * @param path исходный документ
     * @return текст без начального BOM
     * @throws IOException если файл недоступен, поврежден, зашифрован или превышает ограничения
     */
    public String read(Path path) throws IOException {
        String extension = validate(path);
        byte[] bytes = readBounded(path);
        String text = switch (extension) {
            case "txt" -> decode(bytes, StandardCharsets.UTF_8);
            case "doc" -> extractDoc(bytes);
            case "docx" -> extractDocx(bytes);
            default -> throw new IOException("Неподдерживаемый формат документа.");
        };
        return validateText(text);
    }

    /**
     * Читает только TXT в явно указанной кодировке, например Windows-1251.
     *
     * @param path текстовый файл
     * @param charset выбранная пользователем кодировка
     * @return текст без начального BOM
     * @throws IOException при неверном формате, кодировке или недоступности файла
     */
    public String read(Path path, Charset charset) throws IOException {
        if (!"txt".equals(validate(path))) {
            throw new IOException("Выбор кодировки поддерживается только для TXT-документов.");
        }
        if (charset == null) {
            throw new IOException("Не указана кодировка TXT-документа.");
        }
        return validateText(decode(readBounded(path), charset));
    }

    /** Проверяет доступность обычного файла, его расширение и размер до открытия. */
    private String validate(Path path) throws IOException {
        if (path == null) {
            throw new IOException("Не указан путь к документу.");
        }
        try {
            if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
                throw new IOException("Документ не найден, не является обычным файлом или недоступен для чтения.");
            }
            String name = path.getFileName().toString();
            int dot = name.lastIndexOf('.');
            String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (!extension.equals("txt") && !extension.equals("doc") && !extension.equals("docx")) {
                throw new IOException("Неподдерживаемый формат документа. Допустимы TXT, DOC и DOCX.");
            }
            if (Files.size(path) > MAX_INPUT_BYTES) {
                throw new IOException("Размер документа превышает ограничение 20 МБ.");
            }
            return extension;
        } catch (SecurityException error) {
            throw new IOException("Нет разрешения на чтение документа.", error);
        }
    }

    /** Ограничивает фактически прочитанные байты даже при росте файла после проверки размера. */
    private byte[] readBounded(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MAX_INPUT_BYTES + 1);
            if (bytes.length > MAX_INPUT_BYTES) {
                throw new IOException("Размер документа превышает ограничение 20 МБ.");
            }
            return bytes;
        } catch (SecurityException error) {
            throw new IOException("Нет разрешения на чтение документа.", error);
        } catch (IOException error) {
            throw new IOException("Не удалось прочитать документ: файл недоступен или превышает ограничение 20 МБ.", error);
        }
    }

    /** Декодирует текст с отказом при некорректных или непредставимых последовательностях. */
    private String decode(byte[] bytes, Charset charset) throws IOException {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException error) {
            throw new IOException("Некорректная кодировка TXT-документа. Выберите правильную кодировку; по умолчанию используется UTF-8.", error);
        }
    }

    /** Извлекает текст двоичного DOC, преобразуя ошибки POI в диагностическое IOException. */
    private String extractDoc(byte[] bytes) throws IOException {
        try (HWPFDocument document = new HWPFDocument(new ByteArrayInputStream(bytes));
             WordExtractor extractor = new WordExtractor(document)) {
            return extractor.getText();
        } catch (IOException | RuntimeException error) {
            throw new IOException("Не удалось открыть DOC-документ: файл поврежден, зашифрован или имеет неверный формат.", error);
        }
    }

    /** Извлекает текст DOCX, сохраняя стандартные защитные ограничения ZIP-библиотеки POI. */
    private String extractDocx(byte[] bytes) throws IOException {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes));
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        } catch (IOException | RuntimeException error) {
            throw new IOException("Не удалось открыть DOCX-документ: файл поврежден, зашифрован или имеет неверный формат.", error);
        }
    }

    /** Удаляет один начальный Unicode BOM и проверяет предел извлеченного текста. */
    private String validateText(String text) throws IOException {
        int offset = text.startsWith("\ufeff") ? 1 : 0;
        if (text.length() - offset > MAX_TEXT_CHARACTERS) {
            throw new IOException("Извлеченный текст превышает ограничение 5 000 000 символов.");
        }
        return offset == 0 ? text : text.substring(offset);
    }
}
