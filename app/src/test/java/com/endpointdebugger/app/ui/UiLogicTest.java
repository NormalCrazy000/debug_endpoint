package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.core.model.TopicBinding;
import com.endpointdebugger.core.store.SchemaEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UiLogicTest {

    @Test
    void optionsSurviveRowsAndBuild() {
        List<SchemaEntry> lib = List.of(new SchemaEntry("t.proto", "protobuf", "/s/t.proto"));
        ConnectionConfig saved = new ConnectionConfig("c", "zeromq-sub", "h", 1,
                List.of(new TopicBinding("trades.",
                        new DecoderConfig("protobuf", "/s/t.proto", "sample.Trade", Map.of("k", "v")))),
                Map.of("bufferCapacity", "500"));
        ConnectionConfig rebuilt = ConnectionForm.build(saved, "c", "zeromq-sub", "h", "1",
                ConnectionForm.rowsOf(saved, lib), lib);
        assertThat(rebuilt).isEqualTo(saved);
    }

    @Test
    void detailRebuildsOnlyWhenSelectionChanges() {
        DetailState d = new DetailState();
        assertThat(d.shouldRebuild(null)).isFalse();
        assertThat(d.shouldRebuild(5L)).isTrue();
        assertThat(d.shouldRebuild(5L)).isFalse();
        assertThat(d.shouldRebuild(6L)).isTrue();
        assertThat(d.shouldRebuild(null)).isTrue();
    }

    @Test
    void typeCacheLooksUpOncePerFileVersion(@TempDir Path dir) throws Exception {
        Path f = Files.writeString(dir.resolve("a.proto"), "x");
        AtomicInteger calls = new AtomicInteger();
        MessageTypeCache cache = new MessageTypeCache((fmt, p) -> {
            calls.incrementAndGet();
            return List.of("T");
        });
        assertThat(cache.peek("protobuf", f.toString())).isEmpty();
        assertThat(cache.get("protobuf", f.toString())).containsExactly("T");
        assertThat(cache.get("protobuf", f.toString())).containsExactly("T");
        assertThat(cache.peek("protobuf", f.toString())).isPresent();
        assertThat(calls).hasValue(1);
        Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(
                Files.getLastModifiedTime(f).toMillis() + 5000));
        cache.get("protobuf", f.toString());
        assertThat(calls).hasValue(2);
    }

    @Test
    void typeIsKeptAcrossSchemaReset() {
        assertThat(ConnectionForm.typeToKeep(null, "sample.Trade")).isEqualTo("sample.Trade");
        assertThat(ConnectionForm.typeToKeep("sample.Quote", null)).isEqualTo("sample.Quote");
        assertThat(ConnectionForm.typeToKeep(null, null)).isNull();
    }

    @Test
    void schemaNamesAreDisambiguated() {
        List<SchemaEntry> lib = List.of(new SchemaEntry("common.proto", "protobuf", "/a/x/common.proto"));
        assertThat(SchemaNaming.nameFor(Path.of("/a/x/common.proto"), lib)).isEmpty();
        assertThat(SchemaNaming.nameFor(Path.of("/a/y/trade.proto"), lib)).contains("trade.proto");
        assertThat(SchemaNaming.nameFor(Path.of("/b/y/common.proto"), lib)).contains("common.proto (y)");
        List<SchemaEntry> lib2 = List.of(lib.get(0), new SchemaEntry("common.proto (y)", "protobuf", "/b/y/common.proto"));
        assertThat(SchemaNaming.nameFor(Path.of("/c/y/common.proto"), lib2)).contains("common.proto (y) 2");
    }
}
