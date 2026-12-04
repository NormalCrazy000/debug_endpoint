package com.endpointdebugger.core.store;

import com.endpointdebugger.core.model.ConnectionConfig;
import java.nio.file.Path;
import java.util.List;

/** Saved connections, persisted to {@code connections.json}. */
public class ConnectionStore {

    private final Path file;

    public ConnectionStore(Path baseDir) {
        this.file = baseDir.resolve("connections.json");
    }

    public synchronized List<ConnectionConfig> list() {
        return List.copyOf(JsonFiles.readList(file, ConnectionConfig.class));
    }

    /** Saves the connection, replacing any with the same name. */
    public synchronized void save(ConnectionConfig config) {
        List<ConnectionConfig> all = JsonFiles.readList(file, ConnectionConfig.class);
        all.removeIf(c -> c.name().equals(config.name()));
        all.add(config);
        JsonFiles.writeList(file, all);
    }

    public synchronized void delete(String name) {
        List<ConnectionConfig> all = JsonFiles.readList(file, ConnectionConfig.class);
        if (all.removeIf(c -> c.name().equals(name))) {
            JsonFiles.writeList(file, all);
        }
    }
}
