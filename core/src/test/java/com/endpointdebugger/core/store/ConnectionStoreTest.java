package com.endpointdebugger.core.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.core.model.TopicBinding;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectionStoreTest {

    @TempDir Path dir;

    private static ConnectionConfig conn(String name, int port) {
        return new ConnectionConfig(name, "zmq-sub", "localhost", port,
                List.of(new TopicBinding("md", new DecoderConfig("sbe", "/s/market.xml", null, Map.of())),
                        new TopicBinding("trade", new DecoderConfig("protobuf", "/s/trade.proto", "Trade", Map.of("k", "v")))),
                Map.of("rcvHwm", "100000"));
    }

    @Test
    void savedConnectionRoundTrips() {
        ConnectionConfig c = conn("a", 5555);
        new ConnectionStore(dir).save(c);
        assertThat(new ConnectionStore(dir).list()).containsExactly(c);
        assertThat(new ConnectionStore(dir).list().get(0).bindings().get(0).decoder().messageType()).isNull();
    }

    @Test
    void saveReplacesByName() {
        ConnectionStore s = new ConnectionStore(dir);
        s.save(conn("a", 1));
        s.save(conn("a", 2));
        assertThat(s.list()).hasSize(1);
        assertThat(s.list().get(0).port()).isEqualTo(2);
    }

    @Test
    void deleteRemoves() {
        ConnectionStore s = new ConnectionStore(dir);
        s.save(conn("a", 1));
        s.save(conn("b", 2));
        s.delete("a");
        assertThat(s.list()).extracting(ConnectionConfig::name).containsExactly("b");
    }

    @Test
    void corruptFileIsSetAsideAndStoreStartsEmpty() throws IOException {
        Files.writeString(dir.resolve("connections.json"), "{not json");
        assertThat(new ConnectionStore(dir).list()).isEmpty();
        try (Stream<Path> files = Files.list(dir)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .anyMatch(n -> n.startsWith("connections.json.corrupt-"));
        }
    }

    @Test
    void missingDirIsCreatedOnFirstWrite() {
        Path nested = dir.resolve("x/y");
        new ConnectionStore(nested).save(conn("a", 1));
        assertThat(nested.resolve("connections.json")).exists();
    }
}
