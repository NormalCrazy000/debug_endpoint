package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.store.ConnectionStore;
import com.endpointdebugger.core.store.SchemaEntry;
import com.endpointdebugger.core.store.SchemaLibrary;
import com.endpointdebugger.core.store.SettingsStore;
import java.io.File;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.collections.FXCollections;
import javafx.collections.MapChangeListener;
import javafx.collections.ObservableMap;
import javafx.scene.control.ContentDisplay;
import javafx.collections.ObservableList;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.kordamp.ikonli.material2.Material2AL;

/** Saved connections and the schema library. */
final class Sidebar extends VBox {
    private final ConnectionStore store;
    private final SchemaLibrary schemaLibrary;
    private final ObservableList<ConnectionConfig> connections = FXCollections.observableArrayList();
    private final ObservableList<SchemaEntry> schemas = FXCollections.observableArrayList();

    Sidebar(ConnectionStore store, SchemaLibrary schemaLibrary, SettingsStore settings,
            Consumer<ConnectionConfig> onOpen, Runnable onNew,
            ObservableMap<String, ConnectionState> states) {
        super(8);
        this.store = store;
        this.schemaLibrary = schemaLibrary;
        getStyleClass().add("surface");
        setPrefWidth(240);
        setMinWidth(240);

        ListView<ConnectionConfig> connList = new ListView<>(connections);
        connList.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(ConnectionConfig c, boolean empty) {
                super.updateItem(c, empty);
                if (empty || c == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    StatusDot dot = new StatusDot();
                    dot.setState(states.getOrDefault(c.name(), ConnectionState.IDLE));
                    setText(c.name());
                    setGraphic(dot);
                }
            }
        });
        // a single click opens the connection, or brings its tab to the front
        connList.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 1
                    && e.getPickResult().getIntersectedNode() != null) {
                var cell = findCell(e.getPickResult().getIntersectedNode());
                if (cell != null && !cell.isEmpty() && cell.getItem() != null) {
                    onOpen.accept(cell.getItem());
                }
            }
        });
        states.addListener((MapChangeListener<String, ConnectionState>) c -> connList.refresh());
        MenuItem delete = new MenuItem(I18n.t("sidebar.delete"));
        delete.setOnAction(e -> {
            ConnectionConfig c = connList.getSelectionModel().getSelectedItem();
            if (c != null) {
                store.delete(c.name());
                reload();
            }
        });
        connList.setContextMenu(new ContextMenu(delete));

        ListView<SchemaEntry> schemaList = new ListView<>(schemas);
        schemaList.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(SchemaEntry s, boolean empty) {
                super.updateItem(s, empty);
                if (empty || s == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    Label chip = new Label(chipText(s.format()));
                    chip.getStyleClass().add("chip");
                    setText(s.name());
                    setGraphic(chip);
                    setContentDisplay(ContentDisplay.RIGHT);
                    setGraphicTextGap(8);
                }
            }
        });
        MenuItem remove = new MenuItem(I18n.t("sidebar.remove"));
        remove.setOnAction(e -> {
            SchemaEntry s = schemaList.getSelectionModel().getSelectedItem();
            if (s != null) {
                schemaLibrary.remove(s.name());
                reload();
            }
        });
        schemaList.setContextMenu(new ContextMenu(remove));
        Button newConn = ConnectionPanel.iconButton(Material2AL.ADD, I18n.t("connection.new"));
        newConn.setOnAction(e -> onNew.run());
        Button add = ConnectionPanel.iconButton(Material2AL.ADD, I18n.t("sidebar.addSchema"));
        add.setOnAction(e -> addSchema());

        VBox.setVgrow(connList, Priority.ALWAYS);
        VBox.setVgrow(schemaList, Priority.ALWAYS);
        getChildren().addAll(ConnectionPanel.header(I18n.t("sidebar.connections"), newConn), connList,
                ConnectionPanel.header(I18n.t("sidebar.schemas"), add), schemaList, new LanguageSelector(settings));
        reload();
    }

    private static String chipText(String format) {
        return switch (format) {
            case "sbe" -> "SBE";
            case "protobuf" -> "PB";
            default -> format.toUpperCase();
        };
    }

    @SuppressWarnings("unchecked")
    private static ListCell<ConnectionConfig> findCell(javafx.scene.Node n) {
        while (n != null && !(n instanceof ListCell)) {
            n = n.getParent();
        }
        return (ListCell<ConnectionConfig>) n;
    }

    ObservableList<SchemaEntry> schemas() {
        return schemas;
    }

    void reload() {
        connections.setAll(store.list());
        schemas.setAll(schemaLibrary.list());
    }

    private void addSchema() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("sidebar.addSchema"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                I18n.t("sidebar.schemaFiles"), "*.xml", "*.proto", "*.desc", "*.pb"));
        File file = chooser.showOpenDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        Optional<String> format = ConnectionForm.formatForFileName(file.getName());
        if (format.isEmpty()) {
            Theme.style(new Alert(Alert.AlertType.ERROR, I18n.t("schema.unsupported", file.getName()))).showAndWait();
            return;
        }
        Optional<String> name = SchemaNaming.nameFor(file.toPath(), schemaLibrary.list());
        if (name.isPresent()) {
            schemaLibrary.add(new SchemaEntry(name.get(), format.get(), file.getAbsolutePath()));
            reload();
        }
    }
}
