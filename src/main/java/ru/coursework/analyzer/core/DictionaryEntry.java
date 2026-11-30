package ru.coursework.analyzer.core;

import java.util.Objects;

/** One authored dictionary expression belonging to a subject. */
public record DictionaryEntry(Topic topic, String expression) {
    /** Rejects absent fields; expression syntax is validated by loader/analyzer. */
    public DictionaryEntry {
        Objects.requireNonNull(topic, "topic");
        Objects.requireNonNull(expression, "expression");
    }
}
