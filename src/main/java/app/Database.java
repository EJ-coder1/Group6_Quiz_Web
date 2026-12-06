package app;

import model.Question;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;

/** Single-process durable storage. Only this application's private data file is deserialized. */
public final class Database implements AutoCloseable {
    public record User(String id, String name, String email, String password, String role) implements Serializable {}
    public static final class Quiz implements Serializable {
        public String id = UUID.randomUUID().toString(), owner, title, description;
        public int minutes = 15, pass = 75;
        public boolean published;
        public List<Question> questions = new ArrayList<>();
    }
    public static final class Attempt implements Serializable {
        public String id = UUID.randomUUID().toString(), user, quiz, title;
        public List<Question> questions;
        public List<String> answers;
        public long started, deadline, submitted;
        public int score, total, pass;
    }
    public static final class State implements Serializable {
        public Map<String, User> users = new LinkedHashMap<>();
        public Map<String, Quiz> quizzes = new LinkedHashMap<>();
        public Map<String, Attempt> attempts = new LinkedHashMap<>();
    }
    public State state;
    private final Path file;
    private final FileChannel lockChannel;
    private final FileLock lock;
    public Database(Path directory) throws Exception {
        Files.createDirectories(directory);
        lockChannel = FileChannel.open(directory.resolve("server.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        lock = lockChannel.tryLock();
        if (lock == null) throw new IOException("Another server is using this data directory.");
        file = directory.resolve("quiz-data.bin");
        state = Files.exists(file) ? decode(Files.readAllBytes(file)) : new State();
    }
    public byte[] snapshot() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) { out.writeObject(state); }
        return bytes.toByteArray();
    }
    public void restore(byte[] bytes) throws Exception { state = decode(bytes); }
    private State decode(byte[] bytes) throws Exception {
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(
                "maxdepth=40;maxrefs=1000000;maxbytes=50000000;app.Database$*;model.*;java.util.*;java.lang.*;!*"));
            return (State) in.readObject();
        }
    }
    public void close() throws IOException { lock.release(); lockChannel.close(); }
    public void save() throws IOException {
        byte[] bytes = snapshot();
        Path temp = file.resolveSibling("quiz-data.tmp");
        try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            var buffer = java.nio.ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
        }
        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
