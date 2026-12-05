package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.store.SchemaEntry;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Chooses library names for newly added schema files so a same-named file never replaces another. */
final class SchemaNaming {
    private SchemaNaming() {}

    /**
     * The library name for {@code file}: its file name, or {@code name (parentDir)} (then numbered) when another
     * path already uses it. Empty if this exact path is already registered.
     */
    static Optional<String> nameFor(Path file, List<SchemaEntry> existing) {
        String path = file.toAbsolutePath().toString();
        if (existing.stream().anyMatch(e -> e.path().equals(path))) {
            return Optional.empty();
        }
        String base = file.getFileName().toString();
        if (!taken(base, existing)) {
            return Optional.of(base);
        }
        Path parent = file.toAbsolutePath().getParent();
        String dir = parent == null || parent.getFileName() == null ? "root" : parent.getFileName().toString();
        String withDir = base + " (" + dir + ")";
        if (!taken(withDir, existing)) {
            return Optional.of(withDir);
        }
        for (int i = 2;; i++) {
            String numbered = withDir + " " + i;
            if (!taken(numbered, existing)) {
                return Optional.of(numbered);
            }
        }
    }

    private static boolean taken(String name, List<SchemaEntry> existing) {
        return existing.stream().anyMatch(e -> e.name().equals(name));
    }
}
