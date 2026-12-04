package com.endpointdebugger.core.protocol;

import java.util.Map;

/** A live connection opened by a {@link ProtocolPlugin}. */
public interface Session extends AutoCloseable {
    void start();

    @Override
    void close();

    long framesReceived();

    /** Display facts such as endpoint and RCVHWM. */
    Map<String, String> info();
}
