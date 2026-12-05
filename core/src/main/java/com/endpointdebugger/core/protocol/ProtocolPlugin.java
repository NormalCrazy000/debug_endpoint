package com.endpointdebugger.core.protocol;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.RawMessage;
import java.util.function.Consumer;

/** A transport (for example ZeroMQ SUB) that can open sessions delivering raw messages. */
public interface ProtocolPlugin {
    String id();

    String displayName();

    /** Text shown before the host in the connection bar, such as {@code tcp://}; empty by default. */
    default String endpointPrefix() {
        return "";
    }

    Session open(ConnectionConfig cfg, Consumer<RawMessage> sink);
}
