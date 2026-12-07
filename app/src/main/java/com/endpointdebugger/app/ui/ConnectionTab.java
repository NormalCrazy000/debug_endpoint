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
import javafx.scene.control.TableRow;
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
import atlantafx.base.controls.CustomTextField;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;
import org.kordamp.ikonli.material2.Material2MZ;

/** One endpoint connection: its live message view (the tab content) and its configuration panel. */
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
    private final ToggleButton connect = new ToggleButton();
    private final Label endpointPrefix = new Label();
    private final ObjectProperty<ConnectionState> state = new SimpleObjectProperty<>(ConnectionState.IDLE);
    private final BooleanProperty panelCollapsed = new SimpleBooleanProperty(false);
    private ConnectionPanel panel;
    private final BindingsEditor bindings;
    private final CustomTextField filter = new CustomTextField();
    private final Tooltip filterTip = new Tooltip();
    private final ToggleButton pause = new ToggleButton(I18n.t("tab.pause"));
    private final Label rate = new Label(I18n.t("tab.rate", 0));
    private final Label dropped = new Label(I18n.t("tab.dropped", 0));
    private final Label status = new Label(statusText("disconnected"));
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
        setText(name == null ? I18n.t("connection.new") : name);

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
        endpointPrefix.setText(endpointPrefix());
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
        showConnectLabel(false);
        Button save = new Button(I18n.t("tab.save"), new FontIcon(Material2MZ.SAVE));
        save.setOnAction(e -> save());
        panel = new ConnectionPanel(protocol, endpointPrefix, host, port, bindings, connect, save, panelCollapsed);

        filter.setPromptText(I18n.t("tab.filterPrompt"));
        filter.setTooltip(filterTip);
        filter.textProperty().addListener((o, a, b) -> applyFilter());
        filter.setLeft(new FontIcon(Material2MZ.SEARCH));
        HBox.setHgrow(filter, Priority.ALWAYS);
        pause.setGraphic(new FontIcon(Material2MZ.PAUSE));
        pause.setOnAction(e -> {
            if (controller != null) {
                controller.setPaused(pause.isSelected());
            }
        });
        Button clear = new Button(I18n.t("tab.clear"), new FontIcon(Material2AL.DELETE_SWEEP));
        clear.setOnAction(e -> {
            if (controller != null) {
                controller.clear();
            }
            filterChanged = true;
        });
        HBox bar = new HBox(8, filter, pause, clear);
        bar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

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
        SplitPane detail = new SplitPane(titled(I18n.t("tab.decoded"), tree), titled(I18n.t("tab.hex"), hex));
        detail.setDividerPositions(0.55);
        VBox tableBox = new VBox(table);
        tableBox.getStyleClass().add("surface");
        VBox.setVgrow(table, Priority.ALWAYS);
        SplitPane center = new SplitPane(tableBox, detail);
        center.setOrientation(Orientation.VERTICAL);
        center.setDividerPositions(0.6);

        StatusDot lineDot = new StatusDot();
        StatusDot tabDot = new StatusDot();
        state.addListener((o, a, b) -> {
            lineDot.setState(b);
            tabDot.setState(b);
        });
        setGraphic(tabDot);
        Label hwmSep = new Label("·");
        hwmSep.visibleProperty().bind(hwm.textProperty().isNotEmpty());
        hwmSep.managedProperty().bind(hwmSep.visibleProperty());
        hwm.managedProperty().bind(hwmSep.visibleProperty());
        HBox statusLine = new HBox(6, lineDot, status, new Label("·"), rate, new Label("·"), dropped,
                hwmSep, hwm);
        statusLine.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        statusLine.getStyleClass().add("status-line");
        statusLine.setPadding(new Insets(0, 8, 0, 8));

        VBox root = new VBox(10, bar, center, statusLine);
        root.setPadding(new Insets(10, 0, 0, 0));
        VBox.setVgrow(center, Priority.ALWAYS);
        setContent(root);
    }

    /** The bundle key of a {@link com.endpointdebugger.app.ViewSnapshot} status, or null for an unknown one. */
    static String statusKey(String status) {
        return switch (status) {
            case "disconnected" -> "status.disconnected";
            case "waiting for messages" -> "status.waiting";
            case "receiving" -> "status.receiving";
            case "paused" -> "status.paused";
            default -> null;
        };
    }

    /** The status in the UI language; an unknown status is shown as it is. */
    private static String statusText(String status) {
        String key = statusKey(status);
        return key == null ? status : I18n.t(key);
    }

    private static VBox titled(String title, Node content) {
        Label l = new Label(title);
        l.getStyleClass().add("section-title");
        VBox box = new VBox(6, l, content);
        box.getStyleClass().add("surface");
        VBox.setVgrow(content, Priority.ALWAYS);
        return box;
    }

    private void showConnectLabel(boolean connected) {
        connect.setText(connected ? I18n.t("tab.disconnect") : I18n.t("tab.connect"));
        connect.setGraphic(new FontIcon(connected ? Material2AL.LINK_OFF : Material2AL.LINK));
    }

    private String endpointPrefix() {
        ProtocolPlugin p = protocol.getValue();
        return p == null ? "" : p.endpointPrefix();
    }

    private void buildTable() {
        TableColumn<CapturedMessage, String> time = new TableColumn<>(I18n.t("tab.colTime"));
        time.setCellValueFactory(c -> new SimpleStringProperty(
                TIME.format(LocalTime.ofInstant(c.getValue().receivedAt(), ZONE))));
        TableColumn<CapturedMessage, String> topic = new TableColumn<>(I18n.t("tab.colTopic"));
        topic.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().key()));
        TableColumn<CapturedMessage, String> type = new TableColumn<>(I18n.t("tab.colType"));
        type.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().result() instanceof DecodeResult.Ok ok ? ok.typeName()
                        : "\u26a0 " + ((DecodeResult.Failed) c.getValue().result()).error()));
        TableColumn<CapturedMessage, String> size = new TableColumn<>(I18n.t("tab.colSize"));
        size.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().payloadSize() + " B"));
        time.setPrefWidth(110);
        time.setMinWidth(105);
        size.setMinWidth(70);
        topic.setPrefWidth(150);
        type.setPrefWidth(420);
        size.setPrefWidth(80);
        // sorting would reorder rows under the selection restore, which matches rows by position
        List.of(time, topic, type, size).forEach(c -> c.setSortable(false));
        table.getColumns().addAll(List.of(time, topic, type, size));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setItems(items);
        table.setPlaceholder(new Label(I18n.t("tab.noMessages")));
        table.setRowFactory(v -> new TableRow<>() {
            @Override
            protected void updateItem(CapturedMessage m, boolean empty) {
                super.updateItem(m, empty);
                boolean failed = !empty && m != null && m.result() instanceof DecodeResult.Failed;
                getStyleClass().remove("failed-row");
                if (failed) {
                    getStyleClass().add("failed-row");
                }
            }
        });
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
            error(I18n.t("tab.cannotConnect"), e.getMessage());
            connect.setSelected(false);
            return;
        }
        CaptureController c = new CaptureController(cfg, protocols, decoders, Clock.systemUTC());
        // connect() builds the decoders and may run protoc: keep it off the FX thread
        connect.setDisable(true);
        connect.setText(I18n.t("tab.connecting"));
        state.set(ConnectionState.CONNECTING);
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
            showConnectLabel(false);
            connect.setSelected(false);
            state.set(ConnectionState.IDLE);
            if (failure instanceof SchemaException) {
                error(I18n.t("tab.schemaProblem"), failure.getMessage());
            } else if (failure != null) {
                error(I18n.t("tab.cannotConnect"), String.valueOf(failure.getMessage()));
            }
            return;
        }
        controller = c;
        applyFilter();
        showConnectLabel(true);
        state.set(ConnectionState.CONNECTED);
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
        showConnectLabel(false);
        connect.setSelected(false);
        state.set(ConnectionState.IDLE);
        pause.setSelected(false);
        bindings.setEditable(true);
        protocol.setDisable(false);
        host.setDisable(false);
        port.setDisable(false);
        status.setText(statusText("disconnected"));
        rate.setText(I18n.t("tab.rate", 0));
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
        rate.setText(I18n.t("tab.rate", Math.round(v.ratePerSecond())));
        dropped.setText(I18n.t("tab.dropped", v.dropped()));
        state.set(ConnectionState.of(v));
        String err = v.sessionInfo().get("error");
        status.setText(err == null ? statusText(v.status()) : I18n.t("tab.statusError", err));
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
                : DecodedNode.leaf(I18n.t("tab.errorNode"), null, ((DecodeResult.Failed) m.result()).error());
        TreeItem<DecodedNode> top = new TreeItem<>(null);
        top.getChildren().add(toItem(root));
        top.setExpanded(true);
        tree.setRoot(top);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < m.frames().size(); i++) {
            byte[] f = m.frames().get(i);
            sb.append(I18n.t("tab.frame", i, f.length)).append('\n').append(HexDump.format(f))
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
            throw new IllegalArgumentException(I18n.t("tab.noProtocol"));
        }
        return ConnectionForm.build(base, name, p.id(), host.getText(), port.getText(), bindings.rows(), library);
    }

    private void save() {
        TextInputDialog dialog = Theme.style(new TextInputDialog(name == null ? "" : name));
        dialog.setTitle(I18n.t("tab.saveTitle"));
        dialog.setHeaderText(null);
        dialog.setContentText(I18n.t("tab.saveName"));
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
            error(I18n.t("tab.cannotSave"), e.getMessage());
        }
    }

    private static void error(String title, String message) {
        Alert a = Theme.style(new Alert(Alert.AlertType.ERROR, message));
        a.setTitle(title);
        a.setHeaderText(title);
        a.showAndWait();
    }

    ReadOnlyObjectProperty<ConnectionState> stateProperty() {
        return state;
    }

    ConnectionPanel panel() {
        return panel;
    }

    BooleanProperty panelCollapsedProperty() {
        return panelCollapsed;
    }

    /** Name the connection is saved under; null until it is saved. */
    String connectionName() {
        return name;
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
