package com.endpointdebugger.core.model;

/** Outcome of decoding a payload: either a decoded tree or an error. */
public sealed interface DecodeResult {

    record Ok(String typeName, DecodedNode root) implements DecodeResult {}

    record Failed(String error) implements DecodeResult {}
}
