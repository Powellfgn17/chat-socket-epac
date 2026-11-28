package com.blogspot.sontx.chatsocket.server.view.javafx;

import com.blogspot.sontx.chatsocket.lib.thread.JavaFxThreadInvoker;
import com.blogspot.sontx.chatsocket.lib.thread.ThreadInvoker;
import com.blogspot.sontx.chatsocket.lib.view.AbstractViewFactory;
import com.blogspot.sontx.chatsocket.server.view.LogView;
import com.blogspot.sontx.chatsocket.server.view.MainView;

public class JavaFxViewFactory extends AbstractViewFactory {
    private final ThreadInvoker threadInvoker = new JavaFxThreadInvoker();
    private MainWindow mainWindow;

    public JavaFxViewFactory() {
        register(MainView.class, this::createMainWindowIfNecessary);
        register(LogView.class, this::createMainWindowIfNecessary);
    }

    private MainWindow createMainWindowIfNecessary() {
        if (mainWindow == null) {
            threadInvoker.invokeAndWait(() -> mainWindow = new MainWindow());
        }
        return mainWindow;
    }
}
