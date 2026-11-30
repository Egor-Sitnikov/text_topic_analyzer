package ru.coursework.analyzer.cli;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.coursework.analyzer.core.*;
import ru.coursework.analyzer.io.CsvExporter;
import ru.coursework.analyzer.io.DocumentReader;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Console entry point. User errors produce exit status 2 rather than a stack trace. */
public final class Main {
    private static final Logger LOG = LogManager.getLogger(Main.class);

    /** Prevents construction of the command entry point. */
    private Main() { }

    /** Runs the application and sets its process exit status.
     * @param args input path and named options
     */
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Executes a command without terminating the VM, enabling integration testing.
     * @param args input path and options
     * @param out result stream
     * @param err diagnostic stream
     * @return 0 on success, 2 on a user or document error
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        try {
            Options options = parse(args);
            if (options.help()) {
                printHelp(out);
                return 0;
            }
            analyze(options, out);
            return 0;
        } catch (IOException | IllegalArgumentException exception) {
            err.println("Ошибка: " + exception.getMessage());
            LOG.warn("Команда завершена с ошибкой: {}", exception.getClass().getSimpleName());
            return 2;
        } catch (OutOfMemoryError exhausted) {
            err.println("Недостаточно памяти для разбора документа. Выберите меньший или более простой файл.");
            return 2;
        }
    }

    /** Loads the document and dictionaries, prints statistics and optionally exports them. */
    private static void analyze(Options options, PrintStream out) throws IOException {
        var loader = new DictionaryLoader();
        var dictionary = loader.loadBuiltIn();
        if (options.dictionary() != null) {
            dictionary = loader.merge(dictionary, loader.load(options.dictionary()));
        }
        if (options.csv() != null) {
            protectInput(options.csv(), options.input());
            if (options.dictionary() != null) protectInput(options.csv(), options.dictionary());
            if (Files.exists(options.csv()) && !options.overwrite()) {
                throw new IOException("Файл экспорта уже существует. Используйте --overwrite для замены.");
            }
        }
        var reader = new DocumentReader();
        String text = options.input().toString().toLowerCase(Locale.ROOT).endsWith(".txt")
                ? reader.read(options.input(), options.charset()) : reader.read(options.input());
        var result = new TextAnalyzer().analyze(text, dictionary, options.stemming());
        out.println(result.conclusion());
        out.println("Количество слов: " + result.totalWords());
        out.println("Доля темы: уникальные покрытые слова / все слова × 100%.");
        result.scores().forEach(score -> out.printf(Locale.ROOT, "%s: %.2f%% (%d слов)%n",
                score.topic().displayName(), score.percentage(), score.coveredWords()));
        out.println("Проверенные слова и выражения (включая нулевые результаты):");
        result.entries().forEach(entry -> out.printf(Locale.ROOT, "%s | %s | %d | %.2f%%%n",
                entry.topic().displayName(), entry.expression(), entry.count(), entry.frequency()));
        if (options.csv() != null) {
            new CsvExporter().write(result, options.csv(), options.overwrite());
            out.println("Статистика сохранена: " + options.csv());
        }
        LOG.info("Анализ завершен: {} слов, {} записей словаря", result.totalWords(), dictionary.size());
    }

    /** Rejects lexical aliases, symbolic links and hard links to an input file. */
    private static void protectInput(Path output, Path input) throws IOException {
        if (output.toAbsolutePath().normalize().equals(input.toAbsolutePath().normalize())
                || (Files.exists(output) && Files.isSameFile(output, input))) {
            throw new IOException("Нельзя сохранять результат поверх входного файла или словаря.");
        }
    }

    /** Parses a deliberately small set of explicit command options. */
    private static Options parse(String[] args) {
        Path input = null;
        Path dictionary = null;
        Path csv = null;
        Charset charset = StandardCharsets.UTF_8;
        boolean stemming = false;
        boolean overwrite = false;
        boolean help = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--help", "-h" -> help = true;
                case "--stem" -> stemming = true;
                case "--overwrite" -> overwrite = true;
                case "--dictionary" -> dictionary = Path.of(value(args, ++i));
                case "--csv" -> csv = Path.of(value(args, ++i));
                case "--encoding" -> charset = encoding(value(args, ++i));
                default -> {
                    if (args[i].startsWith("--") || input != null) {
                        throw new IllegalArgumentException("Неизвестный аргумент: " + args[i]);
                    }
                    input = Path.of(args[i]);
                }
            }
        }
        if (input == null && !help) throw new IllegalArgumentException("Укажите путь к TXT, DOC или DOCX. Справка: --help");
        return new Options(input, dictionary, csv, charset, stemming, overwrite, help);
    }

    /** Reads a required option value without an array bounds exception. */
    private static String value(String[] args, int index) {
        if (index >= args.length || args[index].startsWith("--")) {
            throw new IllegalArgumentException("После параметра необходимо указать значение.");
        }
        return args[index];
    }

    /** Restricts text encodings to the two supported UI choices. */
    private static Charset encoding(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "utf-8", "utf8" -> StandardCharsets.UTF_8;
            case "windows-1251", "cp1251" -> Charset.forName("windows-1251");
            default -> throw new IllegalArgumentException("Допустимые кодировки: UTF-8, windows-1251.");
        };
    }

    /** Prints all supported switches and the meaning of the approximate mode. */
    private static void printHelp(PrintStream out) {
        out.println("Анализатор тематики текста — TXT / DOC / DOCX");
        out.println("java -jar text-topic-analyzer-1.0.0-all.jar <файл> [параметры]");
        out.println("--dictionary <UTF-8.tsv>  Дополнить встроенные словари");
        out.println("--csv <файл.csv>         Сохранить полную статистику");
        out.println("--encoding UTF-8|windows-1251  Кодировка TXT (по умолчанию UTF-8)");
        out.println("--stem                  Русский Snowball: поиск словоформ по основам, не лемматизация");
        out.println("--overwrite             Разрешить замену существующего экспорта");
        out.println("--help                  Справка");
    }

    /** Immutable command configuration. */
    private record Options(Path input, Path dictionary, Path csv, Charset charset,
                           boolean stemming, boolean overwrite, boolean help) { }
}
