package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.protocol.ProtocolPlugin;
import javafx.beans.property.BooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;

/**
 * Right-hand panel of a connection, read top to bottom: endpoint, topic bindings, actions.
 * Layout only: the widgets and their behavior belong to {@link ConnectionTab}.
 */
final class ConnectionPanel extends VBox {
    static final double WIDTH = 300;
    static final double COLLAPSED_WIDTH = 44;

    ConnectionPanel(ComboBox<ProtocolPlugin> protocol, Label endpointPrefix, TextField host, TextField port,
                    BindingsEditor bindings, ToggleButton connect, Button save, BooleanProperty collapsed) {
        super(10);
        getStyleClass().add("surface");

        Button collapse = iconButton(Material2AL.CHEVRON_RIGHT, I18n.t("panel.hide"));
        collapse.setOnAction(e -> collapsed.set(true));
        HBox header = header(I18n.t("panel.connection"), collapse);

        protocol.setMaxWidth(Double.MAX_VALUE);
        host.setMinWidth(0);
        HBox.setHgrow(host, Priority.ALWAYS);
        port.setMinWidth(Region.USE_PREF_SIZE);
        endpointPrefix.setMinWidth(Region.USE_PREF_SIZE);
        HBox endpoint = new HBox(6, endpointPrefix, host, new Label(":"), port);
        endpoint.setAlignment(Pos.CENTER_LEFT);

        HBox topics = header(I18n.t("panel.topics"), bindings.addButton());
        VBox.setVgrow(bindings, Priority.ALWAYS);

        connect.getStyleClass().add("primary");
        connect.setMaxWidth(Double.MAX_VALUE);
        save.setMaxWidth(Double.MAX_VALUE);
        VBox open = new VBox(10, header, protocol, endpoint, topics, bindings, connect, save);
        VBox.setVgrow(open, Priority.ALWAYS);

        Button expand = iconButton(Material2AL.CHEVRON_LEFT, I18n.t("panel.show"));
        expand.setOnAction(e -> collapsed.set(false));
        VBox strip = new VBox(expand);
        strip.setAlignment(Pos.TOP_CENTER);

        Runnable layout = () -> {
            boolean c = collapsed.get();
            getChildren().setAll(c ? strip : open);
            double w = c ? COLLAPSED_WIDTH : WIDTH;
            setMinWidth(w);
            setPrefWidth(w);
            setMaxWidth(w);
        };
        collapsed.addListener((o, a, b) -> layout.run());
        layout.run();
    }

    static Button iconButton(org.kordamp.ikonli.Ikon icon, String tip) {
        Button b = new Button(null, new FontIcon(icon));
        b.getStyleClass().add("icon-button");
        b.setTooltip(new Tooltip(tip));
        return b;
    }

    static HBox header(String title, javafx.scene.Node action) {
        Label l = new Label(title);
        l.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox h = new HBox(6, l, spacer, action);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }
}
