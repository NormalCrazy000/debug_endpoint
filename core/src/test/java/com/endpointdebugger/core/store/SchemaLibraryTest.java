package com.endpointdebugger.core.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SchemaLibraryTest {

    @TempDir Path dir;

    @Test
    void schemaLibraryAddReplaceRemove() {
        SchemaLibrary lib = new SchemaLibrary(dir);
        lib.add(new SchemaEntry("md", "sbe", "/a.xml"));
        lib.add(new SchemaEntry("trade", "protobuf", "/t.proto"));
        lib.add(new SchemaEntry("md", "sbe", "/b.xml"));
        assertThat(new SchemaLibrary(dir).list())
                .containsExactlyInAnyOrder(new SchemaEntry("md", "sbe", "/b.xml"),
                        new SchemaEntry("trade", "protobuf", "/t.proto"));
        lib.remove("md");
        assertThat(lib.list()).containsExactly(new SchemaEntry("trade", "protobuf", "/t.proto"));
    }
}
