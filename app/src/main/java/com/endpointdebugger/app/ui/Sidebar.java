package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.store.ConnectionStore;
import com.endpointdebugger.core.store.SchemaEntry;
import com.endpointdebugger.core.store.SchemaLibrary;
import java.io.File;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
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

/** Saved connections and the schema library. */
final class Sidebar extends VBox {
    private final ConnectionStore store;
    private final SchemaLibrary schemaLibrary;
    private final ObservableList<ConnectionConfig> connections = FXCollections.observableArrayList();
    private final ObservableList<SchemaEntry> schemas = FXCollections.observableArrayList();

    Sidebar(ConnectionStore store, SchemaLibrary schemaLibrary, Consumer<ConnectionConfig> onOpen) {
        super(6);
        this.store = store;
        this.schemaLibrary = schemaLibrary;
        setPadding(new Insets(8));
        setPrefWidth(220);

        ListView<ConnectionConfig> connList = new ListView<>(connections);
        connList.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(ConnectionConfig c, boolean empty) {
                super.updateItem(c, empty);
                setText(empty || c == null ? null : c.name());
            }
        });
        connList.setOnMouseClicked(e -> {
            ConnectionConfig c = connList.getSelectionModel().getSelectedItem();
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && c != null) {
                onOpen.accept(c);
            }
        });
        MenuItem delete = new MenuItem("Delete");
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
                setText(empty || s == null ? null : s.name() + "  (" + s.format() + ")");
            }
        });
        MenuItem remove = new MenuItem("Remove");
        remove.setOnAction(e -> {
            SchemaEntry s = schemaList.getSelectionModel().getSelectedItem();
            if (s != null) {
                schemaLibrary.remove(s.name());
                reload();
            }
        });
        schemaList.setContextMenu(new ContextMenu(remove));
        Button add = new Button("+ Add");
        add.setOnAction(e -> addSchema());

        VBox.setVgrow(connList, Priority.ALWAYS);
        VBox.setVgrow(schemaList, Priority.ALWAYS);
        getChildren().addAll(new Label("Connections"), connList, new Label("Schemas"), schemaList, add);
        reload();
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
        chooser.setTitle("Add schema");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "Schemas (*.xml, *.proto, *.desc, *.pb)", "*.xml", "*.proto", "*.desc", "*.pb"));
        File file = chooser.showOpenDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        Optional<String> format = ConnectionForm.formatForFileName(file.getName());
        if (format.isEmpty()) {
            Theme.style(new Alert(Alert.AlertType.ERROR, "Unsupported schema file: " + file.getName())).showAndWait();
            return;
        }
        Optional<String> name = SchemaNaming.nameFor(file.toPath(), schemaLibrary.list());
        if (name.isPresent()) {
            schemaLibrary.add(new SchemaEntry(name.get(), format.get(), file.getAbsolutePath()));
            reload();
        }
    }
}
