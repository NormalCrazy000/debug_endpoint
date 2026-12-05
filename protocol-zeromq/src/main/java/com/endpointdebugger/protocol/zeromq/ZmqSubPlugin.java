package com.endpointdebugger.protocol.zeromq;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.RawMessage;
import com.endpointdebugger.core.protocol.ProtocolPlugin;
import com.endpointdebugger.core.protocol.Session;
import java.util.function.Consumer;

/** ZeroMQ SUB protocol. */
public final class ZmqSubPlugin implements ProtocolPlugin {
    @Override
    public String id() {
        return "zeromq-sub";
    }

    @Override
    public String displayName() {
        return "ZeroMQ SUB";
    }

    @Override
    public String endpointPrefix() {
        return "tcp://";
    }

    @Override
    public Session open(ConnectionConfig cfg, Consumer<RawMessage> sink) {
        return new ZmqSubSession(cfg, sink);
    }
}
