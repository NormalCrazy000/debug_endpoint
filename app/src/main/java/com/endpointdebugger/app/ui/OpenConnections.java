package com.endpointdebugger.app.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Which open tab belongs to which saved connection name. A name maps to at most one tab:
 * saving a tab under a name another tab holds moves the name to the tab saved last.
 */
final class OpenConnections<T> {
    private final Map<String, T> byName = new LinkedHashMap<>();

    Optional<T> find(String name) {
        return Optional.ofNullable(byName.get(name));
    }

    Optional<String> nameOf(T tab) {
        return byName.entrySet().stream().filter(e -> Objects.equals(e.getValue(), tab)).map(Map.Entry::getKey)
                .findFirst();
    }

    /** Records that {@code tab} is now saved as {@code newName}; works for a tab never saved before. */
    void rename(T tab, String newName) {
        remove(tab);
        byName.put(newName, tab);
    }

    void remove(T tab) {
        byName.values().removeIf(t -> Objects.equals(t, tab));
    }
}
