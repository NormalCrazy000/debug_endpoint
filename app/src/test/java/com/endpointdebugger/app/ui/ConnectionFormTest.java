package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.store.SchemaEntry;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConnectionFormTest {
    private static final List<SchemaEntry> LIBRARY = List.of(
            new SchemaEntry("market-data.xml", "sbe", "/s/market-data.xml"),
            new SchemaEntry("trade.proto", "protobuf", "/s/trade.proto"));

    @Test
    void mapsFileExtensionToFormat() {
        assertThat(ConnectionForm.formatForFileName("a.xml")).contains("sbe");
        assertThat(ConnectionForm.formatForFileName("A.PROTO")).contains("protobuf");
        assertThat(ConnectionForm.formatForFileName("x.desc")).contains("protobuf");
        assertThat(ConnectionForm.formatForFileName("x.pb")).contains("protobuf");
        assertThat(ConnectionForm.formatForFileName("x.txt")).isEmpty();
        assertThat(ConnectionForm.formatForFileName("noext")).isEmpty();
    }

    @Test
    void buildsConfigFromRows() {
        List<ConnectionForm.Row> rows = List.of(
                new ConnectionForm.Row("prices.", "sbe", "market-data.xml", null),
                new ConnectionForm.Row("trades.", "protobuf", "trade.proto", "sample.Trade"));
        ConnectionConfig cfg = ConnectionForm.build("n", "zeromq-sub", " 127.0.0.1 ", "5556", rows, LIBRARY);
        assertThat(cfg.host()).isEqualTo("127.0.0.1");
        assertThat(cfg.port()).isEqualTo(5556);
        assertThat(cfg.bindings()).hasSize(2);
        assertThat(cfg.bindings().get(0).decoder().schemaPath()).isEqualTo("/s/market-data.xml");
        assertThat(cfg.bindings().get(0).decoder().messageType()).isNull();
        assertThat(cfg.bindings().get(1).decoder().messageType()).isEqualTo("sample.Trade");
        assertThat(ConnectionForm.rowsOf(cfg, LIBRARY)).isEqualTo(rows);
    }

    @Test
    void rejectsBadInput() {
        assertThatThrownBy(() -> ConnectionForm.build("n", "p", "h", "abc", List.of(new ConnectionForm.Row("", "sbe", "market-data.xml", null)), LIBRARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("port");
        assertThatThrownBy(() -> ConnectionForm.build("n", "p", "h", "70000", List.of(new ConnectionForm.Row("", "sbe", "market-data.xml", null)), LIBRARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("port");
        assertThatThrownBy(() -> ConnectionForm.build("n", "p", " ", "1", List.of(new ConnectionForm.Row("", "sbe", "market-data.xml", null)), LIBRARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("host");
        assertThatThrownBy(() -> ConnectionForm.build("n", "p", "h", "1",
                List.of(new ConnectionForm.Row("t", "sbe", null, null)), LIBRARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("schema");
        assertThatThrownBy(() -> ConnectionForm.build("n", "p", "h", "1",
                List.of(new ConnectionForm.Row("t", "protobuf", "trade.proto", null)), LIBRARY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("message type");
    }

    @Test
    void rejectsZeroTopicRows() {
        assertThatThrownBy(() -> ConnectionForm.build("n", "p", "h", "1", List.of(), LIBRARY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("add at least one topic (an empty topic means everything)");
    }
}
