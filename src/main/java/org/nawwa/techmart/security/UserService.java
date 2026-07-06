package org.nawwa.techmart.security;

import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.nawwa.techmart.model.UserAccount;
import org.nawwa.techmart.error.BusinessException;
import org.nawwa.techmart.error.BusinessException.ErrorType;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Handles registration and login without exposing password data to REST resources. */
@Stateless(name = "UserService")
public class UserService implements UserServiceLocal {
    @PersistenceContext(unitName = "techmartPU")
    private EntityManager entityManager;

    @Override
    public UserAccount register(String username, String email, char[] password) {
        String normalizedUsername = normalize(username);
        String normalizedEmail = normalize(email);

        if (normalizedUsername.length() < 3) {
            throw new BusinessException(
                    ErrorType.VALIDATION, "Username must contain at least 3 characters");
        }
        if (!normalizedEmail.contains("@")) {
            throw new BusinessException(ErrorType.VALIDATION, "A valid email address is required");
        }
        if (password == null || password.length < 8) {
            throw new BusinessException(
                    ErrorType.VALIDATION, "Password must contain at least 8 characters");
        }
        if (usernameOrEmailExists(normalizedUsername, normalizedEmail)) {
            throw new BusinessException(
                    ErrorType.CONFLICT, "Username or email is already registered");
        }

        try {
            String salt = PasswordHasher.newSalt();
            String hash = PasswordHasher.hash(password, salt);
            UserAccount user = new UserAccount(
                    normalizedUsername, normalizedEmail, hash, salt, "CUSTOMER");
            entityManager.persist(user);
            return user;
        } finally {
            // The caller's temporary password array is no longer needed.
            Arrays.fill(password, '\0');
        }
    }

    @Override
    public Optional<UserAccount> authenticate(String username, char[] password) {
        List<UserAccount> users = entityManager.createQuery(
                        "SELECT u FROM UserAccount u WHERE u.username = :username", UserAccount.class)
                .setParameter("username", normalize(username))
                .setMaxResults(1)
                .getResultList();

        try {
            if (users.isEmpty()) {
                return Optional.empty();
            }
            UserAccount user = users.getFirst();
            return PasswordHasher.matches(
                    password, user.getPasswordSalt(), user.getPasswordHash())
                    ? Optional.of(user)
                    : Optional.empty();
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    @Override
    public long count() {
        return entityManager.createQuery("SELECT COUNT(u) FROM UserAccount u", Long.class)
                .getSingleResult();
    }

    private boolean usernameOrEmailExists(String username, String email) {
        return entityManager.createQuery(
                        "SELECT COUNT(u) FROM UserAccount u "
                                + "WHERE u.username = :username OR u.email = :email",
                        Long.class)
                .setParameter("username", username)
                .setParameter("email", email)
                .getSingleResult() > 0;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
