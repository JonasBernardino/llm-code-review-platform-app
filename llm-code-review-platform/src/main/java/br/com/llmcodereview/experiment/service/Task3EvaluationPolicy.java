package br.com.llmcodereview.experiment.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Evaluation contract used by the paper for review-comment generation. */
public final class Task3EvaluationPolicy {
    public static final String VERSION = "task3-paper-v1";
    public static final String LEGACY = "task3-legacy-strict-v1";

    private Task3EvaluationPolicy() {
    }

    public static void validateItem(JsonNode item, Path source) {
        if (item == null || !item.isObject()) {
            throw invalid(source, "dataset item must be a JSON object");
        }
        if (!item.path("merged").isBoolean() || item.path("merged").asBoolean()) {
            throw invalid(source, "Task 3 requires merged=false");
        }
        JsonNode comments = item.get("review_comment");
        if (comments == null || !comments.isArray() || comments.isEmpty()) {
            throw invalid(source, "review_comment must be a non-empty array");
        }
        for (JsonNode comment : comments) {
            if (!comment.isTextual()) {
                throw invalid(source, "review_comment must contain only strings");
            }
        }
    }

    private static IllegalArgumentException invalid(Path source, String reason) {
        return new IllegalArgumentException("Invalid Task 3 item " + source + ": " + reason);
    }

    /** Matches rouge_score.tokenize.tokenize(..., nltk.stem.PorterStemmer()). */
    static List<String> rougeTokens(String text) {
        String normalized = (text == null ? "" : text).toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ");
        NltkPorterStemmer stemmer = new NltkPorterStemmer();
        List<String> tokens = new ArrayList<>();
        for (String token : normalized.trim().split("\\s+")) {
            if (!token.isEmpty()) {
                tokens.add(token.length() > 3 ? stemmer.stem(token) : token);
            }
        }
        return tokens;
    }

    /** Port of NLTK's default PorterStemmer mode used by rouge-score 0.1.2. */
    private static final class NltkPorterStemmer {
        private static final Map<String, String> IRREGULAR = Map.ofEntries(
                Map.entry("sky", "sky"), Map.entry("skies", "sky"), Map.entry("dying", "die"),
                Map.entry("lying", "lie"), Map.entry("tying", "tie"), Map.entry("news", "news"),
                Map.entry("innings", "inning"), Map.entry("inning", "inning"),
                Map.entry("outings", "outing"), Map.entry("outing", "outing"),
                Map.entry("cannings", "canning"), Map.entry("canning", "canning"),
                Map.entry("howe", "howe"), Map.entry("proceed", "proceed"),
                Map.entry("exceed", "exceed"), Map.entry("succeed", "succeed"));

        String stem(String input) {
            String word = input.toLowerCase(Locale.ROOT);
            if (IRREGULAR.containsKey(word)) return IRREGULAR.get(word);
            if (word.length() <= 2) return word;
            word = step1a(word);
            word = step1b(word);
            word = step1c(word);
            word = step2(word);
            word = step3(word);
            word = step4(word);
            word = step5a(word);
            return step5b(word);
        }

        private String step1a(String word) {
            if (word.endsWith("ies") && word.length() == 4) return replace(word, "ies", "ie");
            if (word.endsWith("sses")) return replace(word, "sses", "ss");
            if (word.endsWith("ies")) return replace(word, "ies", "i");
            if (word.endsWith("ss")) return word;
            if (word.endsWith("s")) return replace(word, "s", "");
            return word;
        }

        private String step1b(String word) {
            if (word.endsWith("ied")) return replace(word, "ied", word.length() == 4 ? "ie" : "i");
            if (word.endsWith("eed")) {
                String stem = replace(word, "eed", "");
                return measure(stem) > 0 ? stem + "ee" : word;
            }
            String stem = null;
            for (String suffix : List.of("ed", "ing")) {
                if (word.endsWith(suffix)) {
                    String candidate = replace(word, suffix, "");
                    if (containsVowel(candidate)) {
                        stem = candidate;
                        break;
                    }
                }
            }
            if (stem == null) return word;
            if (stem.endsWith("at")) return stem + "e";
            if (stem.endsWith("bl")) return stem + "e";
            if (stem.endsWith("iz")) return stem + "e";
            if (endsDoubleConsonant(stem) && "lsz".indexOf(stem.charAt(stem.length() - 1)) < 0) {
                return stem.substring(0, stem.length() - 1);
            }
            if (measure(stem) == 1 && endsCvc(stem)) return stem + "e";
            return stem;
        }

        private String step1c(String word) {
            if (!word.endsWith("y")) return word;
            String stem = replace(word, "y", "");
            return stem.length() > 1 && isConsonant(stem, stem.length() - 1) ? stem + "i" : word;
        }

