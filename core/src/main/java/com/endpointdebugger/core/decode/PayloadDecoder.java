package com.endpointdebugger.core.decode;

import com.endpointdebugger.core.model.DecodeResult;

/** Decodes one message payload. Must not throw for bad input; return {@code Failed} instead. */
public interface PayloadDecoder {
    DecodeResult decode(byte[] payload);
}
