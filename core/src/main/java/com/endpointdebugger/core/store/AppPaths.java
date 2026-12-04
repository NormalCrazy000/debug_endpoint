package com.endpointdebugger.core.store;

import java.nio.file.Path;

/** Well-known application paths. */
public final class AppPaths {

    private AppPaths() {}

    public static Path defaultDir() {
        return Path.of(System.getProperty("user.home"), ".endpoint-debugger");
    }
}
