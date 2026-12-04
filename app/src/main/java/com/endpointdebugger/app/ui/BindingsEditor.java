package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.store.SchemaEntry;
import java.util.ArrayList;
import java.util.List;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Rows of topic prefix, format, schema and message type. */
final class BindingsEditor extends VBox {
    private final DecoderRegistry decoders;
    private final ObservableList<SchemaEntry> library;
    private final VBox rowBox = new VBox(4);

    BindingsEditor(DecoderRegistry decoders, ObservableList<SchemaEntry> library) {
        super(4);
        this.decoders = decoders;
        this.library = library;
        Button add = new Button("+ topic");
        add.setOnAction(e -> addRow(new ConnectionForm.Row("", "sbe", null, null)));
        getChildren().addAll(rowBox, add);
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
        setDisable(!editable);
    }

    private void addRow(ConnectionForm.Row row) {
        BindingRow r = new BindingRow(row);
        rowBox.getChildren().add(r);
    }

    private final class BindingRow extends HBox {
        private final TextField topic = new TextField();
        private final ComboBox<String> format = new ComboBox<>();
        private final ComboBox<String> schema = new ComboBox<>();
        private final ComboBox<String> type = new ComboBox<>();
        private final ListChangeListener<SchemaEntry> libraryListener = c -> {
            String keep = schema.getValue();
            refreshSchemas();
            if (keep != null && schema.getItems().contains(keep)) {
                schema.setValue(keep);
            }
        };

        BindingRow(ConnectionForm.Row initial) {
            super(6);
            topic.setPromptText("topic prefix");
            topic.setText(initial.topic());
            HBox.setHgrow(topic, Priority.ALWAYS);
            format.getItems().addAll(decoders.formats().stream().sorted().toList());
            format.setValue(initial.format());
            schema.setPromptText("schema");
            schema.setPrefWidth(190);
            type.setPrefWidth(190);
            Button remove = new Button("x");
            remove.setTooltip(new Tooltip("Remove this topic"));
            remove.setOnAction(e -> {
                library.removeListener(libraryListener);
                rowBox.getChildren().remove(this);
            });
            getChildren().addAll(new Label("Topic"), topic, format, schema, type, remove);

            format.valueProperty().addListener((o, a, b) -> {
                schema.setValue(null);
                refreshSchemas();
            });
            schema.valueProperty().addListener((o, a, b) -> refreshTypes(null));
            library.addListener(libraryListener);
            refreshSchemas();
            schema.setValue(initial.schemaName());
            refreshTypes(initial.type());
        }

        private void refreshSchemas() {
            schema.getItems().setAll(library.stream()
                    .filter(e -> e.format().equals(format.getValue())).map(SchemaEntry::name).toList());
        }

        private void refreshTypes(String wanted) {
            type.getItems().clear();
            type.setTooltip(null);
            if ("sbe".equals(format.getValue())) {
                type.setValue(null);
                type.setDisable(true);
                type.setPromptText("(by templateId)");
                return;
            }
            type.setDisable(false);
            type.setPromptText("message type");
            String name = schema.getValue();
            SchemaEntry entry = library.stream().filter(e -> e.name().equals(name)).findFirst().orElse(null);
            if (entry == null) {
                type.setValue(null);
                return;
            }
            try {
                type.getItems().setAll(decoders.messageTypes(format.getValue(), entry.path()));
                type.setValue(wanted);
            } catch (SchemaException e) {
                type.setValue(null);
                type.setPromptText("(schema error)");
                type.setTooltip(new Tooltip(e.getMessage()));
            }
        }

        ConnectionForm.Row toRow() {
            return new ConnectionForm.Row(topic.getText(), format.getValue(), schema.getValue(), type.getValue());
        }
    }
}
