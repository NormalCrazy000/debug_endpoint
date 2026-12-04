package com.endpointdebugger.core.filter;

/** Thrown when a filter expression cannot be parsed. */
public class FilterSyntaxException extends Exception {

    public FilterSyntaxException(String message) {
        super(message);
    }
}
