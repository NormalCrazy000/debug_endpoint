package com.endpointdebugger.app.ui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OpenConnectionsTest {
    @Test
    void unsavedTabIsNotFound() {
        OpenConnections<String> open = new OpenConnections<>();
        assertThat(open.find("feed")).isEmpty();
    }

    @Test
    void savedTabIsFoundByName() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        assertThat(open.find("feed")).contains("tab1");
        assertThat(open.nameOf("tab1")).contains("feed");
    }

    @Test
    void renameMovesTheTabToItsNewName() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        open.rename("tab1", "feed-2");
        assertThat(open.find("feed")).isEmpty();
        assertThat(open.find("feed-2")).contains("tab1");
    }

    @Test
    void renameOntoTakenNameMovesTheName() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        open.rename("tab2", "feed");
        assertThat(open.find("feed")).contains("tab2");
        assertThat(open.nameOf("tab1")).isEmpty();
    }

    @Test
    void removedTabIsNoLongerFound() {
        OpenConnections<String> open = new OpenConnections<>();
        open.rename("tab1", "feed");
        open.remove("tab1");
        assertThat(open.find("feed")).isEmpty();
    }
}