        private String step2(String word) {
            if (word.endsWith("alli")) {
                String stem = replace(word, "alli", "");
                if (measure(stem) > 0) return step2(stem + "al");
            }
            String[][] rules = {
                    {"ational", "ate"}, {"tional", "tion"}, {"enci", "ence"}, {"anci", "ance"},
                    {"izer", "ize"}, {"bli", "ble"}, {"alli", "al"}, {"entli", "ent"},
                    {"eli", "e"}, {"ousli", "ous"}, {"ization", "ize"}, {"ation", "ate"},
                    {"ator", "ate"}, {"alism", "al"}, {"iveness", "ive"}, {"fulness", "ful"},
                    {"ousness", "ous"}, {"aliti", "al"}, {"iviti", "ive"}, {"biliti", "ble"},
                    {"fulli", "ful"}
            };
            for (String[] rule : rules) {
                if (word.endsWith(rule[0])) {
                    String stem = replace(word, rule[0], "");
                    return measure(stem) > 0 ? stem + rule[1] : word;
                }
            }
            if (word.endsWith("logi")) {
                String stem = replace(word, "logi", "");
                return measure(word.substring(0, word.length() - 3)) > 0 ? stem + "log" : word;
            }
            return word;
        }

        private String step3(String word) {
            String[][] rules = {
                    {"icate", "ic"}, {"ative", ""}, {"alize", "al"}, {"iciti", "ic"},
                    {"ical", "ic"}, {"ful", ""}, {"ness", ""}
            };
            for (String[] rule : rules) {
                if (word.endsWith(rule[0])) {
                    String stem = replace(word, rule[0], "");
                    return measure(stem) > 0 ? stem + rule[1] : word;
                }
            }
            return word;
        }

        private String step4(String word) {
            for (String suffix : List.of("al", "ance", "ence", "er", "ic", "able", "ible", "ant",
                    "ement", "ment", "ent")) {
                if (word.endsWith(suffix)) {
                    String stem = replace(word, suffix, "");
                    return measure(stem) > 1 ? stem : word;
                }
            }
            if (word.endsWith("ion")) {
                String stem = replace(word, "ion", "");
                return measure(stem) > 1 && !stem.isEmpty()
                        && "st".indexOf(stem.charAt(stem.length() - 1)) >= 0 ? stem : word;
            }
            for (String suffix : List.of("ou", "ism", "ate", "iti", "ous", "ive", "ize")) {
                if (word.endsWith(suffix)) {
                    String stem = replace(word, suffix, "");
                    return measure(stem) > 1 ? stem : word;
                }
            }
            return word;
        }

        private String step5a(String word) {
            if (!word.endsWith("e")) return word;
            String stem = replace(word, "e", "");
            if (measure(stem) > 1) return stem;
            if (measure(stem) == 1 && !endsCvc(stem)) return stem;
            return word;
        }

        private String step5b(String word) {
            return word.endsWith("ll") && measure(word.substring(0, word.length() - 1)) > 1
                    ? word.substring(0, word.length() - 1) : word;
        }

        private boolean isConsonant(String word, int index) {
            char value = word.charAt(index);
            if ("aeiou".indexOf(value) >= 0) return false;
            if (value != 'y') return true;
            boolean negate = false;
            while (index > 0 && word.charAt(index) == 'y') {
                negate = !negate;
                index--;
            }
            return ("aeiou".indexOf(word.charAt(index)) < 0) != negate;
        }

        private int measure(String stem) {
            int count = 0;
            boolean previousVowel = false;
            for (int i = 0; i < stem.length(); i++) {
                boolean vowel = !isConsonant(stem, i);
                if (!vowel && previousVowel) count++;
                previousVowel = vowel;
            }
            return count;
        }

        private boolean containsVowel(String stem) {
            for (int i = 0; i < stem.length(); i++) if (!isConsonant(stem, i)) return true;
            return false;
        }

        private boolean endsDoubleConsonant(String word) {
            int length = word.length();
            return length >= 2 && word.charAt(length - 1) == word.charAt(length - 2)
                    && isConsonant(word, length - 1);
        }

        private boolean endsCvc(String word) {
            int length = word.length();
            if (length >= 3) {
                char last = word.charAt(length - 1);
                return isConsonant(word, length - 3) && !isConsonant(word, length - 2)
                        && isConsonant(word, length - 1) && "wxy".indexOf(last) < 0;
            }
            return length == 2 && !isConsonant(word, 0) && isConsonant(word, 1);
        }

        private String replace(String word, String suffix, String replacement) {
            return word.substring(0, word.length() - suffix.length()) + replacement;
        }
    }
}
