package com.endpointdebugger.core.store;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Application settings. {@code language} is a language code such as "it", or {@code null} when not chosen. Unknown
 * fields are ignored, so a file written by a newer version is not taken for a corrupt one.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Settings(String language) {}
