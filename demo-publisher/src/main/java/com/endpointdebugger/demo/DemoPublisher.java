package com.endpointdebugger.demo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;

/** Publishes sample messages on a ZeroMQ PUB socket at a steady target rate until interrupted. */
public final class DemoPublisher {

    private static final String USAGE =
            "usage: DemoPublisher [--port <1-65535>] [--rate <msgs/s>] [--samples <dir>]"
                    + "  (defaults: 5556, 1000, samples)";
    private static final byte[] PRICES = "prices.EUR".getBytes(StandardCharsets.UTF_8);
    private static final byte[] TRADES = "trades.EUR".getBytes(StandardCharsets.UTF_8);
    private static final long TICK_NANOS = 1_000_000L;

    private DemoPublisher() {}

    public static void main(String[] args) throws Exception {
        int port = 5556;
        int rate = 1000;
        Path samples = Path.of("samples");
        try {
            for (int a = 0; a < args.length; a++) {
                switch (args[a]) {
                    case "--port" -> port = Integer.parseInt(value(args, ++a));
                    case "--rate" -> rate = Integer.parseInt(value(args, ++a));
                    case "--samples" -> samples = Path.of(value(args, ++a));
                    default -> throw new IllegalArgumentException("unknown argument " + args[a]);
                }
            }
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("port out of range: " + port);
            }
            if (rate < 1) {
                throw new IllegalArgumentException("rate must be positive: " + rate);
            }
        } catch (IllegalArgumentException e) { // includes NumberFormatException
            System.err.println("error: " + e.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }
        SamplePayloads.useSamples(samples);
        run(port, rate);
    }

    private static String value(String[] args, int index) {
        if (index >= args.length) {
            throw new IllegalArgumentException("missing value for " + args[index - 1]);
        }
        return args[index];
    }

    private static void run(int port, int rate) {
        AtomicBoolean running = new AtomicBoolean(true);
        Thread main = Thread.currentThread();
        // Ctrl-C: stop the loop, then wait so the socket and context close cleanly
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running.set(false);
            try {
                main.join(2000);
            } catch (InterruptedException ignored) {
                // exiting anyway
            }
        }));
        try (ZContext ctx = new ZContext()) {
            ZMQ.Socket pub = ctx.createSocket(SocketType.PUB);
            pub.bind("tcp://*:" + port);
            System.out.println("publishing on tcp://*:" + port + " at target " + rate + " msg/s (Ctrl-C to stop)");
            publishLoop(pub, rate, running);
            ctx.destroySocket(pub);
        }
        System.out.println("stopped");
    }

    private static void publishLoop(ZMQ.Socket pub, int rate, AtomicBoolean running) {
        long start = System.nanoTime();
        long sent = 0;
        long lastReportTime = start;
        long lastReportSent = 0;
        while (running.get()) {
            long now = System.nanoTime();
            // messages due so far; sent in ~1 ms batches of about rate/1000, catching up if late
            long due = (long) ((now - start) / 1e9 * rate);
            if (due - sent > rate) { // more than 1 s behind: drop the backlog instead of bursting
                sent = due;
            }
            while (sent < due) {
                send(pub, sent++);
            }
            if (now - lastReportTime >= 1_000_000_000L) {
                System.out.printf("sent/s: %d%n", (sent - lastReportSent) * 1_000_000_000L / (now - lastReportTime));
                lastReportTime = now;
                lastReportSent = sent;
            }
            LockSupport.parkNanos(TICK_NANOS);
        }
    }

    private static void send(ZMQ.Socket pub, long i) {
        if (i % 1000 == 999) {
            // malformed: three frames where subscribers expect topic + payload
            pub.sendMore(PRICES);
            pub.sendMore(new byte[] {(byte) 0xFF, 0x00, 0x01});
            pub.send(new byte[] {0x02});
        } else if (i % 2 == 0) {
            pub.sendMore(PRICES);
            pub.send(SamplePayloads.marketData(i));
        } else {
            pub.sendMore(TRADES);
            pub.send(SamplePayloads.trade(i));
        }
    }
}
