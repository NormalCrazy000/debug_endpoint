package com.endpointdebugger.core.decode;

/** A schema could not be found, parsed or used. */
public class SchemaException extends Exception {
    public SchemaException(String message) {
        super(message);
    }

    public SchemaException(String message, Throwable cause) {
        super(message, cause);
    }
}
