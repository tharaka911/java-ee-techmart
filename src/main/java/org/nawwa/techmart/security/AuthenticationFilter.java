package org.nawwa.techmart.security;

import jakarta.annotation.Priority;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

import java.io.IOException;
import java.util.Map;

/**
 * Applies one simple authentication rule before protected REST methods execute.
 *
 * Public endpoints:
 * - registration and login
 * - current-session check
 * - reading the product catalog
 *
 * Every other API endpoint requires an authenticated GlassFish HTTP session.
 */
@Provider
@Priority(Priorities.AUTHENTICATION)
public class AuthenticationFilter implements ContainerRequestFilter {
    @Context
    private HttpServletRequest servletRequest;

    @Override
    public void filter(ContainerRequestContext request) throws IOException {
        String path = request.getUriInfo().getPath();
        String method = request.getMethod();

        if (isPublic(path, method)) {
            return;
        }

        HttpSession session = servletRequest.getSession(false);
        boolean authenticated = session != null
                && session.getAttribute(AuthSession.USER_ID) != null;

        if (!authenticated) {
            request.abortWith(Response.status(Response.Status.UNAUTHORIZED)
                    .type(MediaType.APPLICATION_JSON)
                    .entity(Map.of("error", "Please log in to use this endpoint"))
                    .build());
        }
    }

    private boolean isPublic(String path, String method) {
        // Browsers may send OPTIONS before an API request.
        if ("OPTIONS".equals(method)) {
            return true;
        }

        if ("auth/login".equals(path)
                || "auth/register".equals(path)
                || "auth/me".equals(path)) {
            return true;
        }

        // Anyone may view products. POST /products remains protected.
        return "GET".equals(method)
                && ("products".equals(path) || path.startsWith("products/"));
    }
}
