package com.endpointdebugger.app.ui;

import java.text.MessageFormat;
import java.util.ResourceBundle;

/**
 * The UI texts, from the {@code messages} bundles. Texts are read when a control is built, so {@link #init} must run
 * before building any UI. Every text is a {@link MessageFormat} pattern: a literal apostrophe is written {@code ''}.
 */
public final class I18n {
    private static final String BUNDLE = "com.endpointdebugger.app.messages";
    private static Language language = Language.EN;
    private static ResourceBundle bundle = bundle(language);

    private I18n() {
    }

    public static void init(Language chosen) {
        language = chosen;
        bundle = bundle(chosen);
    }

    /** The language the UI was built in. */
    public static Language language() {
        return language;
    }

    static ResourceBundle bundle(Language language) {
        // no fallback to the default locale: English is the base bundle, not a messages_en
        return ResourceBundle.getBundle(BUNDLE, language.locale(),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    public static String t(String key, Object... args) {
        return new MessageFormat(bundle.getString(key), language.locale()).format(args);
    }

    /** A text in a language other than the UI's, e.g. a hint about switching to it. */
    static String t(Language in, String key, Object... args) {
        return new MessageFormat(bundle(in).getString(key), in.locale()).format(args);
    }
}
