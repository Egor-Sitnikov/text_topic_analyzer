package ru.coursework.analyzer.core;

import org.tartarus.snowball.ext.russianStemmer;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.concurrent.CancellationException;

/** Shared Unicode tokenization and optional Russian Snowball stemming (not lemmatization). */
final class TextNormalization {
    private static final Pattern WORD = Pattern.compile("\\p{L}[\\p{L}\\p{M}]*");
    private static final Pattern SENTENCE = Pattern.compile("[.!?]");

    /** Prevents instantiation of stateless helpers. */
    private TextNormalization() { }

    /** Holds token strings and their monotonically increasing sentence identifiers. */
    record Tokens(List<String> words, List<Integer> sentences) { }

    /** Applies compatibility composition, locale-neutral case folding and yo folding. */
    static String normalize(String text) {
        checkCancellation();
        String result = Normalizer.normalize(Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT), Normalizer.Form.NFC).replace('ё', 'е');
        checkCancellation();
        return result;
    }

    /** Splits letter/combining-mark words and retains sentence barriers between words. */
    static Tokens tokenize(String text, boolean stemming) {
        String normalized = normalize(text);
        var matcher = WORD.matcher(normalized);
        var words = new ArrayList<String>();
        var sentences = new ArrayList<Integer>();
        // Snowball is mutable: one instance per call, never shared across analysis threads.
        var stemmer = stemming ? new russianStemmer() : null;
        int previous = 0;
        int sentence = 0;
        while (matcher.find()) {
            checkCancellation();
            if (SENTENCE.matcher(normalized.substring(previous, matcher.start())).find()) sentence++;
            String word = matcher.group();
            if (stemmer != null) {
                stemmer.setCurrent(word);
                stemmer.stem();
                word = stemmer.getCurrent();
            }
            words.add(word);
            sentences.add(sentence);
            previous = matcher.end();
        }
        return new Tokens(List.copyOf(words), List.copyOf(sentences));
    }

    /** Validates a dictionary phrase and returns its normalized matching tokens. */
    static List<String> expression(String text, boolean stemming) {
        Tokens tokens = tokenize(text, stemming);
        if (tokens.words().isEmpty() || tokens.words().size() > 12 || SENTENCE.matcher(normalize(text)).find())
            throw new IllegalArgumentException("Выражение должно содержать от 1 до 12 слов без .!?");
        return tokens.words();
    }

    /** Propagates cooperative task cancellation without clearing the interruption flag. */
    static void checkCancellation() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Анализ отменён");
    }
}
