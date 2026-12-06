package app;

import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Auth {
    private static final SecureRandom RANDOM = new SecureRandom();
    public static String token() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    public static String hash(String password) throws Exception {
        String salt = token();
        return salt + ":" + derive(password, salt);
    }
    private static String derive(String password, String salt) throws Exception {
        var spec = new PBEKeySpec(password.toCharArray(), salt.getBytes(java.nio.charset.StandardCharsets.UTF_8), 600000, 256);
        try {
            return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
        } finally { spec.clearPassword(); }
    }
    public static boolean verify(String password, String saved) throws Exception {
        String[] parts = saved.split(":");
        return MessageDigest.isEqual(derive(password, parts[0]).getBytes(), parts[1].getBytes());
    }
    public static final class Session {
        public String user;
        public final String csrf = token();
        public final long expires = System.currentTimeMillis() + 8 * 60 * 60 * 1000;
    }
}
