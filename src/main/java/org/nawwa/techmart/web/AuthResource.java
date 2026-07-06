package org.nawwa.techmart.web;

import jakarta.ejb.EJB;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.nawwa.techmart.model.UserAccount;
import org.nawwa.techmart.error.BusinessException;
import org.nawwa.techmart.error.BusinessException.ErrorType;
import org.nawwa.techmart.security.AuthSession;
import org.nawwa.techmart.security.UserServiceLocal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Very small register/login API backed by the normal GlassFish HTTP session. */
@Path("/auth")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AuthResource {
    @EJB
    private UserServiceLocal userService;

    @Context
    private HttpServletRequest servletRequest;

    /** Registers a user and immediately creates an authenticated session. */
    @POST
    @Path("/register")
    public Response register(Credentials request) {
        if (request == null) {
            throw new BusinessException(
                    ErrorType.VALIDATION, "Registration details are required");
        }

        UserAccount user = userService.register(
                request.username, request.email, passwordChars(request.password));
        startSession(user);
        return Response.status(Response.Status.CREATED).entity(userView(user)).build();
    }

    /** Checks the password hash and creates a new session when it matches. */
    @POST
    @Path("/login")
    public Response login(Credentials request) {
        if (request == null) {
            return unauthorized("Username and password are required");
        }

        Optional<UserAccount> user = userService.authenticate(
                request.username, passwordChars(request.password));
        if (user.isEmpty()) {
            return unauthorized("Invalid username or password");
        }

        startSession(user.get());
        return Response.ok(userView(user.get())).build();
    }

    /** Lets the browser discover whether its JSESSIONID is still authenticated. */
    @GET
    @Path("/me")
    public Map<String, Object> me() {
        HttpSession session = servletRequest.getSession(false);
        if (session == null || session.getAttribute(AuthSession.USER_ID) == null) {
            return Map.of("authenticated", false);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("authenticated", true);
        result.put("id", session.getAttribute(AuthSession.USER_ID));
        result.put("username", session.getAttribute(AuthSession.USERNAME));
        result.put("role", session.getAttribute(AuthSession.ROLE));
        return result;
    }

    /** Invalidating the HTTP session logs out the user and discards session state. */
    @POST
    @Path("/logout")
    public Map<String, Object> logout() {
        HttpSession session = servletRequest.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return Map.of("authenticated", false);
    }

    private void startSession(UserAccount user) {
        // Discard any old session ID to prevent session-fixation attacks.
        HttpSession oldSession = servletRequest.getSession(false);
        if (oldSession != null) {
            oldSession.invalidate();
        }

        HttpSession session = servletRequest.getSession(true);
        session.setAttribute(AuthSession.USER_ID, user.getId());
        session.setAttribute(AuthSession.USERNAME, user.getUsername());
        session.setAttribute(AuthSession.ROLE, user.getRole());
    }

    private Map<String, Object> userView(UserAccount user) {
        // Never send password hashes or salts to the browser.
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("authenticated", true);
        result.put("id", user.getId());
        result.put("username", user.getUsername());
        result.put("email", user.getEmail());
        result.put("role", user.getRole());
        return result;
    }

    private char[] passwordChars(String password) {
        return password == null ? new char[0] : password.toCharArray();
    }

    private Response unauthorized(String message) {
        return Response.status(Response.Status.UNAUTHORIZED)
                .entity(Map.of("error", message))
                .build();
    }

    /** JSON body used by both register and login to keep the example compact. */
    public static class Credentials {
        public String username;
        public String email;
        public String password;
    }
}
