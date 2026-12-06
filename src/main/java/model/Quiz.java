package model;

import java.util.ArrayList;
import java.util.List;

public class Quiz {
    private String quizTitle;
    private List<Question> questions;

    public Quiz(String quizTitle) {
        this.quizTitle = quizTitle;
        this.questions = new ArrayList<>();
    }

    public void addQuestion(Question q) { questions.add(q); }
    public List<Question> getQuestions() { return questions; }
    public String getQuizTitle() { return quizTitle; }

    public int getTotalPoints() {
        return questions.stream().mapToInt(Question::getPoints).sum();
    }
}
