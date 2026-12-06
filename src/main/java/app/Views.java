package app;

import app.Database.*;
import model.Question;
import model.MultipleChoiceQuestion;
import model.TrueOrFalseQuestion;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class Views {
    final Server app;
    final Auth.Session session;
    final User user;
    Views(Server app, Auth.Session session) { this.app=app; this.session=session; this.user=app.user(session); }
    static String e(Object value) {
        return String.valueOf(value == null ? "" : value).replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");
    }
    static String shell(String title, String body) {
        return "<!doctype html><html lang='en'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>"
            + e(title) + " · Group 6 Quiz</title><link rel='stylesheet' href='/style.css'><script defer src='/app.js'></script></head><body>" + body + "</body></html>";
    }
    static String error(String text) {
        return shell("Please check", "<main class='auth-wrap'><section class='card'><span class='brand'>G6 / QUIZ</span><h1>Let’s check that.</h1><p>"
            + e(text) + "</p><button type='button' data-back>Go back</button> <a class='button secondary' href='/'>Dashboard</a></section></main>");
    }
    String hidden(String name, String value) { return "<input type='hidden' name='"+e(name)+"' value='"+e(value)+"'>"; }
    String form(String path) { return "<form method='post' action='"+path+"'>"+hidden("csrf",session.csrf); }
    String field(String label, String name, String value, String type, String extra) {
        return "<label>"+label+"<input name='"+name+"' type='"+type+"' value='"+e(value)+"' "+extra+"></label>";
    }
    String page(String path, Map<String,String> p) {
        if (path.equals("/setup")) {
            if (!app.db.state.users.isEmpty() || !app.setupToken.equals(p.get("token"))) throw new Server.HttpError(403,"Use the one-time setup link printed in the server console.");
            return auth("Create your workspace", "Set up the first teacher administrator.", "/setup", true, hidden("token",p.get("token")));
        }
        if (path.equals("/login") || (path.equals("/") && user == null))
            return auth("Welcome back.", "Sign in to your classroom.", "/login", false, "");
        if (path.equals("/register")) return auth("Your next chapter.", "Create your student account and start learning.", "/register", true, "");
        app.requireUser(session);
        String content = switch(path) {
            case "/" -> dashboard();
            case "/new" -> { if (!Server.staff(user)) throw new Server.HttpError(403,"Teacher access required."); yield newQuiz(); }
            case "/edit" -> edit(p);
            case "/attempt" -> attempt(p.get("id"));
            case "/results" -> results();
            case "/accounts" -> accounts();
            case "/account" -> account(p);
            default -> throw new Server.HttpError(404,"Page not found.");
        };
        String role = user.role().equals("ADMIN") ? "Administrator" : Server.staff(user) ? "Teacher" : "Student";
        return shell("Dashboard", "<div class='workspace'><aside><a class='brand' href='/'>G6<span>QUIZ STUDIO</span></a><div class='workspace-label'>YOUR WORKSPACE</div>"
            + nav("/", "Overview",path) + nav("/results",Server.staff(user)?"Results & reports":"My results",path)
            + (user.role().equals("ADMIN") ? nav("/accounts","Teacher accounts",path) : "")
            + nav("/account","My account",path)
            + "<div class='sidebar-bottom'><div class='avatar'>"+e(user.name().substring(0,1).toUpperCase(Locale.ROOT))+"</div><strong>"+e(user.name())+"</strong><small>"+role+"</small>"
            + form("/logout")+"<button class='link-button'>Sign out</button></form></div></aside><div class='main'><header><span>Online Quiz System</span><span class='role'>"+role+" workspace</span>"+form("/logout")+"<button class='link-button mobile-logout'>Sign out</button></form></header><main>"+content
            +"</main><footer>Group 6 · PL2102 Object Oriented Programming</footer></div></div>");
    }
    String nav(String href,String label,String current) {
        return "<a class='nav "+(href.equals(current)?"active":"")+"' href='"+href+"'>"+label+"</a>";
    }
    String auth(String title,String subtitle,String action,boolean registration,String extra) {
        String body = "<div class='auth-layout'><section class='auth-story'><a class='brand' href='/'>G6<span>QUIZ STUDIO</span></a><div><p class='eyebrow'>A LITTLE FOCUS. A LOT OF POSSIBILITY.</p><h1>Make room<br>for your next<br><em>great idea.</em></h1><p>A classroom for curious minds.<br>Create, learn, and see how far you’ve come.</p></div><small>GROUP 6 · ONLINE QUIZ SYSTEM</small></section><main class='auth-main'><section class='auth-form'><p class='eyebrow'>WELCOME TO YOUR CLASSROOM</p><h1>"+title+"</h1><p class='muted'>"+subtitle+"</p>"
            + form(action)+extra+(registration?field("Full name","name","","text","required maxlength='80' autocomplete='name'"):"")
            + field("Email address","email","","email","required maxlength='160' autocomplete='email'")
            + field("Password","password","","password","required "+(registration?"minlength='12' autocomplete='new-password'":"autocomplete='current-password'")+" maxlength='128'")
            + (registration?"<small>Use at least 12 characters.</small>":"")
            + "<button class='wide'>"+(registration?"Create account":"Sign in")+" <span aria-hidden='true'>→</span></button></form>"
            + (action.equals("/setup")?"":registration?"<p>Already have an account? <a href='/login'>Sign in</a></p>":"<p>New student? <a href='/register'>Create an account</a></p>")
            + "</section></main></div>";
        return shell(title, body);
    }
    String heading(String eyebrow,String title,String text,String action) {
        return "<div class='page-heading'><div><p class='eyebrow'>"+eyebrow+"</p><h1>"+e(title)+"</h1><p class='muted'>"+e(text)+"</p></div>"+action+"</div>";
    }
    String dashboard() {
        boolean teacher = Server.staff(user);
        var quizzes = app.db.state.quizzes.values().stream().filter(q -> teacher ? user.role().equals("ADMIN") || q.owner.equals(user.id()) : q.published).toList();
        var attempts = app.db.state.attempts.values().stream().filter(a -> teacher ? quizzes.stream().anyMatch(q->q.id.equals(a.quiz)) : a.user.equals(user.id())).toList();
        long completed = attempts.stream().filter(a->a.submitted!=0).count();
        String body = heading(teacher?"TEACH. INSPIRE. REPEAT.":"YOUR LEARNING, IN MOTION.",
            "Hello, "+user.name().split(" ")[0]+".", teacher?"A clear view of your classroom, all in one place.":"Ready for your next challenge? Pick a quiz and make it count.",
            teacher?"<a class='button' href='/new'>+ Create a quiz</a>":"");
        body += "<div class='stats'>"+stat(teacher?"Total quizzes":"Available quizzes",quizzes.size(),"Your classroom")
            +stat(teacher?"Published":"Completed",teacher?quizzes.stream().filter(q->q.published).count():completed,teacher?"Ready for students":"Keep moving forward")
            +stat(teacher?"Submissions":"In progress",teacher?completed:attempts.stream().filter(a->a.submitted==0).count(),teacher?"Learning in action":"Your next step")+"</div>";
        body += "<div class='section-heading'><h2>"+(teacher?"Your quizzes":"Explore quizzes")+"</h2><span class='muted'>"+quizzes.size()+" quizzes</span></div><div class='quiz-grid'>";
        if (quizzes.isEmpty()) body += "<section class='card empty'><h2>"+(teacher?"Your first quiz starts here.":"Something good is on the way.")+"</h2><p>"+(teacher?"Create a quiz, add your questions, then publish it for your students.":"Your teacher’s published quizzes will appear here.")+"</p></section>";
        for (Quiz q:quizzes) {
            Attempt a=attempts.stream().filter(x->x.quiz.equals(q.id) && x.user.equals(user.id())).findFirst().orElse(null);
            body += "<article class='card quiz-card'><div class='card-top'><span class='subject'>QUIZ</span><span class='badge "+(q.published?"green":"")+"'>"+(q.published?"Published":"Draft")+"</span></div><h2>"+e(q.title)+"</h2><p class='description'>"+e(q.description)+"</p><div class='meta'><span>"+q.questions.size()+" questions</span><span>"+q.minutes+" min</span><span>"+q.questions.stream().mapToInt(Question::getPoints).sum()+" points</span></div><div class='card-action'>";
            if(teacher) body+="<a href='/edit?id="+q.id+"'>Manage quiz <span aria-hidden='true'>→</span></a>";
            else if(a!=null) body+="<a href='/attempt?id="+a.id+"'>"+(a.submitted==0?"Resume quiz":"View result")+" <span aria-hidden='true'>→</span></a>";
            else body+=form("/start")+hidden("id",q.id)+"<p class='muted small'>One attempt · "+q.pass+"% to pass</p><button>Start quiz →</button></form>";
            body+="</div></article>";
        }
        return body+"</div>";
    }
    String stat(String name,long value,String hint) {return "<section class='card stat'><span>"+name+"</span><strong>"+value+"</strong><small>"+hint+"</small></section>";}
    String quizFields(Quiz q) {
        return field("Quiz title","title",q==null?"":q.title,"text","required maxlength='120' placeholder='e.g. Introduction to OOP'")
            +"<label>Description<textarea name='description' maxlength='600' rows='3' placeholder='What will your students practice?'>"+e(q==null?"":q.description)+"</textarea></label><div class='two-col'>"
            +field("Time limit (minutes)","minutes",q==null?"15":""+q.minutes,"number","required min='1' max='180'")
            +field("Passing score (%)","pass",q==null?"75":""+q.pass,"number","required min='1' max='100'")+"</div>";
    }
    String newQuiz() {
        return heading("QUIZ BUILDER","Create something worth learning.","Start with the basics. Add your questions next.","")
            +"<section class='card narrow'>"+form("/quiz/create")+quizFields(null)+"<button>Create quiz</button></form></section>";
    }
    String edit(Map<String,String> p) {
        Quiz q = app.owned(p.get("id"),user);
        String out=heading(q.published?"PUBLISHED QUIZ":"DRAFT QUIZ",q.title,"Students get one attempt. Existing attempts keep their original questions.",
            form("/quiz/publish")+hidden("id",q.id)+"<button>"+(q.published?"Unpublish to edit":"Publish quiz")+"</button></form>");
        if(q.published) return out+"<section class='card'><h2>Your quiz is live.</h2><p>Students can find it on their dashboard. Unpublish it to change settings or questions.</p><a href='/results'>View results →</a></section>"+questionList(q);
        Question edit=null;
        String index=p.getOrDefault("question","");
        if(!index.isEmpty()) edit=q.questions.get(Server.number(p,"question",0,q.questions.size()-1));
        out+="<div class='builder'><section><div class='card'>"+form("/quiz/settings")+hidden("id",q.id)+"<h2>Quiz settings</h2>"+quizFields(q)+"<button class='secondary'>Save settings</button></form></div>"+questionList(q)+"</section>";
        out+="<section class='card question-editor'><h2>"+(edit==null?"Add a question":"Edit question")+"</h2>"+form("/question")+hidden("id",q.id)+hidden("index",index)
            +"<label>Question type<select name='type' id='question-type'><option value='MC'>Multiple choice</option><option value='TF' "+(edit instanceof TrueOrFalseQuestion?"selected":"")+">True or false</option></select></label>"
            +"<label>Question<textarea name='text' required maxlength='1000' rows='3'>"+e(edit==null?"":edit.getQuestionText())+"</textarea></label>"
            +"<div id='choice-fields'>";
        for(int i=0;i<4;i++) out+=field("Choice "+(char)('A'+i),"choice"+i,edit instanceof MultipleChoiceQuestion mc?mc.getChoices()[i].substring(3):"","text","maxlength='300' data-choice");
        out+="</div><div class='two-col'><label>Correct answer<select name='correct' id='correct-answer' data-selected='"+e(edit==null?"A":edit.getCorrectAnswer())+"'>";
        for(String answer:List.of("A","B","C","D","True","False"))out+="<option "+(edit!=null&&edit.getCorrectAnswer().equals(answer)?"selected":"")+">"+answer+"</option>";
        out+="</select></label>"+field("Points","points",edit==null?"10":""+edit.getPoints(),"number","min='1' max='100' required")+"</div><button>"+(edit==null?"Add question":"Save question")+"</button></form></section></div>";
        return out;
    }
    String questionList(Quiz q) {
        String out="<section class='card question-list'><h2>Questions <span class='count'>"+q.questions.size()+"</span></h2>";
        if(q.questions.isEmpty()) out+="<p class='muted'>Add your first question using the question editor.</p>";
        for(int i=0;i<q.questions.size();i++) {
            Question question=q.questions.get(i);
            out+="<div class='question-summary'><span class='number'>"+(i+1)+"</span><div><strong>"+e(question.getQuestionText())+"</strong><p class='muted small'>"+question.getQuestionType()+" · "+question.getPoints()+" points · Answer "+e(question.getCorrectAnswer())+"</p>";
            if(!q.published) out+="<div class='inline-actions'><a href='/edit?id="+q.id+"&question="+i+"'>Edit</a>"+form("/quiz/remove-question")+hidden("id",q.id)+hidden("index",""+i)+"<button class='link-button danger' data-confirm='Remove this question?'>Remove</button></form></div>";
            out+="</div></div>";
        }
        return out+"</section>";
    }
    String attempt(String id) {
        Attempt a=app.attempt(id,user);
        if(a.submitted!=0) {
            double percent=a.total==0?0:a.score*100.0/a.total;
            return heading("QUIZ COMPLETE",a.title,"Your answers have been submitted.","<a class='button secondary' href='/'>Back to overview</a>")
                +"<section class='card result-card'><span class='badge "+(percent>=a.pass?"green":"")+"'>"+(percent>=a.pass?"Passed":"Keep practicing")+"</span><h2>"+String.format(Locale.ROOT,"%.1f",percent)+"<span>%</span></h2><p>"+a.score+" of "+a.total+" points · Passing score "+a.pass+"%</p><p class='muted'>"+a.questions.size()+" questions · "+date(a.submitted)+"</p><p>Every attempt is a step forward.</p></section>";
        }
        if(!a.user.equals(user.id()))throw new Server.HttpError(403,"Results are available after the attempt finishes.");
        String out=heading("FOCUS MODE",a.title,"Select one answer per question. Your progress saves automatically.","")
            +"<div class='attempt-layout'><section>"+form("/submit")+hidden("id",a.id)+"<div id='attempt-form' data-deadline='"+a.deadline+"' data-server-now='"+System.currentTimeMillis()+"'>";
        for(int i=0;i<a.questions.size();i++) {
            Question q=a.questions.get(i);
            out+="<fieldset class='card answer-card'><legend>Question "+(i+1)+" <span class='muted'>/ "+a.questions.size()+"</span></legend><div class='question-title'><h2>"+e(q.getQuestionText())+"</h2><small>"+q.getPoints()+" points</small></div>";
            String[] choices=q instanceof MultipleChoiceQuestion mc?mc.getChoices():new String[]{"True","False"};
            for(int j=0;j<choices.length;j++) {
                String value=q instanceof MultipleChoiceQuestion?""+(char)('A'+j):choices[j];
                out+="<label class='answer'><input type='radio' name='answer"+i+"' value='"+value+"' "+(a.answers.get(i).equals(value)?"checked":"")+"><span>"+e(choices[j])+"</span></label>";
            }
            out+="</fieldset>";
        }
        out+="</div><button id='submit-quiz' data-confirm='Submit your answers? You cannot change them after submission.'>Submit quiz →</button></form></section><section class='card attempt-status'><p class='eyebrow'>TIME REMAINING</p><strong id='timer' aria-live='off'>--:--</strong><p id='progress'></p><progress id='progress-bar' max='"+a.questions.size()+"' value='0'></progress><p class='small muted' id='save-status' role='status'>Ready. Answers save as you go.</p><p class='small'>The quiz submits automatically when time runs out.</p></section></div>";
        return out;
    }
    List<Attempt> visibleResults() {
        return app.db.state.attempts.values().stream().filter(a->a.submitted!=0)
            .filter(a->a.user.equals(user.id()) || Server.staff(user) && (user.role().equals("ADMIN") || app.quiz(a.quiz).owner.equals(user.id())))
            .sorted(Comparator.comparingLong((Attempt a)->a.submitted).reversed()).toList();
    }
    String results() {
        String out=heading("PROGRESS YOU CAN SEE",Server.staff(user)?"Results & reports":"My results","Completed attempts, with scores calculated on the server.",
            Server.staff(user)?"<a class='button secondary' href='/export'>Export CSV</a>":"");
        var results=visibleResults();
        if(results.isEmpty())return out+"<section class='card empty'><h2>A fresh start.</h2><p>Completed quiz results will appear here.</p></section>";
        out+="<section class='card table-card'><div class='table-scroll'><table><thead><tr><th>Student</th><th>Quiz</th><th>Score</th><th>Result</th><th>Submitted (UTC)</th><th></th></tr></thead><tbody>";
        for(Attempt a:results) {
            double percent=a.score*100.0/a.total;
            out+="<tr><td>"+e(app.db.state.users.get(a.user).name())+"</td><td>"+e(a.title)+"</td><td>"+a.score+"/"+a.total+" <small>("+String.format(Locale.ROOT,"%.1f",percent)+"%)</small></td><td><span class='badge "+(percent>=a.pass?"green":"")+"'>"+(percent>=a.pass?"Passed":"Below target")+"</span></td><td>"+date(a.submitted)+"</td><td><a href='/attempt?id="+a.id+"'>View</a></td></tr>";
        }
        return out+"</tbody></table></div></section>";
    }
    String csv() {
        if(!Server.staff(user))throw new Server.HttpError(403,"Teacher access required.");
        StringBuilder out=new StringBuilder("Student,Email,Quiz,Score,Total,Percentage,Submitted UTC\r\n");
        for(Attempt a:visibleResults()) {
            User student=app.db.state.users.get(a.user);
            out.append(csvCell(student.name())).append(',').append(csvCell(student.email())).append(',').append(csvCell(a.title)).append(',')
                .append(a.score).append(',').append(a.total).append(',').append(String.format(Locale.ROOT,"%.2f",a.score*100.0/a.total)).append(',').append(date(a.submitted)).append("\r\n");
        }
        return out.toString();
    }
    static String csvCell(String s) {
        if(s.stripLeading().matches("^[=+@\\-].*") || s.startsWith("\t") || s.startsWith("\r"))s="'"+s;
        return "\""+s.replace("\"","\"\"")+"\"";
    }
    static String date(long millis) {return DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(millis));}
    String accounts() {
        if(!user.role().equals("ADMIN"))throw new Server.HttpError(403,"Administrator access required.");
        String out=heading("YOUR TEACHING TEAM","Teacher accounts","Teachers manage their own quizzes. Student accounts are created from the sign-in page.","")
            +"<div class='builder'><section class='card'><h2>Teaching team</h2>";
        for(User u:app.db.state.users.values())if(Server.staff(u))out+="<div class='question-summary'><div><strong>"+e(u.name())+"</strong><p class='muted'>"+e(u.email())+" · "+u.role()+"</p></div></div>";
        return out+"</section><section class='card'><h2>Add a teacher</h2>"+form("/teacher")+field("Full name","name","","text","required maxlength='80'")
            +field("Email","email","","email","required maxlength='160'")+field("Initial password","password","","password","required minlength='12' maxlength='128' autocomplete='new-password'")
            +"<p class='small muted'>Give the initial password to the teacher privately. They can change it in My account.</p><button>Create teacher</button></form></section></div>";
    }
    String account(Map<String,String> p) {
        return heading("ACCOUNT SETTINGS","My account",user.email(),"")+(p.containsKey("changed")?"<p class='notice'>Password updated. Your other sessions have been signed out.</p>":"")
            +"<section class='card narrow'><h2>Change password</h2>"+form("/password")
            +field("Current password","current","","password","required autocomplete='current-password'")
            +field("New password","password","","password","required minlength='12' maxlength='128' autocomplete='new-password'")
            +"<button>Update password</button></form></section>";
    }
}
