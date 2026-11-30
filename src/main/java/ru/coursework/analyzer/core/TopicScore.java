package ru.coursework.analyzer.core;

/** Unique covered word positions and their percentage of all text words. */
public record TopicScore(Topic topic, int coveredWords, double percentage) { }
