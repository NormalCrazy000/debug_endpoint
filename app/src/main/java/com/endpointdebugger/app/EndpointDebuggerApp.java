package com.endpointdebugger.app;

import com.endpointdebugger.app.ui.I18n;
import com.endpointdebugger.app.ui.Language;
import com.endpointdebugger.app.ui.MainView;
import com.endpointdebugger.app.ui.Theme;
import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.store.AppPaths;
import com.endpointdebugger.core.store.ConnectionStore;
import com.endpointdebugger.core.store.SchemaLibrary;
import com.endpointdebugger.core.store.SettingsStore;
import java.nio.file.Path;
import java.util.Locale;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class EndpointDebuggerApp extends Application {
    private MainView view;

    @Override
    public void start(Stage stage) {
        Theme.install();
        Path dir = AppPaths.defaultDir();
        // the language is fixed for the whole run: a change in the selector applies at the next start
        SettingsStore settings = new SettingsStore(dir);
        Language language = Language.resolve(settings.load().language(), Locale.getDefault());
        Locale.setDefault(language.locale());
        I18n.init(language);
        view = new MainView(ProtocolRegistry.loadFromServiceLoader(), DecoderRegistry.loadFromServiceLoader(),
                new ConnectionStore(dir), new SchemaLibrary(dir), settings);
        Scene scene = new Scene(view, 1200, 800);
        Theme.apply(scene);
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
