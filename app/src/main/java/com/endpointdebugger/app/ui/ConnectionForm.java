package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.core.model.TopicBinding;
import com.endpointdebugger.core.store.SchemaEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** UI-independent mapping between editor input and {@link ConnectionConfig}. */
public final class ConnectionForm {

    /** One bindings-editor row. {@code schemaName} is a library entry name; {@code type} is null for SBE. */
    public record Row(String topic, String format, String schemaName, String type) {}

    private ConnectionForm() {}

    /** Format of a schema file by extension, or empty if not supported. */
    public static Optional<String> formatForFileName(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        if (n.endsWith(".xml")) {
            return Optional.of("sbe");
        }
        if (n.endsWith(".proto") || n.endsWith(".desc") || n.endsWith(".pb")) {
            return Optional.of("protobuf");
        }
        return Optional.empty();
    }

    /** @throws IllegalArgumentException with a user-facing message when the input is incomplete */
    public static ConnectionConfig build(String name, String protocol, String host, String portText,
                                         List<Row> rows, List<SchemaEntry> library) {
        return build(null, name, protocol, host, portText, rows, library);
    }

    /**
     * As above, but keeps the options of {@code base} (the config the tab was opened with): the connection
     * options, and for each row the decoder options of the base binding with the same topic and format.
     */
    public static ConnectionConfig build(ConnectionConfig base, String name, String protocol, String host,
                                         String portText, List<Row> rows, List<SchemaEntry> library) {
        String h = host == null ? "" : host.trim();
        if (h.isEmpty()) {
            throw new IllegalArgumentException("host is empty");
        }
        int port;
        try {
            port = Integer.parseInt(portText == null ? "" : portText.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("port must be a number from 1 to 65535");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("port must be a number from 1 to 65535");
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("add at least one topic (an empty topic means everything)");
        }
        List<TopicBinding> bindings = new ArrayList<>();
        for (Row r : rows) {
            String topic = r.topic() == null ? "" : r.topic();
            if (r.schemaName() == null) {
                throw new IllegalArgumentException("topic '" + topic + "': choose a schema");
            }
            SchemaEntry schema = library.stream().filter(e -> e.name().equals(r.schemaName())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "topic '" + topic + "': schema " + r.schemaName() + " is not in the library"));
            boolean sbe = "sbe".equals(r.format());
            if (!sbe && (r.type() == null || r.type().isBlank())) {
                throw new IllegalArgumentException("topic '" + topic + "': choose a message type");
            }
            bindings.add(new TopicBinding(topic, new DecoderConfig(r.format(), schema.path(),
                    sbe ? null : r.type(), decoderOptions(base, topic, r.format()))));
        }
        return new ConnectionConfig(name, protocol, h, port, bindings, base == null ? Map.of() : base.options());
    }

    /** The message type a row keeps across a schema re-set: the one still loading, else the selected one. */
    static String typeToKeep(String loadingType, String currentType) {
        return loadingType != null ? loadingType : currentType;
    }

    private static Map<String, String> decoderOptions(ConnectionConfig base, String topic, String format) {
        if (base == null) {
            return Map.of();
        }
        return base.bindings().stream()
                .filter(b -> b.topic().equals(topic) && b.decoder().format().equals(format))
                .map(b -> b.decoder().options()).findFirst().orElse(Map.of());
    }

    /** Editor rows for a saved connection; a schema no longer in the library gets a null name. */
    public static List<Row> rowsOf(ConnectionConfig cfg, List<SchemaEntry> library) {
        List<Row> rows = new ArrayList<>();
        for (TopicBinding b : cfg.bindings()) {
            DecoderConfig d = b.decoder();
            String schemaName = library.stream().filter(e -> e.path().equals(d.schemaPath()))
                    .map(SchemaEntry::name).findFirst().orElse(null);
            rows.add(new Row(b.topic(), d.format(), schemaName, d.messageType()));
        }
        return rows;
    }
}
