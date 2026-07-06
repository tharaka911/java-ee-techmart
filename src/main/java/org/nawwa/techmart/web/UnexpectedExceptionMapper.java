package org.nawwa.techmart.web;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Final safety net for unexpected REST failures.
 *
 * Detailed technical information is written to the server log. The browser gets
 * a safe message and an error ID that can be matched with that log entry.
 */
@Provider
public class UnexpectedExceptionMapper implements ExceptionMapper<Throwable> {
    private static final Logger LOGGER = Logger.getLogger(UnexpectedExceptionMapper.class.getName());

    @Override
    public Response toResponse(Throwable exception) {
        if (exception instanceof WebApplicationException webException) {
            int status = webException.getResponse().getStatus();
            String message = status == 404 ? "Resource not found" : "Invalid request";
            return jsonError(status, message, null);
        }

        String errorId = UUID.randomUUID().toString();
        LOGGER.log(Level.SEVERE, "Unexpected REST error " + errorId, exception);
        return jsonError(
                Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(),
                "An unexpected server error occurred",
                errorId);
    }

    private Response jsonError(int status, String message, String errorId) {
        Map<String, String> body = errorId == null
                ? Map.of("error", message)
                : Map.of("error", message, "errorId", errorId);
        return Response.status(status)
                .type(MediaType.APPLICATION_JSON)
                .entity(body)
                .build();
    }
}
