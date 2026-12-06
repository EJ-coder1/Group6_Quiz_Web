package strategy;

import model.ScoreRecord;

public interface ScoringStrategy {
    int computeScore(int correctAnswers, int totalQuestions, int pointsPerQuestion);
    ScoreRecord scoreQuiz(String studentName, int correctAnswers, int totalQuestions,
                          int earnedPoints, int totalPoints);
    String getLabel();
}
