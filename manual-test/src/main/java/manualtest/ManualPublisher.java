package manualtest;

import com.google.protobuf.Timestamp;
import com.manualtest.proto.Order;
import com.manualtest.proto.OrderSide;
import com.manualtest.proto.Party;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import manualtest.sbe.MessageHeaderEncoder;
import manualtest.sbe.QuoteEncoder;
import manualtest.sbe.Side;
import org.agrona.ExpandableArrayBuffer;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;
import org.zeromq.ZMQException;

/**
 * Manual end-to-end test publisher. Binds a ZeroMQ PUB and sends an SBE {@code Quote} on
 * {@code md.quote.<SYMBOL>} and/or a Protobuf {@code manualtest.Order} on {@code orders.<SYMBOL>}, always as two
 * frames (topic, bare payload). {@code --format} picks one format per channel ({@code sbe}, {@code protobuf}) or
 * alternates them ({@code both}, the default). Every value is a function of the sequence number i, so what the
 * app shows can be checked against the README and the console log.
 */
public final class ManualPublisher {

    private static final String USAGE = "usage: ManualPublisher [--port <1-65535>] [--rate <msgs/s>]"
            + " [--format sbe|protobuf|both]  (defaults: 5557, 10, both)";
    static final String[] SYMBOLS = {"EURUSD", "GBPUSD", "USDJPY"};

    /** Which messages to send: only Quotes, only Orders, or both alternately. */
    enum Format {
        SBE, PROTOBUF, BOTH;

        static Format parse(String s) {
            return switch (s) {
                case "sbe" -> SBE;
                case "protobuf" -> PROTOBUF;
                case "both" -> BOTH;
                default -> throw new IllegalArgumentException("format must be sbe, protobuf or both: " + s);
            };
        }
    }

    private final Format format;
    private final ExpandableArrayBuffer sbeBuffer = new ExpandableArrayBuffer(256);
    private final MessageHeaderEncoder header = new MessageHeaderEncoder();
    private final QuoteEncoder quote = new QuoteEncoder();
    private String lastQuote = "-";
    private String lastOrder = "-";

    ManualPublisher(Format format) {
        this.format = format;
    }

