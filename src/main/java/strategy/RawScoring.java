package strategy;

import model.ScoreRecord;

public class RawScoring implements ScoringStrategy {
    @Override
    public int computeScore(int correctAnswers, int totalQuestions, int pointsPerQuestion) {
        return correctAnswers * pointsPerQuestion;
    }

    @Override
    public ScoreRecord scoreQuiz(String studentName, int correctAnswers, int totalQuestions,
                                 int earnedPoints, int totalPoints) {
        return new ScoreRecord(studentName, earnedPoints, totalPoints);
    }

    @Override
    public String getLabel() { return "Raw Score"; }
}
