package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.store.ConnectionStore;
import com.endpointdebugger.core.store.SchemaLibrary;
import java.util.List;
import java.util.Map;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;

/** Window content: sidebar plus a tab pane of connections. */
public final class MainView extends BorderPane {
    private final ProtocolRegistry protocols;
    private final DecoderRegistry decoders;
    private final ConnectionStore store;
    private final Sidebar sidebar;
    private final TabPane tabs = new TabPane();

    public MainView(ProtocolRegistry protocols, DecoderRegistry decoders, ConnectionStore store,
                    SchemaLibrary schemaLibrary) {
        this.protocols = protocols;
        this.decoders = decoders;
        this.store = store;
        this.sidebar = new Sidebar(store, schemaLibrary, this::open);

        Button newTab = new Button("+ New connection");
        newTab.setOnAction(e -> open(new ConnectionConfig(null,
                protocols.all().isEmpty() ? "" : protocols.all().get(0).id(), "127.0.0.1", 5556, List.of(),
                Map.of())));
        HBox bar = new HBox(newTab);
        bar.setPadding(new Insets(4, 8, 4, 8));

        BorderPane right = new BorderPane(tabs);
        right.setTop(bar);
        SplitPane split = new SplitPane(sidebar, right);
        split.setDividerPositions(0.2);
        setCenter(split);
    }

    private void open(ConnectionConfig cfg) {
        ConnectionTab tab = new ConnectionTab(cfg, protocols, decoders, store, sidebar.schemas(),
                saved -> sidebar.reload());
        tabs.getTabs().add(tab);
        tabs.getSelectionModel().select(tab);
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
