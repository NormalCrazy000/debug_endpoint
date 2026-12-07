package com.endpointdebugger.app.ui;

import java.util.Arrays;
import javafx.scene.shape.Circle;

/** Small colored circle showing a {@link ConnectionState}; the color comes from app.css. */
final class StatusDot extends Circle {
    StatusDot() {
        super(4);
        getStyleClass().add("dot");
        setState(ConnectionState.IDLE);
    }

    void setState(ConnectionState s) {
        getStyleClass().removeAll(Arrays.stream(ConnectionState.values()).map(ConnectionState::styleClass).toList());
        getStyleClass().add(s.styleClass());
    }
}
