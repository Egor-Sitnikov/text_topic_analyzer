package ru.coursework.analyzer.core;

/** Dependency-free compile-time contract probe, also usable on JDK 16. */
final class CoreContractProbe {
    /** Exercises the API whose absence is the intended RED signal. */
    static void verify() {
        new TextAnalyzer().analyze("текст", java.util.List.of(
                new DictionaryEntry(Topic.MEDICINE, "врач")), false);
    }
}
