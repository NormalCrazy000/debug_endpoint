package com.endpointdebugger.app.ui;

import com.endpointdebugger.app.CaptureController;
import com.endpointdebugger.app.HexDump;
import com.endpointdebugger.app.ViewSnapshot;
import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.filter.FilterSyntaxException;
import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.endpointdebugger.core.protocol.ProtocolPlugin;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.store.ConnectionStore;
import com.endpointdebugger.core.store.SchemaEntry;
import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.animation.KeyFrame;
import javafx.application.Platform;
import javafx.animation.Timeline;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** One endpoint connection: configuration, live message table and decoded detail. */
final class ConnectionTab extends Tab {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private final ProtocolRegistry protocols;
    private final DecoderRegistry decoders;
    private final ConnectionStore store;
    private final ObservableList<SchemaEntry> library;
    private final Consumer<ConnectionConfig> onSaved;

    private String name;
    private CaptureController controller;
    private final Timeline refresh = new Timeline(new KeyFrame(Duration.millis(100), e -> refresh()));

    private final ComboBox<ProtocolPlugin> protocol = new ComboBox<>();
    private final TextField host = new TextField("127.0.0.1");
    private final TextField port = new TextField("5556");
    private final ToggleButton connect = new ToggleButton("Connect");
    private final BindingsEditor bindings;
    private final TextField filter = new TextField();
    private final Tooltip filterTip = new Tooltip();
    private final ToggleButton pause = new ToggleButton("Pause");
    private final Label rate = new Label("0 msg/s");
    private final Label dropped = new Label("dropped: 0");
    private final Label status = new Label("disconnected");
    private final Label hwm = new Label();
    private final TableView<CapturedMessage> table = new TableView<>();
    private final ObservableList<CapturedMessage> items = FXCollections.observableArrayList();
    private final TreeView<DecodedNode> tree = new TreeView<>();
    private final TextArea hex = new TextArea();

    private int shownCount = -1;
    private long shownLastSeq = -1;
    private boolean filterChanged;
    private boolean restoring;
    private boolean disposed;
    private final DetailState detail = new DetailState();
    private final ConnectionConfig base;

