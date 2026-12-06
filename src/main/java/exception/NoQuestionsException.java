package exception;

public class NoQuestionsException extends RuntimeException {
    public NoQuestionsException() {
        super("The quiz has no questions. Please add questions before starting.");
    }
}
