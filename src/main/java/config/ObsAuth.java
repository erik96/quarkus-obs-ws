package config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

public final class ObsAuth {
    private ObsAuth() {}

    /**
     * OBS v5 auth:
     * secret = base64( sha256( (password + salt) ) )
     * auth   = base64( sha256( secret + challenge ) )
     */
    public static String compute(String password, String salt, String challenge) {
        if (password == null) password = "";
        if (salt == null) salt = "";
        if (challenge == null) challenge = "";

        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");

            byte[] step1 = sha256.digest((password + salt).getBytes(StandardCharsets.UTF_8));
            String secretB64 = Base64.getEncoder().encodeToString(step1);

            byte[] step2 = sha256.digest(
                    (secretB64 + challenge).getBytes(StandardCharsets.UTF_8)
            );
            return Base64.getEncoder().encodeToString(step2);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compute OBS authentication", e);
        }
    }
}
