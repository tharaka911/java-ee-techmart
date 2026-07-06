package org.nawwa.techmart.security;

/** Shared names for the small HTTP-session authentication mechanism. */
public final class AuthSession {
    public static final String USER_ID = "authenticatedUserId";
    public static final String USERNAME = "authenticatedUsername";
    public static final String ROLE = "authenticatedRole";

    private AuthSession() {
    }
}
