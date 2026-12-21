package com.shortlist.matching;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class TextSimilarityScorer {

    private static final Set<String> STOPWORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from",
            "has", "have", "had", "he", "in", "is", "it", "its", "of", "on",
            "or", "that", "the", "to", "was", "were", "will", "with", "this",
            "they", "their", "not", "but", "can", "we", "our", "you", "your",
            "all", "any", "more", "who", "into", "over", "such", "than", "then",
            "them", "these", "those", "using", "use", "used"
    );

    private final double weight;

    @Autowired
    public TextSimilarityScorer(ScoringProperties properties) {
        this(properties.getTextSimilarity());
    }

    public TextSimilarityScorer(double weight) {
        this.weight = weight;
    }

    public TfIdfCorpus buildCorpus(String jobText, List<String> allParsedResumeTexts) {
        List<List<String>> documents = new ArrayList<>();
        List<String> jobTokens = tokenize(jobText);
        documents.add(jobTokens);

        if (allParsedResumeTexts != null) {
            for (String resumeText : allParsedResumeTexts) {
                documents.add(tokenize(resumeText));
            }
        }

        int totalDocs = documents.size();
        Map<String, Integer> docFreq = new HashMap<>();
        for (List<String> tokens : documents) {
            Set<String> uniqueTerms = new HashSet<>(tokens);
            for (String term : uniqueTerms) {
                docFreq.merge(term, 1, Integer::sum);
            }
        }

        Map<String, Double> idf = new HashMap<>();
        for (Map.Entry<String, Integer> entry : docFreq.entrySet()) {
            double value = Math.log((1.0 + totalDocs) / (1.0 + entry.getValue())) + 1.0;
            idf.put(entry.getKey(), value);
        }

        Map<String, Double> jobVector = toTfIdfVector(jobTokens, idf);
        double jobNorm = l2Norm(jobVector);
        return new TfIdfCorpus(idf, jobVector, jobNorm);
    }

    public BigDecimal score(String resumeRawText, TfIdfCorpus corpus) {
        if (corpus == null || corpus.jobNorm() == 0.0 || resumeRawText == null || resumeRawText.isBlank()) {
            return SkillScoringSupport.round1(0.0);
        }
        List<String> resumeTokens = tokenize(resumeRawText);
        if (resumeTokens.isEmpty()) {
            return SkillScoringSupport.round1(0.0);
        }
        Map<String, Double> resumeVector = toTfIdfVector(resumeTokens, corpus.idf());
        double resumeNorm = l2Norm(resumeVector);
        if (resumeNorm == 0.0) {
            return SkillScoringSupport.round1(0.0);
        }

        double dot = 0.0;
        for (Map.Entry<String, Double> entry : resumeVector.entrySet()) {
            Double jobWeight = corpus.jobVector().get(entry.getKey());
            if (jobWeight != null) {
                dot += entry.getValue() * jobWeight;
            }
        }

        double cosine = dot / (corpus.jobNorm() * resumeNorm);
        double clamped = Math.max(0.0, Math.min(1.0, cosine));
        return SkillScoringSupport.round1(weight * clamped);
    }

    public BigDecimal score(String jobText, String resumeRawText, List<String> corpusResumeTexts) {
        TfIdfCorpus corpus = buildCorpus(jobText, corpusResumeTexts);
        return score(resumeRawText, corpus);
    }

    static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String[] rawTokens = text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        List<String> tokens = new ArrayList<>(rawTokens.length);
        for (String token : rawTokens) {
            if (!token.isEmpty() && !STOPWORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static Map<String, Double> toTfIdfVector(List<String> tokens, Map<String, Double> idf) {
        if (tokens.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> counts = new HashMap<>();
        for (String token : tokens) {
            counts.merge(token, 1, Integer::sum);
        }
        double length = tokens.size();
        Map<String, Double> vector = new HashMap<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            double termIdf = idf.getOrDefault(entry.getKey(), 1.0);
            double tf = entry.getValue() / length;
            vector.put(entry.getKey(), tf * termIdf);
        }
        return vector;
    }

    private static double l2Norm(Map<String, Double> vector) {
        double sumSq = 0.0;
        for (double value : vector.values()) {
            sumSq += value * value;
        }
        return Math.sqrt(sumSq);
    }

    public record TfIdfCorpus(Map<String, Double> idf, Map<String, Double> jobVector, double jobNorm) {
    }
}
