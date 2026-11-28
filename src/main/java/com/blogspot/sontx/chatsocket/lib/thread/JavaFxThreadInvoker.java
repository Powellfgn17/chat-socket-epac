package com.blogspot.sontx.chatsocket.lib.thread;

import javafx.application.Platform;
import lombok.extern.log4j.Log4j;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

@Log4j
public class JavaFxThreadInvoker extends AbstractThreadInvoker {
    /**
     * Schedules a task on the JavaFX thread, starting the toolkit if it is not running yet.
     */
    private static void runLaterOnFxThread(Runnable runnable) {
        try {
            Platform.runLater(runnable);
        } catch (IllegalStateException toolkitNotStarted) {
            try {
                Platform.startup(runnable);
            } catch (IllegalStateException toolkitAlreadyStarted) {
                Platform.runLater(runnable);
            }
        }
    }

    @Override
    public void invokeLater(Runnable runnable) {
        if (Platform.isFxApplicationThread()) {
            executeAsync(() -> invokeLater(runnable));
        } else {
            runLaterOnFxThread(runnable);
        }
    }

    @Override
    public void invokeAndWait(Runnable runnable) {
        if (Platform.isFxApplicationThread()) {
            runnable.run();
            return;
        }
        FutureTask<Void> task = new FutureTask<>(runnable, null);
        runLaterOnFxThread(task);
        try {
            task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while waiting for the JavaFX thread", e);
        } catch (ExecutionException e) {
            log.error("Error while executing on the JavaFX thread", e.getCause());
        }
    }
}
