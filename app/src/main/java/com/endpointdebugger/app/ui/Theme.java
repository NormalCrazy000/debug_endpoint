package com.endpointdebugger.app.ui;

import atlantafx.base.theme.PrimerDark;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;

/** The dark theme: AtlantaFX PrimerDark as the base, {@code app.css} on top with the app's palette and shapes. */
public final class Theme {
    private static final String CSS = "/com/endpointdebugger/app/app.css";

    private Theme() {
    }

    /** Sets the dark base for every scene, dialogs included. Call before building any UI. */
    public static void install() {
        Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());
    }

    /** External form of the app stylesheet. */
    public static String stylesheet() {
        return Theme.class.getResource(CSS).toExternalForm();
    }

    public static void apply(Scene scene) {
        scene.getStylesheets().add(stylesheet());
    }

    /** Gives a dialog the app stylesheet: dialogs get their own scene and would otherwise miss the palette. */
    static <T extends Dialog<?>> T style(T dialog) {
        dialog.getDialogPane().getStylesheets().add(stylesheet());
        return dialog;
    }
}
