package com.endpointdebugger.core.store;

/** Application settings. {@code language} is a language code such as "it", or {@code null} when not chosen. */
public record Settings(String language) {}
