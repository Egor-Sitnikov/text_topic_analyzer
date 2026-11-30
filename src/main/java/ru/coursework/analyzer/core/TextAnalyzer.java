package ru.coursework.analyzer.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Stateless, thread-safe exact phrase analyzer with optional heuristic stemming. */
public final class TextAnalyzer {
    /** Creates a reusable analyzer without mutable shared state. */
    public TextAnalyzer() { }

    /**
     * Matches adjacent normalized words, never across .!? sentence boundaries.
     * Entry frequencies use admissible windows; subject percentages deduplicate positions.
     * @throws NullPointerException if text, dictionary or a dictionary entry is null
     * @throws IllegalArgumentException if an expression is empty, too long or crosses sentences
     * @throws java.util.concurrent.CancellationException if the current thread is interrupted
     */
    public AnalysisResult analyze(String text, List<DictionaryEntry> dictionary, boolean stemming) {
        Objects.requireNonNull(text, "text");
        List<DictionaryEntry> entries = List.copyOf(dictionary);
        var tokens = TextNormalization.tokenize(text, stemming);
        int total = tokens.words().size();
        Map<List<String>, List<Integer>> index = new HashMap<>();
        int[] lengths = new int[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            TextNormalization.checkCancellation();
            var words = TextNormalization.expression(entries.get(i).expression(), stemming);
            lengths[i] = words.size();
            index.computeIfAbsent(words, ignored -> new ArrayList<>()).add(i);
        }
        int[] counts = new int[entries.size()];
        int[] windows = new int[13];
        BitSet[] coverage = Arrays.stream(Topic.values()).map(ignored -> new BitSet(total)).toArray(BitSet[]::new);
        for (int start = 0; start < total; start++) {
            TextNormalization.checkCancellation();
            for (int length = 1; length <= 12 && start + length <= total; length++) {
                int end = start + length;
                if (!tokens.sentences().get(start).equals(tokens.sentences().get(end - 1))) break;
                windows[length]++;
                var matches = index.get(tokens.words().subList(start, end));
                if (matches == null) continue;
                for (int match : matches) {
                    TextNormalization.checkCancellation();
                    counts[match]++;
                    coverage[entries.get(match).topic().ordinal()].set(start, end);
                }
            }
        }
        var statistics = new ArrayList<EntryStatistics>();
        for (int i = 0; i < entries.size(); i++) {
            TextNormalization.checkCancellation();
            var entry = entries.get(i);
            statistics.add(new EntryStatistics(entry.topic(), entry.expression(), counts[i], percentage(counts[i], windows[lengths[i]])));
        }
        List<TopicScore> scores = Arrays.stream(Topic.values()).map(topic -> {
            int covered = coverage[topic.ordinal()].cardinality();
            return new TopicScore(topic, covered, percentage(covered, total));
        }).toList();
        int maximum = scores.stream().mapToInt(TopicScore::coveredWords).max().orElse(0);
        List<Topic> winners = scores.stream().filter(score -> maximum > 0 && score.coveredWords() == maximum)
                .map(TopicScore::topic).toList();
        return new AnalysisResult(total, statistics, scores, winners);
    }

    /** Computes a finite percentage even when there are no admissible windows. */
    private static double percentage(int numerator, int denominator) {
        return denominator == 0 ? 0 : numerator * 100.0 / denominator;
    }
}
