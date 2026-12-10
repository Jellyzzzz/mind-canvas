package com.mindcanvas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mindcanvas.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;

class Dass21ScorerTest {

    private final Dass21Scorer scorer = new Dass21Scorer();

    private static int[] answersWith(int questionNumber, int value) {
        int[] answers = new int[21];
        answers[questionNumber - 1] = value;
        return answers;
    }

    private static int[] allAnswers(int value) {
        int[] answers = new int[21];
        java.util.Arrays.fill(answers, value);
        return answers;
    }

    @Test
    void allZeroAnswersScoreZero() {
        Dass21Scorer.Dass21Scores scores = scorer.score(allAnswers(0));
        assertThat(scores.depressionScore()).isZero();
        assertThat(scores.anxietyScore()).isZero();
        assertThat(scores.stressScore()).isZero();
    }

    @Test
    void allThreeAnswersScoreFortyTwo() {
        Dass21Scorer.Dass21Scores scores = scorer.score(allAnswers(3));
        assertThat(scores.depressionScore()).isEqualTo(42);
        assertThat(scores.anxietyScore()).isEqualTo(42);
        assertThat(scores.stressScore()).isEqualTo(42);
    }

    @Test
    void questionThreeBelongsToDepression() {
        Dass21Scorer.Dass21Scores scores = scorer.score(answersWith(3, 2));
        assertThat(scores.depressionScore()).isEqualTo(4);
        assertThat(scores.anxietyScore()).isZero();
        assertThat(scores.stressScore()).isZero();
    }

    @Test
    void questionTwoBelongsToAnxiety() {
        Dass21Scorer.Dass21Scores scores = scorer.score(answersWith(2, 1));
        assertThat(scores.depressionScore()).isZero();
        assertThat(scores.anxietyScore()).isEqualTo(2);
        assertThat(scores.stressScore()).isZero();
    }

    @Test
    void questionOneBelongsToStress() {
        Dass21Scorer.Dass21Scores scores = scorer.score(answersWith(1, 3));
        assertThat(scores.depressionScore()).isZero();
        assertThat(scores.anxietyScore()).isZero();
        assertThat(scores.stressScore()).isEqualTo(6);
    }

    @Test
    void specSampleAnswersProduceTwentySixteenEighteen() {
        int[] answers = {0, 1, 2, 3, 0, 1, 2, 0, 1, 2, 3, 0, 1, 2, 0, 1, 2, 3, 0, 1, 2};
        Dass21Scorer.Dass21Scores scores = scorer.score(answers);
        assertThat(scores.depressionScore()).isEqualTo(20);
        assertThat(scores.anxietyScore()).isEqualTo(16);
        assertThat(scores.stressScore()).isEqualTo(18);
    }

    @Test
    void incompleteAnswersAreRejected() {
        assertThatThrownBy(() -> scorer.score(new int[20]))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void outOfRangeAnswersAreRejected() {
        assertThatThrownBy(() -> scorer.score(allAnswers(-1)))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> scorer.score(allAnswers(4)))
                .isInstanceOf(InvalidRequestException.class);
    }
}
