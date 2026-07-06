package org.nawwa.techmart.web;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.nawwa.techmart.error.BusinessException;

import java.util.Map;

/** Converts expected business failures into small, useful JSON responses. */
@Provider
public class BusinessExceptionMapper implements ExceptionMapper<BusinessException> {
    @Override
    public Response toResponse(BusinessException exception) {
        Response.Status status = switch (exception.getType()) {
            case VALIDATION -> Response.Status.BAD_REQUEST;
            case NOT_FOUND -> Response.Status.NOT_FOUND;
            case CONFLICT -> Response.Status.CONFLICT;
        };

        return Response.status(status)
                .type(MediaType.APPLICATION_JSON)
                .entity(Map.of(
                        "error", exception.getMessage(),
                        "code", exception.getType().name()))
                .build();
    }
}
