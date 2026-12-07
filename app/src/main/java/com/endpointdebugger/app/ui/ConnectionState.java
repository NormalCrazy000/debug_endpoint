package com.endpointdebugger.app.ui;

import com.endpointdebugger.app.ViewSnapshot;

/** What the status dot shows for one connection. */
enum ConnectionState {
    IDLE("dot-idle"),
    CONNECTING("dot-connecting"),
    CONNECTED("dot-connected"),
    ERROR("dot-error");

    private final String styleClass;

    ConnectionState(String styleClass) {
        this.styleClass = styleClass;
    }

    /** State of a live controller: an error reported by the session wins, otherwise connected. */
    static ConnectionState of(ViewSnapshot v) {
        return v.sessionInfo().containsKey("error") ? ERROR : CONNECTED;
    }

    String styleClass() {
        return styleClass;
    }
}
