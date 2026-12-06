package app;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.util.stream.*;

public final class IntegrationTest {
    static String base;
    static int checks;
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        System.out.println("PASS " + message); checks++;
    }
    static final class Browser {
        final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        String csrf;
        HttpResponse<String> get(String path) throws Exception {
            var r=http.send(HttpRequest.newBuilder(URI.create(base+path)).GET().build(),HttpResponse.BodyHandlers.ofString());
            Matcher token=Pattern.compile("name='csrf' value='([^']+)'").matcher(r.body());
            if(token.find())csrf=token.group(1);
            return r;
        }
        HttpResponse<String> post(String path, String... pairs) throws Exception {
            Map<String,String> values=new LinkedHashMap<>();
            values.put("csrf",csrf);
            for(int i=0;i<pairs.length;i+=2)values.put(pairs[i],pairs[i+1]);
            String body=values.entrySet().stream().map(e->encode(e.getKey())+"="+encode(e.getValue())).collect(Collectors.joining("&"));
            return http.send(HttpRequest.newBuilder(URI.create(base+path)).header("Content-Type","application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
        }
        static String encode(String s) {return URLEncoder.encode(s,java.nio.charset.StandardCharsets.UTF_8);}
        String location(HttpResponse<String> response) {
            if (response.statusCode()!=303) System.err.println(response.statusCode()+" "+response.body());
            check(response.statusCode()==303,"form submitted successfully");
            return response.headers().firstValue("location").orElseThrow();
        }
    }
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("group6-quiz-test-");
        Server app=new Server(dir);
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",app::handle);
        ExecutorService executor=Executors.newFixedThreadPool(4);
        server.setExecutor(executor);server.start();
        base="http://127.0.0.1:"+server.getAddress().getPort();
        try {
            Browser admin=new Browser(), student=new Browser(), other=new Browser(), teacher=new Browser();
            admin.get("/setup?token="+app.setupToken);
            check(admin.post("/setup","token","wrong","name","Admin","email","admin@example.test","password","LongTestPassword123").statusCode()==403,"setup requires private token");
            admin.location(admin.post("/setup","token",app.setupToken,"name","Demo Teacher","email","admin@example.test","password","LongTestPassword123"));
            check(admin.get("/").body().contains("Administrator workspace"),"administrator dashboard");
            check(admin.get("/setup?token="+app.setupToken).statusCode()==403,"setup closes permanently after first admin");
            check(!app.db.state.users.values().iterator().next().password().contains("LongTestPassword123"),"password stored as salted hash");
            admin.location(admin.post("/teacher","name","Second Teacher","email","teacher@example.test","password","TeacherPassword123"));
            teacher.get("/login");
            teacher.location(teacher.post("/login","email","teacher@example.test","password","TeacherPassword123"));
            teacher.get("/");
            check(teacher.get("/accounts").statusCode()==403,"teacher cannot create teachers");
            String edit=admin.location(admin.post("/quiz/create","title","OOP Foundations","description","Practice abstraction and inheritance.","minutes","1","pass","75"));
            String id=edit.split("=")[1];
            check(admin.post("/quiz/publish","id",id).statusCode()==400,"empty quiz cannot publish");
            check(teacher.get(edit).statusCode()==403,"teacher cannot edit another teacher's quiz");
            admin.location(admin.post("/question","id",id,"type","MC","text","Which keyword creates a subclass?","points","10","correct","B",
                "choice0","implements","choice1","extends","choice2","private","choice3","static"));
            admin.location(admin.post("/question","id",id,"type","TF","text","An abstract class can be instantiated directly.","points","5","correct","False"));
            admin.location(admin.post("/quiz/publish","id",id));
            check(admin.post("/quiz/settings","id",id,"title","Changed","description","","minutes","2","pass","75").statusCode()==400,"published quizzes cannot change");
            student.get("/register");
            student.location(student.post("/register","name","Demo Student","email","student@example.test","password","StudentPassword123","role","ADMIN"));
            check(student.get("/").body().contains("Student workspace"),"registration cannot elevate role");
            check(student.post("/quiz/create","title","Attack","minutes","1","pass","75").statusCode()==403,"student cannot create quizzes");
            check(student.get(edit).statusCode()==403,"student cannot access answer keys");
            check(student.get("/export").statusCode()==403,"student cannot export class results");
            String attempt=student.location(student.post("/start","id",id));
            String aid=attempt.split("=")[1];
            String body=student.get(attempt).body();
            check(body.contains("answer0")&&!body.contains("Correct answer"),"student sees answer options without key");
            check(student.post("/save","id",aid,"csrf","wrong","answer0","B").statusCode()==403,"CSRF rejected");
            check(student.post("/save","id",aid,"answer0","B").statusCode()==200,"answers autosave");
            check(student.get(attempt).body().contains("value='B' checked"),"refresh restores saved choice");
            check(student.location(student.post("/start","id",id)).equals(attempt),"repeat start resumes original attempt");
            // An edit replaces a question object while the attempt holds its original question snapshot.
            admin.location(admin.post("/quiz/publish","id",id));
            admin.location(admin.post("/question","id",id,"index","0","type","TF","text","Edited question","points","100","correct","True"));
            student.location(student.post("/submit","id",aid,"answer0","B"));
            check(student.get(attempt).body().contains("10 of 15 points"),"mixed weights and blank False answer score correctly against snapshot");
            student.location(student.post("/submit","id",aid,"answer0","A","answer1","False"));
            check(student.get(attempt).body().contains("10 of 15 points"),"repeated submit cannot change score");
            check(admin.get("/export").body().contains("Demo Student"),"teacher CSV export includes completed result");
            other.get("/register");
            other.location(other.post("/register","name","Other Student","email","other@example.test","password","OtherPassword123"));
            other.get("/");
            check(other.get(attempt).statusCode()==403,"another student cannot see a result");
            admin.location(admin.post("/quiz/publish","id",id));
            String timed=other.location(other.post("/start","id",id));
            String tid=timed.split("=")[1];
            other.get(timed);
            check(other.post("/save","id",tid,"answer0","True").statusCode()==200,"timed attempt saves progress");
            app.db.state.attempts.get(tid).deadline=System.currentTimeMillis()-1;
            app.expireAttempts();
            check(other.get(timed).body().contains("100 of 105 points"),"server timeout grades last saved answers");
            other.location(other.post("/submit","id",tid,"answer0","","answer1","False"));
            check(other.get(timed).body().contains("100 of 105 points"),"late answers do not modify timeout result");
            check(Views.e("<script>").equals("&lt;script&gt;"),"HTML output is escaped");
            check(Views.csvCell("=CMD()").startsWith("\"'"),"CSV formulas neutralized");
            check(new model.TrueOrFalseQuestion("x",false,5).checkAnswer("")==false,"blank false regression");
            check(!new model.MultipleChoiceQuestion("x",new String[]{"a"},"A",1).checkAnswer(null),"null answer regression");
            check(new strategy.PercentageScoring().scoreQuiz("a",1,2,10,15).getPercentage()==50,"percentage strategy units");
            // Reload actual disk state after releasing the process lock.
            app.db.close();
            try(Database reloaded=new Database(dir)) {
                check(reloaded.state.users.size()==4,"accounts survive restart");
                check(reloaded.state.attempts.get(aid).score==10,"results survive restart");
                check(reloaded.state.quizzes.get(id).questions.size()==2,"questions survive restart");
            }
            System.out.println("SUCCESS: "+checks+" checks");
        } finally {server.stop(0);executor.shutdownNow();}
    }
}
