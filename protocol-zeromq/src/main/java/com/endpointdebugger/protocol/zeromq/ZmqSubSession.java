package com.endpointdebugger.protocol.zeromq;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.RawMessage;
import com.endpointdebugger.core.model.TopicBinding;
import com.endpointdebugger.core.protocol.Session;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;
import org.zeromq.ZMQException;
import org.zeromq.ZMsg;
import zmq.ZError;

/**
 * A ZeroMQ SUB session. The sink is only ever called from the receive thread.
 * The socket is used only by the receive thread, which also closes it and the context.
 */
final class ZmqSubSession implements Session {
    private static final int DEFAULT_RCVHWM = 100_000;
    private static final int RECV_TIMEOUT_MS = 100;
    private static final long JOIN_MS = 1000;

    private final ConnectionConfig cfg;
    private final Consumer<RawMessage> sink;
    private final String endpoint;
    private final int rcvHwm;
    private final ZContext ctx;
    private final ZMQ.Socket socket;
    private final AtomicLong received = new AtomicLong();
    private volatile boolean closed;
    private volatile String error;
    private Thread thread;
    private boolean sinkFailureLogged;

    ZmqSubSession(ConnectionConfig cfg, Consumer<RawMessage> sink) {
        this.cfg = cfg;
        this.sink = sink;
        this.endpoint = "tcp://" + cfg.host() + ":" + cfg.port();
        this.rcvHwm = parseHwm(cfg.options().get("rcvHwm"));
        this.ctx = new ZContext();
        try {
            ZMQ.Socket s = ctx.createSocket(SocketType.SUB);
            s.setLinger(0);
            s.setRcvHWM(rcvHwm);
            s.setReceiveTimeOut(RECV_TIMEOUT_MS);
            s.connect(endpoint);
            Set<String> topics = new LinkedHashSet<>();
            for (TopicBinding b : cfg.bindings()) {
                topics.add(b.topic() == null ? "" : b.topic());
            }
            for (String t : topics) {
                s.subscribe(t.getBytes(StandardCharsets.UTF_8));
            }
            this.socket = s;
        } catch (RuntimeException e) {
            ctx.close();
            throw e;
        }
    }

    private static int parseHwm(String v) {
        if (v == null || v.isBlank()) {
            return DEFAULT_RCVHWM;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid rcvHwm: " + v, e);
        }
    }

    @Override
    public synchronized void start() {
        if (thread != null || closed) {
            return;
        }
        thread = new Thread(this::run, "zmq-sub-" + cfg.name());
        thread.setDaemon(true);
        thread.start();
    }

    private void run() {
        long seq = 0;
        try {
            while (!closed) {
                ZMsg msg;
                try {
                    msg = ZMsg.recvMsg(socket);
                } catch (ZMQException e) {
                    if (!closed && e.getErrorCode() != ZError.ETERM) {
                        error = e.getMessage();
                    }
                    break;
                } catch (RuntimeException e) {
                    if (!closed) {
                        error = String.valueOf(e);
                    }
                    break;
                }
                if (msg == null) {
                    continue; // receive timeout
                }
                List<byte[]> frames = new ArrayList<>(msg.size());
                msg.forEach(f -> frames.add(f.getData()));
                msg.destroy();
                String key = frames.isEmpty() ? "" : new String(frames.get(0), StandardCharsets.UTF_8);
                String framingError = frames.size() == 2 ? null : "expected 2 frames, got " + frames.size();
                received.incrementAndGet();
                try {
                    sink.accept(new RawMessage(++seq, Instant.now(), key, frames, framingError));
                } catch (RuntimeException e) {
                    if (!sinkFailureLogged) {
                        sinkFailureLogged = true;
                        System.err.println("zmq-sub-" + cfg.name() + ": sink failed: " + e);
                    }
                }
            }
        } finally {
            try {
                socket.close();
            } finally {
                ctx.close();
            }
        }
    }

    /**
     * Number of messages received so far. Each (possibly multipart) message counts once;
     * the method name is historical. Safe to read from any thread.
     */
    @Override
    public long framesReceived() {
        return received.get();
    }

    @Override
    public Map<String, String> info() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("endpoint", endpoint);
        m.put("RCVHWM", String.valueOf(rcvHwm));
        String e = error;
        if (e != null) {
            m.put("error", e);
        }
        return m;
    }

    @Override
    public void close() {
        Thread t;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            t = thread;
        }
        if (t == null) {
            socket.close();
            ctx.close();
            return;
        }
        try {
            t.join(JOIN_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
