package model;

import interfaces.Answerable;

public abstract class Question implements Answerable, java.io.Serializable {
    private String questionText;
    private int points;

    public Question(String questionText, int points) {
        this.questionText = questionText;
        this.points = points;
    }

    public String getQuestionText() { return questionText; }
    public int getPoints()          { return points; }
    public abstract String getQuestionType();
}
