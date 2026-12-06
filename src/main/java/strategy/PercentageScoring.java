package strategy;

import model.ScoreRecord;

public class PercentageScoring implements ScoringStrategy {
    @Override
    public int computeScore(int correctAnswers, int totalQuestions, int pointsPerQuestion) {
        if (totalQuestions == 0) return 0;
        return (int) Math.round((correctAnswers * 100.0) / totalQuestions);
    }

    @Override
    public ScoreRecord scoreQuiz(String studentName, int correctAnswers, int totalQuestions,
                                 int earnedPoints, int totalPoints) {
        double percentage = totalQuestions == 0 ? 0 : correctAnswers * 100.0 / totalQuestions;
        return new ScoreRecord(studentName, computeScore(correctAnswers, totalQuestions, 1), 100, percentage);
    }

    @Override
    public String getLabel() { return "Percentage Score"; }
}
