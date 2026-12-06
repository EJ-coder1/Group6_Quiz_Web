package model;

public class TrueOrFalseQuestion extends Question {
    private boolean correctAnswer; // true = "True", false = "False"

    public TrueOrFalseQuestion(String questionText, boolean correctAnswer, int points) {
        super(questionText, points);
        this.correctAnswer = correctAnswer;
    }

    @Override
    public boolean checkAnswer(String studentAnswer) {
        return studentAnswer != null && getCorrectAnswer().equalsIgnoreCase(studentAnswer.trim());
    }

    @Override
    public String getCorrectAnswer() {
        return correctAnswer ? "True" : "False";
    }

    @Override
    public String getQuestionType() { return "True or False"; }
}
