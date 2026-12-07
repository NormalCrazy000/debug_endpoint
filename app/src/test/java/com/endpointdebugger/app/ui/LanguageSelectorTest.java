package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LanguageSelectorTest {
    @AfterEach
    void reset() {
        I18n.init(Language.EN);
    }

    @Test
    void noHintWhenTheCurrentLanguageIsChosen() {
        I18n.init(Language.IT);
        assertThat(LanguageSelector.hint(Language.IT)).isEmpty();
    }

    @Test
    void hintIsWrittenInTheChosenLanguage() {
        I18n.init(Language.EN);
        assertThat(LanguageSelector.hint(Language.IT)).isEqualTo("Riavvia l'app per applicare");
        I18n.init(Language.IT);
        assertThat(LanguageSelector.hint(Language.EN)).isEqualTo("Restart the app to apply");
    }
}
