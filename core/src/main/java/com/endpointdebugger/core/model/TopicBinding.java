package com.endpointdebugger.core.model;

/** Binds a topic to the decoder used for its payloads. */
public record TopicBinding(String topic, DecoderConfig decoder) {}