    public static void main(String[] args) {
        int port = 5557;
        int rate = 10;
        Format format = Format.BOTH;
        try {
            for (int a = 0; a < args.length; a++) {
                switch (args[a]) {
                    case "--port" -> port = Integer.parseInt(value(args, ++a));
                    case "--rate" -> rate = Integer.parseInt(value(args, ++a));
                    case "--format" -> format = Format.parse(value(args, ++a));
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
        System.exit(new ManualPublisher(format).run(port, rate));
    }

    private static String value(String[] args, int index) {
        if (index >= args.length) {
            throw new IllegalArgumentException("missing value for " + args[index - 1]);
        }
        return args[index];
    }

    private int run(int port, int rate) {
        AtomicBoolean running = new AtomicBoolean(true);
        Thread main = Thread.currentThread();
        // Ctrl-C: stop the loop, then wait so the socket and context close cleanly
        Thread hook = new Thread(() -> {
            running.set(false);
            try {
                main.join(2000);
            } catch (InterruptedException ignored) {
                // exiting anyway
            }
        });
        Runtime.getRuntime().addShutdownHook(hook);
        try (ZContext ctx = new ZContext()) {
            ZMQ.Socket pub = ctx.createSocket(SocketType.PUB);
            try {
                pub.bind("tcp://*:" + port);
            } catch (ZMQException e) {
                if (e.getErrorCode() == ZMQ.Error.EADDRINUSE.getCode()) {
                    System.err.println("error: port " + port + " already in use");
                } else {
                    System.err.println("error: cannot bind tcp://*:" + port + ": " + e.getMessage());
                }
                Runtime.getRuntime().removeShutdownHook(hook);
                return 1;
            }
            String topics = switch (format) {
                case SBE -> "only md.quote.<SYMBOL> = SBE Quote";
                case PROTOBUF -> "only orders.<SYMBOL> = Protobuf manualtest.Order";
                case BOTH -> "md.quote.<SYMBOL> = SBE Quote, orders.<SYMBOL> = Protobuf manualtest.Order";
            };
            System.out.println("publishing on tcp://*:" + port + " at " + rate + " msg/s"
                    + " (format " + format.name().toLowerCase() + ": " + topics + "). Ctrl-C to stop");
            publishLoop(pub, rate, running);
        } // closing the context closes the socket
        System.out.println("stopped");
        return 0;
    }

    private void publishLoop(ZMQ.Socket pub, int rate, AtomicBoolean running) {
        long start = System.nanoTime();
        long sent = 0;
        while (running.get()) {
            long due = (long) ((System.nanoTime() - start) / 1e9 * rate);
            if (due - sent > rate) { // more than 1 s behind: skip the backlog instead of bursting
                sent = due;
            }
            while (sent < due) {
                send(pub, sent);
                sent++;
                if (sent % rate == 0) { // about once a second
                    System.out.println("sent " + sent
                            + (format != Format.PROTOBUF ? " | last quote: " + lastQuote : "")
                            + (format != Format.SBE ? " | last order: " + lastOrder : ""));
                }
            }
            LockSupport.parkNanos(1_000_000L);
        }
    }

    private void send(ZMQ.Socket pub, long i) {
        boolean sendQuote = switch (format) {
            case SBE -> true;
            case PROTOBUF -> false;
            case BOTH -> i % 2 == 0;
        };
        String symbol = symbol(i);
        if (sendQuote) {
            pub.sendMore(("md.quote." + symbol).getBytes(StandardCharsets.UTF_8));
            pub.send(encodeQuote(i, symbol));
        } else {
            pub.sendMore(("orders." + symbol).getBytes(StandardCharsets.UTF_8));
            pub.send(buildOrder(i, symbol).toByteArray());
        }
    }

    /**
     * The symbol for message i, cycling over SYMBOLS. With both formats each consecutive Quote/Order pair shares
     * one symbol; with a single format every message moves to the next symbol.
     */
    String symbol(long i) {
        long step = format == Format.BOTH ? i / 2 : i;
        return SYMBOLS[(int) (step % SYMBOLS.length)];
    }

    static double bid(long i) {
        return round5(1.0842 + (i % 100) * 0.0001);
    }

    private byte[] encodeQuote(long i, String symbol) {
        double bid = bid(i);
        double ask = round5(bid + 0.0002);
        Side side = i % 4 == 0 ? Side.BUY : Side.SELL;
        quote.wrapAndApplyHeader(sbeBuffer, 0, header)
                .quoteId(i)
                .symbol(symbol)
                .bid(bid)
                .ask(ask)
                .bidSize(1_000_000)
                .askSize(2_000_000)
                .side(side);
        quote.levelsCount(2)
                .next().price(bid).size(500_000)
                .next().price(round5(bid - 0.0001)).size(750_000);
        quote.venue("LMAX");
        int length = MessageHeaderEncoder.ENCODED_LENGTH + quote.encodedLength();
        byte[] payload = new byte[length];
        sbeBuffer.getBytes(0, payload);
        lastQuote = "quoteId=" + i + " " + symbol + " bid=" + bid + " ask=" + ask + " side=" + side;
        return payload;
    }

    private Order buildOrder(long i, String symbol) {
        Instant now = Instant.now();
        Order order = Order.newBuilder()
                .setOrderId(i)
                .setSymbol(symbol)
                .setSide(i % 4 == 1 ? OrderSide.BUY : OrderSide.SELL)
                .setPrice(1.0850)
                .setQuantity(100_000L * (i % 5 + 1))
                .setTrader(Party.newBuilder().setId("T42").setName("Mario Rossi"))
                .addTags("manual")
                .addTags("e2e")
                .setCreatedAt(Timestamp.newBuilder().setSeconds(now.getEpochSecond()).setNanos(now.getNano()))
                .build();
        lastOrder = "orderId=" + i + " " + symbol + " side=" + order.getSide() + " qty=" + order.getQuantity();
        return order;
    }

    /** Rounds to 5 decimals so prices print as 1.0843, not 1.0843000000000001. */
    private static double round5(double v) {
        return Math.round(v * 100_000d) / 100_000d;
    }
}
