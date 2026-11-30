package ru.coursework.analyzer.core;

import java.util.List;
import java.util.stream.Collectors;

/** Immutable analysis snapshot; tied winners follow enum declaration order. */
public record AnalysisResult(int totalWords, List<EntryStatistics> entries,
                             List<TopicScore> scores, List<Topic> winners) {
    /** Makes defensive immutable copies of all result collections. */
    public AnalysisResult {
        entries = List.copyOf(entries);
        scores = List.copyOf(scores);
        winners = List.copyOf(winners);
    }

    /** Produces a concise Russian conclusion without rounding-based tie decisions. */
    public String conclusion() {
        if (totalWords == 0) return "Нет текста для анализа";
        if (winners.isEmpty()) return "Тематика не определена";
        String names = winners.stream().map(Topic::displayName).collect(Collectors.joining(", "));
        return winners.size() == 1 ? names : "Неоднозначно: " + names;
    }
}
