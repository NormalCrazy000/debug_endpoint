package com.endpointdebugger.app.ui;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Daemon threads for work that must stay off the FX thread (protoc runs, decoder building). */
final class Background {
    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ui-background");
        t.setDaemon(true);
        return t;
    });

    private Background() {}

    static void run(Runnable task) {
        POOL.execute(task);
    }
}
