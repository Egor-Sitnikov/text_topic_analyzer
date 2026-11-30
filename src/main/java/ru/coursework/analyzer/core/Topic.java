package ru.coursework.analyzer.core;

/** Supported educational subject areas in stable presentation order. */
public enum Topic {
    MEDICINE("Медицина"), HISTORY("История"), PROGRAMMING("Программирование"),
    NETWORKS("Компьютерные сети"), CRYPTOGRAPHY("Криптография"), FINANCE("Финансы");

    private final String displayName;

    /** Associates a subject with its Russian presentation label. */
    Topic(String displayName) { this.displayName = displayName; }

    /** Returns the Russian subject label. */
    public String displayName() { return displayName; }
}
