package ru.coursework.analyzer.core;

/** Occurrence count and percentage of admissible same-length phrase windows. */
public record EntryStatistics(Topic topic, String expression, int count, double frequency) { }
