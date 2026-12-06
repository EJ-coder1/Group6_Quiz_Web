package model;

public class ScoreRecord {
    private String studentName;
    private int score;
    private int totalPoints;
    private double percentage;

    public ScoreRecord(String studentName, int score, int totalPoints) {
        this(studentName, score, totalPoints, totalPoints > 0 ? score * 100.0 / totalPoints : 0);
    }

    public ScoreRecord(String studentName, int score, int totalPoints, double percentage) {
        this.studentName = studentName;
        this.score = score;
        this.totalPoints = totalPoints;
        this.percentage = percentage;
    }

    public String getStudentName() { return studentName; }
    public int getScore()          { return score; }
    public int getTotalPoints()    { return totalPoints; }
    public double getPercentage()  { return percentage; }
    public String getRemarks()     { return percentage >= 75 ? "PASSED" : "FAILED"; }

    @Override
    public String toString() {
        return studentName + " | Score: " + score + "/" + totalPoints +
               " (" + String.format("%.1f", percentage) + "%) | " + getRemarks();
    }
}
