package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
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
    void bothBundlesHaveTheSameKeys() {
        assertThat(I18n.bundle(Language.IT).keySet()).isEqualTo(I18n.bundle(Language.EN).keySet());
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
    void everyKeyUsedInTheCodeIsInTheBundles() throws IOException {
        Set<String> used;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            used = files.filter(p -> p.toString().endsWith(".java")).flatMap(I18nTest::keysIn)
                    .collect(Collectors.toSet());
        }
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
