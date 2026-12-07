package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ThemeTest {
    @Test
    void stylesheetIsOnTheClasspath() {
        assertThat(Theme.stylesheet()).endsWith("com/endpointdebugger/app/app.css");
    }

    @Test
    void stylesheetCarriesThePalette() throws Exception {
        String css = new String(Theme.class.getResourceAsStream("/com/endpointdebugger/app/app.css").readAllBytes(),
                StandardCharsets.UTF_8).toLowerCase();
        assertThat(css).contains("#111418", "#1b2026", "#262c35", "#e1e2e8", "#8d929c", "#9ecaff", "#003258",
                "#2b3e56", "#f2b8b5", "#7fd99a", "#5a5f70");
        assertThat(css).contains(".dot-idle", ".dot-connecting", ".dot-connected", ".dot-error",
                ".invalid", ".hex", ".binding-card", ".failed-row");
    }
}
