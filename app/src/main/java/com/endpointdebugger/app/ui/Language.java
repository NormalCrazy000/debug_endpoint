package com.endpointdebugger.app.ui;

import java.util.Locale;

/** The languages the UI can be shown in. */
public enum Language {
    EN("en", "English"),
    IT("it", "Italiano");

    private final String code;
    private final String displayName;

    Language(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String code() {
        return code;
    }

    /** The language's name, written in that language. */
    public String displayName() {
        return displayName;
    }

    public Locale locale() {
        return Locale.forLanguageTag(code);
    }

    /** The saved language if it is a known one, otherwise Italian for an Italian OS and English for any other. */
    public static Language resolve(String saved, Locale os) {
        for (Language l : values()) {
            if (l.code.equals(saved)) {
                return l;
            }
        }
        return IT.code.equals(os.getLanguage()) ? IT : EN;
    }
}
