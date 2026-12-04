package com.endpointdebugger.core.store;

import java.nio.file.Path;
import java.util.List;

/** Named schema files, persisted to {@code schemas.json}. */
public class SchemaLibrary {

    private final Path file;

    public SchemaLibrary(Path baseDir) {
        this.file = baseDir.resolve("schemas.json");
    }

    public synchronized List<SchemaEntry> list() {
        return List.copyOf(JsonFiles.readList(file, SchemaEntry.class));
    }

    /** Adds the entry, replacing any entry with the same name. */
    public synchronized void add(SchemaEntry entry) {
        List<SchemaEntry> all = JsonFiles.readList(file, SchemaEntry.class);
        all.removeIf(e -> e.name().equals(entry.name()));
        all.add(entry);
        JsonFiles.writeList(file, all);
    }

    public synchronized void remove(String name) {
        List<SchemaEntry> all = JsonFiles.readList(file, SchemaEntry.class);
        if (all.removeIf(e -> e.name().equals(name))) {
            JsonFiles.writeList(file, all);
        }
    }
}
