package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.app.ViewSnapshot;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConnectionStateTest {
    private static ViewSnapshot snap(Map<String, String> info) {
        return new ViewSnapshot(List.of(), 0, 0, 0, "receiving", info);
    }

    @Test
    void liveControllerIsConnectedUnlessItReportsAnError() {
        assertThat(ConnectionState.of(snap(Map.of()))).isEqualTo(ConnectionState.CONNECTED);
        assertThat(ConnectionState.of(snap(Map.of("RCVHWM", "1000")))).isEqualTo(ConnectionState.CONNECTED);
        assertThat(ConnectionState.of(snap(Map.of("error", "boom")))).isEqualTo(ConnectionState.ERROR);
    }

    @Test
    void eachStateHasItsOwnStyleClass() {
        assertThat(Arrays.stream(ConnectionState.values()).map(ConnectionState::styleClass))
                .containsExactly("dot-idle", "dot-connecting", "dot-connected", "dot-error");
    }
}
