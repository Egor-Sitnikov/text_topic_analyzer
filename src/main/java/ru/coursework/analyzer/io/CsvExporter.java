package ru.coursework.analyzer.io;

import ru.coursework.analyzer.core.AnalysisResult;
import ru.coursework.analyzer.core.EntryStatistics;
import ru.coursework.analyzer.core.TopicScore;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/** Экспортирует полный результат анализа в безопасный для табличных редакторов CSV. */
public final class CsvExporter {
    /**
     * Записывает UTF-8 CSV с BOM и разделителем «;», атомарно заменяя целевой файл.
     * Если файловая система не поддерживает атомарное перемещение, экспорт завершается ошибкой,
     * а не переходит к неатомарной перезаписи. Каталог назначения должен существовать.
     *
     * @param result результат анализа, включая нулевые статистики
     * @param path целевой CSV-файл
     * @throws IOException при невозможности записи или атомарной замены
     */
    public void write(AnalysisResult result, Path path) throws IOException {
        write(result, path, true);
    }

    /**
     * Записывает отчет с явной политикой замены. Без замены используется обычное
     * перемещение готового временного файла без REPLACE_EXISTING: Java ATOMIC_MOVE
     * не гарантирует отказ при существующем целевом файле.
     * @param result полный результат
     * @param path назначение
     * @param replace разрешена ли замена существующего файла
     * @throws IOException при ошибке записи или существующем назначении без разрешения
     */
    public void write(AnalysisResult result, Path path, boolean replace) throws IOException {
        if (result == null || path == null) {
            throw new IOException("Не указан результат анализа или путь для экспорта CSV.");
        }
        Path temporary = null;
        IOException failure = null;
        try {
            Path target = path.toAbsolutePath().normalize();
            Path parent = target.getParent();
            if (parent == null || !Files.isDirectory(parent)) {
                throw new IOException("Каталог для экспорта CSV не существует.");
            }
            temporary = Files.createTempFile(parent, ".analyzer-export-", ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                writer.write('\ufeff');
                writeReport(writer, result);
            }
            if (replace) {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.move(temporary, target);
            }
        } catch (IOException | RuntimeException error) {
            failure = new IOException("Не удалось экспортировать CSV: проверьте путь, права доступа и поддержку атомарной замены.", error);
            throw failure;
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException | SecurityException error) {
                    if (failure != null) {
                        failure.addSuppressed(error);
                    } else {
                        throw new IOException("CSV записан, но не удалось удалить временный файл экспорта.", error);
                    }
                }
            }
        }
    }

    /** Выводит все оценки тем, все выражения и итоговую сводку в единой схеме колонок. */
    private void writeReport(BufferedWriter writer, AnalysisResult result) throws IOException {
        row(writer, "Раздел", "Тема", "Выражение", "Количество", "Частота", "Покрытые слова", "Процент", "Итог");
        for (TopicScore score : result.scores()) {
            row(writer, "Оценка темы", score.topic().displayName(), "", "", "",
                    Integer.toString(score.coveredWords()), decimal(score.percentage()), "");
        }
        for (EntryStatistics entry : result.entries()) {
            row(writer, "Выражение", entry.topic().displayName(), entry.expression(),
                    Integer.toString(entry.count()), decimal(entry.frequency()), "", "", "");
        }
        row(writer, "Всего слов", "", "", Integer.toString(result.totalWords()), "", "", "", "");
        for (var winner : result.winners()) {
            row(writer, "Победитель", winner.displayName(), "", "", "", "", "", "");
        }
        row(writer, "Заключение", "", "", "", "", "", "", result.conclusion());
    }

    /** Форматирует десятичное число без зависимости от системной локали и потери точности. */
    private String decimal(double value) {
        return String.format(Locale.ROOT, "%s", Double.toString(value));
    }

    /** Записывает строку CSV с одинаковым экранированием всех ячеек и CRLF между строками. */
    private void row(BufferedWriter writer, String... cells) throws IOException {
        for (int index = 0; index < cells.length; index++) {
            if (index > 0) {
                writer.write(';');
            }
            writer.write(escape(cells[index]));
        }
        writer.write("\r\n");
    }

    /** Нейтрализует начало формулы и заключает ячейку в кавычки с удвоением внутренних кавычек. */
    private String escape(String value) {
        String safe = value == null ? "" : value;
        if (!safe.isEmpty() && "=+-@\t\r\n".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
