package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.store.Settings;
import com.endpointdebugger.core.store.SettingsStore;
import javafx.geometry.Pos;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;

/** The UI language: saves the choice, which applies at the next start, and says so below the selector. */
final class LanguageSelector extends VBox {

    LanguageSelector(SettingsStore settings) {
        super(4);
        ComboBox<Language> combo = new ComboBox<>();
        combo.getItems().addAll(Language.values());
        combo.setValue(I18n.language());
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(Language l) {
                return l == null ? "" : l.displayName();
            }

            @Override
            public Language fromString(String s) {
                return null;
            }
        });
        Label hint = new Label();
        hint.getStyleClass().add("placeholder");
        hint.setWrapText(true);
        hint.visibleProperty().bind(hint.textProperty().isNotEmpty());
        hint.managedProperty().bind(hint.visibleProperty());
        combo.valueProperty().addListener((o, a, chosen) -> {
            settings.save(new Settings(chosen.code()));
            hint.setText(hint(chosen));
        });
        HBox row = new HBox(6, new FontIcon(Material2AL.LANGUAGE), combo);
        row.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(row, hint);
    }

    /** The restart hint, written in the chosen language; empty when that is the language the UI was built in. */
    static String hint(Language chosen) {
        return chosen == I18n.language() ? "" : I18n.t(chosen, "restart.hint");
    }
}
