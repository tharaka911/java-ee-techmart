package org.nawwa.techmart.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {
    @Test
    void acceptsTheCorrectPasswordAndRejectsAnotherPassword() {
        String salt = PasswordHasher.newSalt();
        String hash = PasswordHasher.hash("secret123".toCharArray(), salt);

        assertTrue(PasswordHasher.matches("secret123".toCharArray(), salt, hash));
        assertFalse(PasswordHasher.matches("wrong-password".toCharArray(), salt, hash));
    }
}
