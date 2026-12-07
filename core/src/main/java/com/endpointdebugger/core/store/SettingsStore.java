package com.endpointdebugger.core.store;

import java.nio.file.Path;

/** Application settings, persisted to {@code settings.json}. */
public class SettingsStore {

    private final Path file;

    public SettingsStore(Path baseDir) {
        this.file = baseDir.resolve("settings.json");
    }

    /** The saved settings; empty settings when the file is missing or corrupt. */
    public synchronized Settings load() {
        Settings s = JsonFiles.read(file, Settings.class);
        return s == null ? new Settings(null) : s;
    }

    public synchronized void save(Settings settings) {
        JsonFiles.write(file, settings);
    }
}