    ConnectionTab(ConnectionConfig initial, ProtocolRegistry protocols, DecoderRegistry decoders,
                  ConnectionStore store, ObservableList<SchemaEntry> library, Consumer<ConnectionConfig> onSaved) {
        this.protocols = protocols;
        this.decoders = decoders;
        this.store = store;
        this.library = library;
        this.onSaved = onSaved;
        this.name = initial.name();
        this.base = initial;
        this.bindings = new BindingsEditor(decoders, new MessageTypeCache(decoders::messageTypes), library);
        setText(name == null ? "New connection" : name);

        protocol.getItems().addAll(protocols.all());
        protocol.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(ProtocolPlugin p) {
                return p == null ? "" : p.displayName();
            }

            @Override
            public ProtocolPlugin fromString(String s) {
                return null;
            }
        });
        protocol.getItems().stream().filter(p -> p.id().equals(initial.protocol())).findFirst()
                .or(() -> protocol.getItems().stream().findFirst()).ifPresent(protocol::setValue);
        host.setText(initial.host());
        port.setText(String.valueOf(initial.port()));
        port.setPrefColumnCount(5);
        List<ConnectionForm.Row> initialRows = ConnectionForm.rowsOf(initial, library);
        // a connection needs at least one topic; an empty topic subscribes to everything
        bindings.setRows(initialRows.isEmpty() ? List.of(new ConnectionForm.Row("", "sbe", null, null)) : initialRows);

        buildContent();
        refresh.setCycleCount(Timeline.INDEFINITE);
        setOnClosed(e -> dispose());
    }

    private void buildContent() {
        connect.setOnAction(e -> {
            if (connect.isSelected()) {
                doConnect();
            } else {
                doDisconnect();
            }
        });
        Button save = new Button("Save");
        save.setOnAction(e -> save());
        HBox top = new HBox(8, protocol, new Label(endpointPrefix()), host, new Label(":"), port, connect, save);
        top.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        filter.setPromptText("filter, e.g. symbol = EURUSD");
        filter.setTooltip(filterTip);
        filter.textProperty().addListener((o, a, b) -> applyFilter());
        HBox.setHgrow(filter, Priority.ALWAYS);
        pause.setOnAction(e -> {
            if (controller != null) {
                controller.setPaused(pause.isSelected());
            }
        });
        Button clear = new Button("Clear");
        clear.setOnAction(e -> {
            if (controller != null) {
                controller.clear();
            }
            filterChanged = true;
        });
        HBox bar = new HBox(8, new Label("Filter:"), filter, pause, clear, rate, dropped, status, hwm);
        bar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        VBox config = new VBox(8, top, bindings, bar);
        config.setPadding(new Insets(8));

        buildTable();
        tree.setShowRoot(false);
        tree.setCellFactory(v -> new TreeCell<>() {
            @Override
            protected void updateItem(DecodedNode n, boolean empty) {
                super.updateItem(n, empty);
                if (empty || n == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    setText(n.value() == null ? n.name() : n.name() + ": " + n.value());
                    setTooltip(n.type() == null ? null : new Tooltip(n.type()));
                }
            }
        });
        hex.setEditable(false);
        hex.getStyleClass().add("hex");
        SplitPane detail = new SplitPane(tree, hex);
        SplitPane center = new SplitPane(table, detail);
        center.setOrientation(Orientation.VERTICAL);
        center.setDividerPositions(0.6);

        VBox root = new VBox(config, center);
        VBox.setVgrow(center, Priority.ALWAYS);
        setContent(root);
    }

    private String endpointPrefix() {
        ProtocolPlugin p = protocol.getValue();
        return p == null ? "" : p.endpointPrefix();
    }

    private void buildTable() {
        TableColumn<CapturedMessage, String> time = new TableColumn<>("Time");
        time.setCellValueFactory(c -> new SimpleStringProperty(
                TIME.format(LocalTime.ofInstant(c.getValue().receivedAt(), ZONE))));
        TableColumn<CapturedMessage, String> topic = new TableColumn<>("Topic");
        topic.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().key()));
        TableColumn<CapturedMessage, String> type = new TableColumn<>("Type");
        type.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().result() instanceof DecodeResult.Ok ok ? ok.typeName()
                        : "\u26a0 " + ((DecodeResult.Failed) c.getValue().result()).error()));
        TableColumn<CapturedMessage, String> size = new TableColumn<>("Size");
        size.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().payloadSize() + " B"));
        time.setPrefWidth(110);
        topic.setPrefWidth(150);
        type.setPrefWidth(420);
        size.setPrefWidth(80);
        // sorting would reorder rows under the selection restore, which matches rows by position
        List.of(time, topic, type, size).forEach(c -> c.setSortable(false));
        table.getColumns().addAll(List.of(time, topic, type, size));
        table.setItems(items);
        table.setPlaceholder(new Label("No messages"));
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (!restoring) {
                showDetail(b);
            }
        });
    }

    private void doConnect() {
        ConnectionConfig cfg;
        try {
            cfg = currentConfig();
        } catch (IllegalArgumentException e) {
            error("Cannot connect", e.getMessage());
            connect.setSelected(false);
            return;
        }
        CaptureController c = new CaptureController(cfg, protocols, decoders, Clock.systemUTC());
        // connect() builds the decoders and may run protoc: keep it off the FX thread
        connect.setDisable(true);
        connect.setText("Connecting...");
        Background.run(() -> {
            Throwable failure = null;
            try {
                c.connect();
            } catch (SchemaException | RuntimeException e) {
                failure = e;
            }
            Throwable failed = failure;
            Platform.runLater(() -> finishConnect(c, failed));
        });
    }

    private void finishConnect(CaptureController c, Throwable failure) {
        connect.setDisable(false);
        if (disposed || failure != null) {
            c.close();
            connect.setText("Connect");
            connect.setSelected(false);
            if (failure instanceof SchemaException) {
                error("Schema problem", failure.getMessage());
            } else if (failure != null) {
                error("Cannot connect", String.valueOf(failure.getMessage()));
            }
            return;
        }
        controller = c;
        applyFilter();
        connect.setText("Disconnect");
        bindings.setEditable(false);
        protocol.setDisable(true);
        host.setDisable(true);
        port.setDisable(true);
        shownCount = -1;
        refresh.play();
    }

    private void doDisconnect() {
        refresh.stop();
        if (controller != null) {
            controller.close();
            controller = null;
        }
        connect.setText("Connect");
        connect.setSelected(false);
        pause.setSelected(false);
        bindings.setEditable(true);
        protocol.setDisable(false);
        host.setDisable(false);
        port.setDisable(false);
        status.setText("disconnected");
        rate.setText("0 msg/s");
        hwm.setText("");
        items.clear();
        shownCount = -1;
    }

    private void applyFilter() {
        if (controller == null) {
            return;
        }
        try {
            controller.setFilter(filter.getText());
            filter.getStyleClass().remove("invalid");
            filterTip.setText("");
            filter.setTooltip(null);
            filterChanged = true;
        } catch (FilterSyntaxException e) {
            if (!filter.getStyleClass().contains("invalid")) {
                filter.getStyleClass().add("invalid");
            }
            filterTip.setText(e.getMessage());
            filter.setTooltip(filterTip);
        }
    }

    private void refresh() {
        if (controller == null) {
            return;
        }
        ViewSnapshot v = controller.view();
        rate.setText(String.format("%,.0f msg/s", v.ratePerSecond()));
        dropped.setText("dropped: " + v.dropped());
        String err = v.sessionInfo().get("error");
        status.setText(err == null ? v.status() : "error: " + err);
        String h = v.sessionInfo().get("RCVHWM");
        hwm.setText(h == null ? "" : "RCVHWM " + h);

        List<CapturedMessage> rows = v.rows();
        long lastSeq = rows.isEmpty() ? -1 : rows.get(rows.size() - 1).seq();
        if (rows.size() == shownCount && lastSeq == shownLastSeq && !filterChanged) {
            return;
        }
        shownCount = rows.size();
        shownLastSeq = lastSeq;
        filterChanged = false;
        replaceItems(rows);
    }

    private void replaceItems(List<CapturedMessage> rows) {
        CapturedMessage selected = table.getSelectionModel().getSelectedItem();
        boolean atBottom = atBottom();
        // setAll clears the selection; ignore those events so the detail pane is not rebuilt each refresh
        restoring = true;
        boolean found = false;
        try {
            items.setAll(rows);
            if (selected != null) {
                for (int i = 0; i < rows.size(); i++) {
                    if (rows.get(i).seq() == selected.seq()) {
                        table.getSelectionModel().select(i);
                        found = true;
                        break;
                    }
                }
            }
        } finally {
            restoring = false;
        }
        if (selected != null && !found) {
            showDetail(null);
        }
        if (atBottom && !rows.isEmpty()) {
            table.scrollTo(rows.size() - 1);
        }
    }

    private boolean atBottom() {
        Node bar = table.lookup(".scroll-bar:vertical");
        if (bar instanceof ScrollBar sb && sb.isVisible()) {
            return sb.getValue() >= sb.getMax() - 0.001;
        }
        return true;
    }

    private void showDetail(CapturedMessage m) {
        if (!detail.shouldRebuild(m == null ? null : m.seq())) {
            return;
        }
        if (m == null) {
            tree.setRoot(null);
            hex.clear();
            return;
        }
        DecodedNode root = m.result() instanceof DecodeResult.Ok ok ? ok.root()
                : DecodedNode.leaf("error", null, ((DecodeResult.Failed) m.result()).error());
        TreeItem<DecodedNode> top = new TreeItem<>(null);
        top.getChildren().add(toItem(root));
        top.setExpanded(true);
        tree.setRoot(top);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < m.frames().size(); i++) {
            byte[] f = m.frames().get(i);
            sb.append("frame ").append(i).append(" (").append(f.length).append(" B)\n").append(HexDump.format(f))
                    .append('\n');
        }
        hex.setText(sb.toString());
    }

    private static TreeItem<DecodedNode> toItem(DecodedNode n) {
        TreeItem<DecodedNode> item = new TreeItem<>(n);
        item.setExpanded(true);
        for (DecodedNode c : n.children()) {
            item.getChildren().add(toItem(c));
        }
        return item;
    }

    private ConnectionConfig currentConfig() {
        ProtocolPlugin p = protocol.getValue();
        if (p == null) {
            throw new IllegalArgumentException("no protocol available");
        }
        return ConnectionForm.build(base, name, p.id(), host.getText(), port.getText(), bindings.rows(), library);
    }

    private void save() {
        TextInputDialog dialog = Theme.style(new TextInputDialog(name == null ? "" : name));
        dialog.setTitle("Save connection");
        dialog.setHeaderText(null);
        dialog.setContentText("Name:");
        Optional<String> answer = dialog.showAndWait().map(String::trim).filter(s -> !s.isEmpty());
        if (answer.isEmpty()) {
            return;
        }
        name = answer.get();
        try {
            ConnectionConfig cfg = currentConfig();
            store.save(cfg);
            setText(name);
            onSaved.accept(cfg);
        } catch (IllegalArgumentException e) {
            error("Cannot save", e.getMessage());
        }
    }

    private static void error(String title, String message) {
        Alert a = Theme.style(new Alert(Alert.AlertType.ERROR, message));
        a.setTitle(title);
        a.setHeaderText(title);
        a.showAndWait();
    }

    /** Stops the refresh timer and closes the socket. Safe to call more than once. */
    void dispose() {
        disposed = true;
        refresh.stop();
        if (controller != null) {
            controller.close();
            controller = null;
        }
    }
}
