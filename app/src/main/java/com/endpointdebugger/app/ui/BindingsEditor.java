package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.store.SchemaEntry;
import java.util.ArrayList;
import java.util.List;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.material2.Material2AL;

/** Cards of topic prefix, format, schema and message type; they scroll when they outgrow the panel. */
final class BindingsEditor extends VBox {
    private final DecoderRegistry decoders;
    private final MessageTypeCache types;
    private final ObservableList<SchemaEntry> library;
    private final VBox rowBox = new VBox(8);
    private final Button add = new Button(null, new FontIcon(Material2AL.ADD));

    BindingsEditor(DecoderRegistry decoders, MessageTypeCache types, ObservableList<SchemaEntry> library) {
        this.decoders = decoders;
        this.types = types;
        this.library = library;
        add.getStyleClass().add("icon-button");
        add.setTooltip(new Tooltip(I18n.t("bindings.addTopic")));
        add.setOnAction(e -> addRow(new ConnectionForm.Row("", "sbe", null, null)));
        ScrollPane scroll = new ScrollPane(rowBox);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("edge-to-edge");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().add(scroll);
    }

    /** The button that adds a topic card; the panel puts it in its section header. */
    Node addButton() {
        return add;
    }

    List<ConnectionForm.Row> rows() {
        List<ConnectionForm.Row> rows = new ArrayList<>();
        for (var node : rowBox.getChildren()) {
            rows.add(((BindingRow) node).toRow());
        }
        return rows;
    }

    void setRows(List<ConnectionForm.Row> rows) {
        rowBox.getChildren().clear();
        rows.forEach(this::addRow);
    }

    void setEditable(boolean editable) {
        // disable the cards, not the scroll pane: the topics must stay scrollable while connected
        rowBox.setDisable(!editable);
        add.setDisable(!editable);
    }

    private void addRow(ConnectionForm.Row row) {
        BindingRow r = new BindingRow(row);
        rowBox.getChildren().add(r);
    }

    private final class BindingRow extends VBox {
        private final TextField topic = new TextField();
        private final ComboBox<String> format = new ComboBox<>();
        private final ComboBox<String> schema = new ComboBox<>();
        private final ComboBox<String> type = new ComboBox<>();
        /** Bumped on every type refresh so a late background result for an older selection is ignored. */
        private int typeGeneration;
        /** Type to restore during construction, when setting the schema triggers the first refresh. */
        private String pendingType;
        /** The type to select once a background lookup finishes; null when not loading. */
        private String loadingType;
        private final ListChangeListener<SchemaEntry> libraryListener = c -> {
            String keep = schema.getValue();
            // resetting the items clears the schema, which would clear the type: carry it across
            String keepType = ConnectionForm.typeToKeep(loadingType, type.getValue());
            pendingType = keepType;
            try {
                refreshSchemas();
                if (keep != null && schema.getItems().contains(keep)) {
                    schema.setValue(keep);
                }
            } finally {
                pendingType = null;
            }
        };

        BindingRow(ConnectionForm.Row initial) {
            getStyleClass().add("binding-card");
            topic.setPromptText(I18n.t("bindings.topicPrefix"));
            topic.setText(initial.topic());
            topic.setMinWidth(0);
            HBox.setHgrow(topic, Priority.ALWAYS);
            format.getItems().addAll(decoders.formats().stream().sorted().toList());
            format.setValue(initial.format());
            format.setMinWidth(0);
            format.setPrefWidth(110);
            schema.setPromptText(I18n.t("bindings.schema"));
            for (ComboBox<String> c : List.of(schema, type)) {
                c.setMinWidth(0);
                c.setMaxWidth(Double.MAX_VALUE);
            }
            HBox.setHgrow(schema, Priority.ALWAYS);
            Button remove = new Button(null, new FontIcon(Material2AL.CLOSE));
            remove.getStyleClass().add("icon-button");
            remove.setMinWidth(Region.USE_PREF_SIZE);
            remove.setTooltip(new Tooltip(I18n.t("bindings.removeTopic")));
            remove.setOnAction(e -> {
                library.removeListener(libraryListener);
                rowBox.getChildren().remove(this);
            });
            HBox first = new HBox(6, topic, remove);
            first.setAlignment(Pos.CENTER_LEFT);
            HBox second = new HBox(6, format, schema);
            getChildren().addAll(first, second, type);

            format.valueProperty().addListener((o, a, b) -> {
                schema.setValue(null);
                refreshSchemas();
                refreshTypes(null);
            });
            schema.valueProperty().addListener((o, a, b) -> refreshTypes(pendingType));
            library.addListener(libraryListener);
            refreshSchemas();
            pendingType = initial.type();
            schema.setValue(initial.schemaName());
            if (initial.schemaName() == null) {
                refreshTypes(initial.type());
            }
            pendingType = null;
        }

        private void refreshSchemas() {
            schema.getItems().setAll(library.stream()
                    .filter(e -> e.format().equals(format.getValue())).map(SchemaEntry::name).toList());
        }

        private void refreshTypes(String wanted) {
            int generation = ++typeGeneration;
            loadingType = null;
            type.getItems().clear();
            type.setTooltip(null);
            if ("sbe".equals(format.getValue())) {
                type.setValue(null);
                type.setDisable(true);
                type.setPromptText(I18n.t("bindings.byTemplateId"));
                return;
            }
            type.setDisable(false);
            type.setPromptText(I18n.t("bindings.messageType"));
            String name = schema.getValue();
            SchemaEntry entry = library.stream().filter(e -> e.name().equals(name)).findFirst().orElse(null);
            if (entry == null) {
                type.setValue(null);
                return;
            }
            String fmt = format.getValue();
            var cached = types.peek(fmt, entry.path());
            if (cached.isPresent()) {
                showTypes(cached.get(), wanted);
                return;
            }
            // protoc may be started for .proto files: keep it off the FX thread
            type.setValue(null);
            type.setDisable(true);
            type.setPromptText(I18n.t("bindings.loading"));
            loadingType = wanted;
            Background.run(() -> {
                try {
                    List<String> found = types.get(fmt, entry.path());
                    Platform.runLater(() -> {
                        if (generation == typeGeneration) {
                            type.setDisable(false);
                            showTypes(found, wanted);
                        }
                    });
                } catch (SchemaException e) {
                    Platform.runLater(() -> {
                        if (generation == typeGeneration) {
                            type.setDisable(false);
                            showTypeError(e.getMessage());
                        }
                    });
                }
            });
        }

        private void showTypes(List<String> found, String wanted) {
            loadingType = null;
            type.getItems().setAll(found);
            type.setValue(wanted);
        }

        private void showTypeError(String message) {
            loadingType = null;
            type.setValue(null);
            type.setPromptText(I18n.t("bindings.schemaError"));
            type.setTooltip(new Tooltip(message));
        }

        ConnectionForm.Row toRow() {
            return new ConnectionForm.Row(topic.getText(), format.getValue(), schema.getValue(),
                    loadingType != null ? loadingType : type.getValue());
        }
    }
}
