package org.nawwa.techmart.security;

import jakarta.ejb.Local;
import org.nawwa.techmart.model.UserAccount;

import java.util.Optional;

@Local
public interface UserServiceLocal {
    UserAccount register(String username, String email, char[] password);
    Optional<UserAccount> authenticate(String username, char[] password);
    long count();
}
