package com.docmind.api;

/**
 * A request argument the API rejects, such as a page size out of range. Carries the field
 * name so the error body can point at it. Mapped to 400 by {@link ApiExceptionHandler}.
 */
public class InvalidRequestException extends RuntimeException {

    private final String field;

    public InvalidRequestException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
