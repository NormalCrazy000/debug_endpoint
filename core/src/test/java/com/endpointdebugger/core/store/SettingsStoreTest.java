package com.endpointdebugger.core.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsStoreTest {

    @TempDir Path dir;

    @Test
    void missingFileHasNoLanguage() {
        assertThat(new SettingsStore(dir).load().language()).isNull();
    }

    @Test
    void savedSettingsRoundTrip() {
        new SettingsStore(dir).save(new Settings("it"));
        assertThat(new SettingsStore(dir).load()).isEqualTo(new Settings("it"));
    }

    @Test
    void unknownFieldsAreIgnored() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{\"language\":\"it\",\"other\":1}");
        assertThat(new SettingsStore(dir).load().language()).isEqualTo("it");
    }

    @Test
    void corruptFileIsSetAsideAndHasNoLanguage() throws IOException {
        Files.writeString(dir.resolve("settings.json"), "{not json");
        assertThat(new SettingsStore(dir).load().language()).isNull();
        try (Stream<Path> files = Files.list(dir)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .anyMatch(n -> n.startsWith("settings.json.corrupt-"));
        }
    }
}
