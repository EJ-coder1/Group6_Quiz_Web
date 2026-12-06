package model;

public class MultipleChoiceQuestion extends Question {
    private String[] choices;
    private String correctAnswer;

    public MultipleChoiceQuestion(String questionText, String[] choices,
                                   String correctAnswer, int points) {
        super(questionText, points);
        this.choices = choices;
        this.correctAnswer = correctAnswer.toUpperCase();
    }

    public String[] getChoices() { return choices; }

    @Override
    public boolean checkAnswer(String studentAnswer) {
        return studentAnswer != null && correctAnswer.equalsIgnoreCase(studentAnswer.trim());
    }

    @Override
    public String getCorrectAnswer() { return correctAnswer; }

    @Override
    public String getQuestionType() { return "Multiple Choice"; }
}
