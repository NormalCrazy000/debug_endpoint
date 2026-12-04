package com.endpointdebugger.app;

import com.endpointdebugger.app.ui.MainView;
import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.store.AppPaths;
import com.endpointdebugger.core.store.ConnectionStore;
import com.endpointdebugger.core.store.SchemaLibrary;
import java.nio.file.Path;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class EndpointDebuggerApp extends Application {
    private MainView view;

    @Override
    public void start(Stage stage) {
        Path dir = AppPaths.defaultDir();
        view = new MainView(ProtocolRegistry.loadFromServiceLoader(), DecoderRegistry.loadFromServiceLoader(),
                new ConnectionStore(dir), new SchemaLibrary(dir));
        Scene scene = new Scene(view, 1200, 800);
        scene.getStylesheets().add(getClass().getResource("app.css").toExternalForm());
        stage.setTitle("Endpoint Debugger");
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> view.close());
        stage.show();
    }

    @Override
    public void stop() {
        if (view != null) {
            view.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
