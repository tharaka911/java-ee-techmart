package org.nawwa.techmart.security;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/** Small password helper using only Java's standard security APIs. */
public final class PasswordHasher {
    private static final int SALT_BYTES = 16;
    private static final int ITERATIONS = 120_000;
    private static final int KEY_BITS = 256;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PasswordHasher() {
    }

    /** Creates a new random salt for every registered user. */
    public static String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    /** Converts a password into a one-way PBKDF2 hash. */
    public static String hash(char[] password, String encodedSalt) {
        PBEKeySpec specification = new PBEKeySpec(
                password,
                Base64.getDecoder().decode(encodedSalt),
                ITERATIONS,
                KEY_BITS);

        try {
            byte[] result = SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(specification)
                    .getEncoded();
            return Base64.getEncoder().encodeToString(result);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Password hashing is unavailable", exception);
        } finally {
            // Reduce the time that the plain password remains in memory.
            specification.clearPassword();
        }
    }

    /** Uses a timing-safe comparison instead of comparing password strings directly. */
    public static boolean matches(char[] password, String salt, String expectedHash) {
        byte[] actual = Base64.getDecoder().decode(hash(password, salt));
        byte[] expected = Base64.getDecoder().decode(expectedHash);
        return MessageDigest.isEqual(actual, expected);
    }
}
