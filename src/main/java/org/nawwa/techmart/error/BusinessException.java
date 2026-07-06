package org.nawwa.techmart.error;

import jakarta.ejb.ApplicationException;

/**
 * Represents an expected business-rule failure rather than a server failure.
 *
 * {@code @ApplicationException} is important for EJBs: GlassFish passes this
 * exception to the REST layer without treating it as a broken EJB. The current
 * transaction is still rolled back so a failed checkout cannot change stock.
 */
@ApplicationException(rollback = true, inherited = true)
public class BusinessException extends RuntimeException {
    private final ErrorType type;

    public BusinessException(ErrorType type, String message) {
        super(message);
        this.type = type;
    }

    public ErrorType getType() {
        return type;
    }

    public enum ErrorType {
        VALIDATION,
        NOT_FOUND,
        CONFLICT
    }
}
