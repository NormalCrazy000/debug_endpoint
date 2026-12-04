package com.endpointdebugger.core.decode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecoderConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DecoderRegistryTest {

    static final class FakeFactory implements DecoderFactory {
        @Override
        public String format() {
            return "fake";
        }

        @Override
        public PayloadDecoder create(DecoderConfig cfg) {
            return payload -> new DecodeResult.Failed("fake");
        }

        @Override
        public List<String> messageTypes(Path schema) {
            return List.of("A", "B");
        }
    }

    final DecoderRegistry registry = new DecoderRegistry(List.of(new FakeFactory()));

    @Test
    void missingSchemaFileFailsWithPath() {
        assertThatThrownBy(() -> registry.create(new DecoderConfig("fake", "/no/such.xml", null, Map.of())))
                .isInstanceOf(SchemaException.class)
                .hasMessage("schema file not found: /no/such.xml");
        assertThatThrownBy(() -> registry.messageTypes("fake", "/no/such.xml"))
                .isInstanceOf(SchemaException.class)
                .hasMessage("schema file not found: /no/such.xml");
    }

    @Test
    void unknownFormatFails(@TempDir Path dir) throws IOException {
        Path schema = Files.writeString(dir.resolve("s.xml"), "x");
        assertThatThrownBy(() -> registry.create(new DecoderConfig("zzz", schema.toString(), null, Map.of())))
                .isInstanceOf(SchemaException.class)
                .hasMessage("unknown format: zzz");
    }

    @Test
    void delegatesWhenSchemaExists(@TempDir Path dir) throws Exception {
        Path schema = Files.writeString(dir.resolve("s.xml"), "x");
        assertThat(registry.formats()).containsExactly("fake");
        assertThat(registry.create(new DecoderConfig("fake", schema.toString(), null, Map.of()))).isNotNull();
        assertThat(registry.messageTypes("fake", schema.toString())).containsExactly("A", "B");
    }
}
