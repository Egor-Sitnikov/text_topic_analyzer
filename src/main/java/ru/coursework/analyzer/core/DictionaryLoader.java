package ru.coursework.analyzer.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Strict bounded UTF-8 TSV reader with deterministic, per-topic deduplication. */
public final class DictionaryLoader {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_ENTRIES = 10000;

    /** Creates a loader without shared mutable state. */
    public DictionaryLoader() { }

    /** Loads the authored educational resource bundled at the classpath root. */
    public List<DictionaryEntry> loadBuiltIn() throws IOException {
        try (InputStream stream = DictionaryLoader.class.getResourceAsStream("/dictionaries.tsv")) {
            if (stream == null) throw new IOException("Ресурс dictionaries.tsv не найден");
            return read(stream);
        }
    }

    /** Loads an external UTF-8 dictionary, closing its stream on every outcome. */
    public List<DictionaryEntry> load(Path path) throws IOException {
        try (InputStream stream = Files.newInputStream(path)) { return read(stream); }
    }

    /** Combines lists in first-seen order, collapsing normalized duplicates within each topic. */
    public List<DictionaryEntry> merge(List<DictionaryEntry> first, List<DictionaryEntry> second) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        var unique = new LinkedHashMap<String, DictionaryEntry>();
        for (var list : List.of(first, second)) {
            for (var entry : list) {
                String key = entry.topic().name() + "\t" + String.join(" ", TextNormalization.expression(entry.expression(), false));
                unique.putIfAbsent(key, entry);
            }
        }
        return List.copyOf(unique.values());
    }

    /** Bounded reads prevent oversized input allocation; decoder rejects malformed UTF-8. */
    private List<DictionaryEntry> read(InputStream stream) throws IOException {
        byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) throw new IOException("Словарь превышает 1 MiB");
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        if (text.startsWith("\ufeff")) text = text.substring(1);
        var entries = new ArrayList<DictionaryEntry>();
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            try {
                if (entries.size() >= MAX_ENTRIES) throw new IllegalArgumentException("Более 10000 записей");
                String[] fields = lines[i].split("\t", -1);
                if (fields.length != 2) throw new IllegalArgumentException("Ожидается тема<TAB>выражение");
                Topic topic = parseTopic(fields[0].strip());
                String expression = fields[1].strip();
                TextNormalization.expression(expression, false);
                entries.add(new DictionaryEntry(topic, expression));
            } catch (IllegalArgumentException error) {
                throw new IOException("Строка " + (i + 1) + ": " + error.getMessage(), error);
            }
        }
        return merge(entries, List.of());
    }

    /** Resolves an enum identifier or the exact Russian label, ignoring case. */
    private static Topic parseTopic(String name) {
        return Arrays.stream(Topic.values()).filter(topic -> topic.name().equals(name.toUpperCase(Locale.ROOT))
                || topic.displayName().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Неизвестная тема: " + name));
    }
}
