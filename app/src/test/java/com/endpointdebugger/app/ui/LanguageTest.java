package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;

class LanguageTest {
    @Test
    void savedLanguageWinsOverTheOs() {
        assertThat(Language.resolve("en", Locale.ITALY)).isEqualTo(Language.EN);
        assertThat(Language.resolve("it", Locale.US)).isEqualTo(Language.IT);
    }

    @Test
    void missingOrUnknownSavedLanguageFollowsTheOs() {
        assertThat(Language.resolve(null, Locale.ITALY)).isEqualTo(Language.IT);
        assertThat(Language.resolve("fr", Locale.ITALIAN)).isEqualTo(Language.IT);
    }

    @Test
    void osLanguagesOtherThanItalianGiveEnglish() {
        assertThat(Language.resolve(null, Locale.US)).isEqualTo(Language.EN);
        assertThat(Language.resolve(null, Locale.GERMANY)).isEqualTo(Language.EN);
    }

    @Test
    void namesAreWrittenInTheirOwnLanguage() {
        assertThat(Language.IT.displayName()).isEqualTo("Italiano");
        assertThat(Language.EN.displayName()).isEqualTo("English");
    }
}
