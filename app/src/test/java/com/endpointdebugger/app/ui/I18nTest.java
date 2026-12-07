package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class I18nTest {
    private static final Pattern KEY_USE = Pattern.compile("I18n\\.t\\(\\s*\"([^\"]+)\"");

    @AfterEach
    void reset() {
        I18n.init(Language.EN);
    }

    @Test
    void bothBundlesHaveTheSameKeys() throws IOException {
        // each file on its own: a bundle's keySet() also holds its parent's keys
        assertThat(keysOf("messages_it.properties")).isEqualTo(keysOf("messages.properties"));
    }

    private static Set<String> keysOf(String file) throws IOException {
        Properties p = new Properties();
        try (InputStream in = I18n.class.getResourceAsStream("/com/endpointdebugger/app/" + file)) {
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p.stringPropertyNames();
    }

    @Test
    void englishBundleIsUsedEvenWhenTheDefaultLocaleIsItalian() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.ITALY);
            I18n.init(Language.EN);
            assertThat(I18n.t("restart.hint")).isEqualTo("Restart the app to apply");
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void translatesAndFormatsArguments() {
        I18n.init(Language.IT);
        assertThat(I18n.t("restart.hint")).isEqualTo("Riavvia l'app per applicare");
        assertThat(I18n.t("schema.unsupported", "a.txt")).isEqualTo("File di schema non supportato: a.txt");
        I18n.init(Language.EN);
        assertThat(I18n.t("schema.unsupported", "a.txt")).isEqualTo("Unsupported schema file: a.txt");
    }

    @Test
    void everyCaptureStatusIsTranslated() {
        for (String status : List.of("disconnected", "waiting for messages", "receiving", "paused")) {
            String key = ConnectionTab.statusKey(status);
            assertThat(I18n.bundle(Language.EN).containsKey(key)).as(status).isTrue();
            I18n.init(Language.EN);
            assertThat(I18n.t(key)).isEqualTo(status);
            I18n.init(Language.IT);
            assertThat(I18n.t(key)).isNotEqualTo(status);
        }
    }

    @Test
    void everyKeyUsedInTheCodeIsInTheBundles() throws IOException {
        Set<String> used;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            used = files.filter(p -> p.toString().endsWith(".java")).flatMap(I18nTest::keysIn)
                    .collect(Collectors.toSet());
        }
        assertThat(used).isNotEmpty();
        assertThat(I18n.bundle(Language.EN).keySet()).containsAll(used);
    }

    private static Stream<String> keysIn(Path file) {
        try {
            Matcher m = KEY_USE.matcher(Files.readString(file));
            return m.results().map(r -> r.group(1)).toList().stream();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
