package app;

import app.Database.*;
import com.sun.net.httpserver.*;
import model.Question;
import model.MultipleChoiceQuestion;
import model.TrueOrFalseQuestion;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class Server {
    final Database db;
    final Map<String, Auth.Session> sessions = new HashMap<>();
    final Map<String, List<Long>> loginAttempts = new HashMap<>();
    final String setupToken = Auth.token();
    final boolean secure = System.getenv().getOrDefault("PUBLIC_URL", "").startsWith("https://");
    static final int MAX_BODY = 65536;

    public Server(Path directory) throws Exception { db = new Database(directory); }
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        Server app = new Server(Path.of(System.getenv().getOrDefault("DATA_DIR", "data")));
        HttpServer server = HttpServer.create(new InetSocketAddress(
            System.getenv().getOrDefault("HOST", "127.0.0.1"), port), 64);
        server.createContext("/", app::handle);
        server.setExecutor(Executors.newFixedThreadPool(12));
        server.start();
        System.out.println("Group 6 Quiz is running at http://localhost:" + port);
        if (app.db.state.users.isEmpty())
            System.out.println("Create the first administrator: http://localhost:" + port + "/setup?token=" + app.setupToken);
        Executors.newSingleThreadScheduledExecutor().scheduleAtFixedRate(app::expireAttempts, 1, 1, TimeUnit.SECONDS);
    }
    synchronized void expireAttempts() {
        byte[] before = null;
        try {
            boolean expired = db.state.attempts.values().stream().anyMatch(a -> a.submitted == 0 && a.deadline <= System.currentTimeMillis());
            if (!expired) return;
            before = db.snapshot();
            for (Attempt attempt : db.state.attempts.values())
                if (attempt.submitted == 0 && attempt.deadline <= System.currentTimeMillis()) finish(attempt);
            db.save();
        } catch (Exception ex) {
            try { if (before != null) db.restore(before); } catch (Exception fatal) { throw new IllegalStateException(fatal); }
            System.err.println("Unable to save expired attempts: " + ex.getClass().getSimpleName());
        }
    }
    synchronized void handle(HttpExchange exchange) throws IOException {
        byte[] before = null;
        Auth.Session session = null;
        try {
            headers(exchange);
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/health")) { send(exchange, 200, "text/plain", "ok"); return; }
            if (path.equals("/style.css") || path.equals("/app.js")) {
                try (var input = Server.class.getResourceAsStream(path)) {
                    if (input == null) throw new HttpError(404, "File not found.");
                    send(exchange, 200, path.endsWith("css") ? "text/css" : "application/javascript",
                         new String(input.readAllBytes(), StandardCharsets.UTF_8));
                }
                return;
            }
            sessions.entrySet().removeIf(e -> e.getValue().expires < System.currentTimeMillis());
            String cookie = exchange.getRequestHeaders().getFirst("Cookie");
            String sessionId = null;
            if (cookie != null) for (String part : cookie.split(";")) {
                if (part.trim().startsWith("g6session=")) sessionId = part.trim().substring(10);
            }
            if (sessionId != null && sessionId.startsWith("\"") && sessionId.endsWith("\"")) sessionId = sessionId.substring(1, sessionId.length() - 1);
            session = sessions.get(sessionId);
            if (session == null) {
                if (sessions.size() > 10000) throw new HttpError(503, "Please try again later.");
                session = new Auth.Session();
                sessionId = Auth.token();
                sessions.put(sessionId, session);
                cookie(exchange, sessionId);
            }
            Map<String,String> params = parse(exchange.getRequestURI().getRawQuery());
            if (exchange.getRequestMethod().equals("POST")) {
                if (!Objects.toString(exchange.getRequestHeaders().getFirst("Content-Type"), "").startsWith("application/x-www-form-urlencoded"))
                    throw new HttpError(415, "Unsupported form format.");
                byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
                if (body.length > MAX_BODY) throw new HttpError(413, "This form is too large.");
                params = parse(new String(body, StandardCharsets.UTF_8));
                if (!session.csrf.equals(params.get("csrf"))) throw new HttpError(403, "Your form expired. Reload the page and try again.");
                before = db.snapshot();
                String destination = action(path, params, session, exchange);
                db.save();
                if (path.equals("/login") || path.equals("/register") || path.equals("/setup") || path.equals("/logout")) {
                    sessions.remove(sessionId);
                    Auth.Session rotated = new Auth.Session();
                    rotated.user = session.user;
                    String id = Auth.token();
                    sessions.put(id, rotated);
                    cookie(exchange, id);
                }
                if (path.equals("/save")) { send(exchange, 200, "text/plain", destination); return; }
                exchange.getResponseHeaders().set("Location", destination);
                exchange.sendResponseHeaders(303, -1);
            } else if (exchange.getRequestMethod().equals("GET")) {
                if (path.equals("/export")) { requireUser(session); exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=quiz-results.csv"); send(exchange, 200, "text/csv", new Views(this, session).csv()); } else send(exchange, 200, "text/html", new Views(this, session).page(path, params));
            } else throw new HttpError(405, "Method not allowed.");
        } catch (Exception ex) {
            if (before != null) {
                try { db.restore(before); } catch (Exception fatal) { throw new IOException(fatal); }
            }
            int status = ex instanceof HttpError error ? error.status : 500;
            String message = status == 500 ? "The request could not be saved. Please try again." : ex.getMessage();
            if (status == 500) ex.printStackTrace();
            send(exchange, status, "text/html", Views.error(message));
        } finally { exchange.close(); }
    }
    private void cookie(HttpExchange exchange, String id) {
        exchange.getResponseHeaders().add("Set-Cookie", "g6session=" + id + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=28800" + (secure ? "; Secure" : ""));
    }
    private void headers(HttpExchange exchange) {
        var h = exchange.getResponseHeaders();
        h.set("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Cache-Control", "no-store");
        if (secure) h.set("Strict-Transport-Security", "max-age=31536000");
    }
    static void send(HttpExchange exchange, int status, String type, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
    static Map<String,String> parse(String text) {
        Map<String,String> values = new HashMap<>();
        if (text != null && !text.isEmpty()) for (String pair : text.split("&")) {
            String[] parts = pair.split("=", 2);
            values.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                parts.length == 1 ? "" : URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return values;
    }
    User user(Auth.Session session) { return db.state.users.get(session.user); }
    User requireUser(Auth.Session session) {
        User user = user(session);
        if (user == null) throw new HttpError(401, "Please sign in to continue.");
        return user;
    }
    static boolean staff(User user) { return user != null && !user.role().equals("STUDENT"); }
    Quiz quiz(String id) {
        Quiz quiz = db.state.quizzes.get(id);
        if (quiz == null) throw new HttpError(404, "Quiz not found.");
        return quiz;
    }
    Quiz owned(String id, User user) {
        Quiz quiz = quiz(id);
        if (!staff(user) || (!user.role().equals("ADMIN") && !quiz.owner.equals(user.id())))
            throw new HttpError(403, "You do not have access to this quiz.");
        return quiz;
    }
    Attempt attempt(String id, User user) {
        Attempt a = db.state.attempts.get(id);
        if (a == null) throw new HttpError(404, "Attempt not found.");
        if (!a.user.equals(user.id())) owned(a.quiz, user);
        return a;
    }
    static String required(Map<String,String> p, String key, int max) {
        String value = p.getOrDefault(key, "").trim();
        if (value.isEmpty() || value.length() > max) throw new HttpError(400, "Check the " + key + " field (maximum " + max + " characters).");
        return value;
    }
    static int number(Map<String,String> p, String key, int min, int max) {
        try {
            int n = Integer.parseInt(p.getOrDefault(key, ""));
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException ignored) {}
        throw new HttpError(400, "Enter " + key + " between " + min + " and " + max + ".");
    }
    User newUser(Map<String,String> p, String role) throws Exception {
        String name = required(p, "name", 80);
        String email = required(p, "email", 160).toLowerCase(Locale.ROOT);
        if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) throw new HttpError(400, "Enter a valid email address.");
        String password = p.getOrDefault("password", "");
        if (password.isBlank() || password.length() < 12 || password.length() > 128) throw new HttpError(400, "Use a password with 12 to 128 characters.");
        if (db.state.users.values().stream().anyMatch(u -> u.email().equals(email))) throw new HttpError(400, "That email is already registered.");
        User user = new User(UUID.randomUUID().toString(), name, email, Auth.hash(password), role);
        db.state.users.put(user.id(), user);
        return user;
    }
    private void throttle(String key, int limit) {
        long now = System.currentTimeMillis();
        loginAttempts.entrySet().removeIf(e -> e.getValue().stream().allMatch(t -> t < now - 600000));
        var attempts = loginAttempts.computeIfAbsent(key, k -> new ArrayList<>());
        attempts.removeIf(t -> t < now - 600000);
        if (attempts.size() >= limit) throw new HttpError(429, "Too many attempts. Try again in ten minutes.");
        attempts.add(now);
    }
    private String action(String path, Map<String,String> p, Auth.Session session, HttpExchange exchange) throws Exception {
        if (path.equals("/setup")) {
            if (!db.state.users.isEmpty() || !setupToken.equals(p.get("token"))) throw new HttpError(403, "Setup is unavailable.");
            session.user = newUser(p, "ADMIN").id();
            return "/";
        }
        if (path.equals("/register") || path.equals("/login")) {
            throttle("ip:" + exchange.getRemoteAddress().getAddress().getHostAddress(), 200);
            throttle("email:" + p.getOrDefault("email", "").trim().toLowerCase(Locale.ROOT), 15);
            if (path.equals("/register")) {
                if (db.state.users.isEmpty()) throw new HttpError(403, "The teacher must finish setup first.");
                session.user = newUser(p, "STUDENT").id();
            } else {
                String email = required(p, "email", 160).toLowerCase(Locale.ROOT);
                String password = p.getOrDefault("password", "");
                if (password.isBlank() || password.length() > 128) throw new HttpError(400, "Check your password.");
                User account = db.state.users.values().stream().filter(u -> u.email().equals(email)).findFirst().orElse(null);
                if (account == null || !Auth.verify(password, account.password())) throw new HttpError(401, "Email or password is incorrect.");
                session.user = account.id();
            }
            return "/";
        }
        if (path.equals("/logout")) { session.user = null; return "/login"; }
        User user = requireUser(session);
        if (path.equals("/teacher")) {
            if (!user.role().equals("ADMIN")) throw new HttpError(403, "Administrator access required.");
            newUser(p, "TEACHER");
            return "/accounts";
        }
        if (path.equals("/password")) {
            if (!Auth.verify(p.getOrDefault("current", ""), user.password())) throw new HttpError(400, "Current password is incorrect.");
            String password = p.getOrDefault("password", "");
                if (password.isBlank() || password.length() > 128) throw new HttpError(400, "Check your password.");
            if (password.length() < 12) throw new HttpError(400, "Use at least 12 characters.");
            db.state.users.put(user.id(), new User(user.id(), user.name(), user.email(), Auth.hash(password), user.role()));
            sessions.values().removeIf(s -> s != session && user.id().equals(s.user));
            return "/account?changed=1";
        }
        if (path.equals("/quiz/create")) {
            if (!staff(user)) throw new HttpError(403, "Teacher access required.");
            Quiz q = new Quiz();
            q.owner = user.id();
            q.title = required(p, "title", 120);
            q.description = p.getOrDefault("description", "").trim();
            if (q.description.length() > 600) throw new HttpError(400, "Description is too long.");
            q.minutes = number(p, "minutes", 1, 180);
            q.pass = number(p, "pass", 1, 100);
            db.state.quizzes.put(q.id, q);
            return "/edit?id=" + q.id;
        }
        if (path.startsWith("/quiz/") || path.equals("/question")) {
            Quiz q = owned(p.get("id"), user);
            if (path.equals("/quiz/publish")) {
                if (!q.published && q.questions.isEmpty()) throw new HttpError(400, "Add a question before publishing.");
                q.published = !q.published;
                return "/edit?id=" + q.id;
            }
            if (q.published) throw new HttpError(400, "Unpublish this quiz before editing.");
            if (path.equals("/quiz/settings")) {
                q.title = required(p, "title", 120);
                q.description = p.getOrDefault("description", "").trim();
                if (q.description.length() > 600) throw new HttpError(400, "Description is too long.");
                q.minutes = number(p, "minutes", 1, 180);
                q.pass = number(p, "pass", 1, 100);
            } else if (path.equals("/quiz/remove-question")) {
                q.questions.remove(number(p, "index", 0, q.questions.size() - 1));
            } else if (path.equals("/question")) {
                Question question;
                String text = required(p, "text", 1000);
                int points = number(p, "points", 1, 100);
                String correct = required(p, "correct", 5);
                if ("TF".equals(p.get("type"))) {
                    if (!Set.of("True", "False").contains(correct)) throw new HttpError(400, "Choose True or False.");
                    question = new TrueOrFalseQuestion(text, correct.equals("True"), points);
                } else {
                    if (!Set.of("A","B","C","D").contains(correct)) throw new HttpError(400, "Choose A, B, C or D.");
                    String[] choices = new String[4];
                    for (int i = 0; i < 4; i++) choices[i] = (char)('A'+i) + ". " + required(p, "choice"+i, 300);
                    question = new MultipleChoiceQuestion(text, choices, correct, points);
                }
                if (p.getOrDefault("index", "").isEmpty()) {
                    if (q.questions.size() >= 100) throw new HttpError(400, "A quiz supports up to 100 questions.");
                    q.questions.add(question);
                } else q.questions.set(number(p, "index", 0, q.questions.size() - 1), question);
            } else throw new HttpError(404, "Action not found.");
            return "/edit?id=" + q.id;
        }
        if (path.equals("/start")) {
            if (staff(user)) throw new HttpError(403, "Use a student account to take a quiz.");
            Quiz q = quiz(p.get("id"));
            Attempt existing = db.state.attempts.values().stream().filter(a -> a.user.equals(user.id()) && a.quiz.equals(q.id)).findFirst().orElse(null);
            if (existing != null) return "/attempt?id=" + existing.id;
            if (!q.published || q.questions.isEmpty()) throw new HttpError(403, "This quiz is not available.");
            Attempt a = new Attempt();
            a.user = user.id(); a.quiz = q.id; a.title = q.title;
            a.questions = new ArrayList<>(q.questions);
            a.answers = new ArrayList<>(Collections.nCopies(q.questions.size(), ""));
            a.started = System.currentTimeMillis(); a.deadline = a.started + q.minutes * 60000L;
            a.pass = q.pass;
            a.total = q.questions.stream().mapToInt(Question::getPoints).sum();
            db.state.attempts.put(a.id, a);
            return "/attempt?id=" + a.id;
        }
        if (path.equals("/save") || path.equals("/submit")) {
            Attempt a = attempt(p.get("id"), user);
            if (!a.user.equals(user.id())) throw new HttpError(403, "Only the student can submit this attempt.");
            if (a.submitted == 0) {
                if (System.currentTimeMillis() < a.deadline) {
                    for (int i = 0; i < a.questions.size(); i++) {
                        String answer = p.getOrDefault("answer"+i, "");
                        Set<String> allowed = a.questions.get(i) instanceof MultipleChoiceQuestion ? Set.of("","A","B","C","D") : Set.of("","True","False");
                        if (!allowed.contains(answer)) throw new HttpError(400, "Invalid answer.");
                        a.answers.set(i, answer);
                    }
                }
                if (path.equals("/submit") || System.currentTimeMillis() >= a.deadline) finish(a);
            }
            return "/attempt?id=" + a.id;
        }
        throw new HttpError(404, "Action not found.");
    }
    static void finish(Attempt attempt) {
        if (attempt.submitted != 0) return;
        int score = 0;
        for (int i = 0; i < attempt.questions.size(); i++)
            if (attempt.questions.get(i).checkAnswer(attempt.answers.get(i))) score += attempt.questions.get(i).getPoints();
        attempt.score = score;
        attempt.submitted = Math.min(System.currentTimeMillis(), attempt.deadline);
    }
    static final class HttpError extends RuntimeException {
        final int status;
        HttpError(int status, String message) { super(message); this.status = status; }
    }
}
