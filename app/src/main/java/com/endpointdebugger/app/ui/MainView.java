package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.store.ConnectionStore;
import com.endpointdebugger.core.store.SchemaLibrary;
import com.endpointdebugger.core.store.SettingsStore;
import java.util.List;
import java.util.Map;
import javafx.collections.FXCollections;
import javafx.collections.ObservableMap;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;

/** Window content: sidebar, the open connections, and the selected connection's panel. */
public final class MainView extends HBox {
    private final ProtocolRegistry protocols;
    private final DecoderRegistry decoders;
    private final ConnectionStore store;
    private final Sidebar sidebar;
    private final TabPane tabs = new TabPane();
    private final StackPane right = new StackPane();
    private final OpenConnections<ConnectionTab> open = new OpenConnections<>();
    private final ObservableMap<String, ConnectionState> states = FXCollections.observableHashMap();

    public MainView(ProtocolRegistry protocols, DecoderRegistry decoders, ConnectionStore store,
                    SchemaLibrary schemaLibrary, SettingsStore settings) {
        super(10);
        this.protocols = protocols;
        this.decoders = decoders;
        this.store = store;
        this.sidebar = new Sidebar(store, schemaLibrary, settings, this::open, this::openNew, states);
        setPadding(new Insets(10));

        Label placeholder = new Label(I18n.t("main.placeholder"));
        placeholder.getStyleClass().add("placeholder");
        placeholder.visibleProperty().bind(javafx.beans.binding.Bindings.isEmpty(tabs.getTabs()));
        StackPane center = new StackPane(tabs, placeholder);
        HBox.setHgrow(center, Priority.ALWAYS);

        right.visibleProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(tabs.getTabs()));
        right.managedProperty().bind(right.visibleProperty());
        tabs.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> showPanel(b));

        getChildren().addAll(sidebar, center, right);
    }

    private void showPanel(Tab t) {
        right.getChildren().setAll(t instanceof ConnectionTab c ? List.of(c.panel()) : List.of());
    }

    private void openNew() {
        open(new ConnectionConfig(null, protocols.all().isEmpty() ? "" : protocols.all().get(0).id(), "127.0.0.1",
                5556, List.of(), Map.of()));
    }

    /** Opens a connection, or brings its tab to the front if it is already open. */
    private void open(ConnectionConfig cfg) {
        if (cfg.name() != null) {
            var existing = open.find(cfg.name());
            if (existing.isPresent()) {
                tabs.getSelectionModel().select(existing.get());
                return;
            }
        }
        ConnectionTab[] self = new ConnectionTab[1];
        ConnectionTab tab = new ConnectionTab(cfg, protocols, decoders, store, sidebar.schemas(), saved -> {
            rename(self[0], saved.name());
            sidebar.reload();
        });
        self[0] = tab;
        if (cfg.name() != null) {
            rename(tab, cfg.name());
        }
        tab.stateProperty().addListener((o, a, b) -> open.nameOf(tab).ifPresent(n -> states.put(n, b)));
        tab.setOnClosed(e -> {
            tab.dispose();
            open.nameOf(tab).ifPresent(states::remove);
            open.remove(tab);
        });
        tabs.getTabs().add(tab);
        tabs.getSelectionModel().select(tab);
    }

    private void rename(ConnectionTab tab, String name) {
        open.nameOf(tab).ifPresent(states::remove);
        // the name may belong to another tab: that tab loses it, and its dot entry with it
        open.rename(tab, name);
        states.put(name, tab.stateProperty().get());
    }

    /** Closes every tab's connection. */
    public void close() {
        for (var t : List.copyOf(tabs.getTabs())) {
            if (t instanceof ConnectionTab c) {
                c.dispose();
            }
        }
    }
}
