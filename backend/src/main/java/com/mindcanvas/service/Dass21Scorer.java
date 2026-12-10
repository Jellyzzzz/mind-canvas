package com.mindcanvas.service;

import com.mindcanvas.exception.InvalidRequestException;
import org.springframework.stereotype.Component;

/**
 * Deterministic DASS-21 scoring. Question numbers below are 1-based and refer
 * to the original questionnaire order, not Java array indexes.
 */
@Component
public class Dass21Scorer {

    public static final int QUESTION_COUNT = 21;
    public static final int MAX_SCORE = 42;

    private static final int[] DEPRESSION_QUESTIONS = {3, 5, 10, 13, 16, 17, 21};
    private static final int[] ANXIETY_QUESTIONS = {2, 4, 7, 9, 15, 19, 20};
    private static final int[] STRESS_QUESTIONS = {1, 6, 8, 11, 12, 14, 18};

    public Dass21Scores score(int[] answers) {
        if (answers == null || answers.length != QUESTION_COUNT) {
            throw new InvalidRequestException("必须提交恰好 21 个答案");
        }
        for (int answer : answers) {
            if (answer < 0 || answer > 3) {
                throw new InvalidRequestException("每个答案只能是 0、1、2 或 3");
            }
        }
        return new Dass21Scores(
                convert(sum(answers, DEPRESSION_QUESTIONS)),
                convert(sum(answers, ANXIETY_QUESTIONS)),
                convert(sum(answers, STRESS_QUESTIONS)));
    }

    private int sum(int[] answers, int[] questionNumbers) {
        int sum = 0;
        for (int questionNumber : questionNumbers) {
            sum += answers[questionNumber - 1];
        }
        return sum;
    }

    /** Stored scores are the DASS-42 equivalents: 2 x raw dimension sum. */
    private int convert(int rawDimensionSum) {
        return rawDimensionSum * 2;
    }

    public record Dass21Scores(int depressionScore, int anxietyScore, int stressScore) {
    }
}
