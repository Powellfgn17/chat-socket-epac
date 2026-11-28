package com.blogspot.sontx.chatsocket.lib.view;

import com.blogspot.sontx.chatsocket.lib.bo.LayoutsResource;
import com.blogspot.sontx.chatsocket.lib.thread.ThreadInvoker;
import com.blogspot.sontx.chatsocket.lib.thread.JavaFxThreadInvoker;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.log4j.Log4j;

import java.io.IOException;

@Log4j
public abstract class AbstractJavaFxWindow implements BaseView {
    private static AbstractJavaFxWindow mainWindow;

    @Getter
    @Setter
    private Stage stage;
    private ThreadInvoker threadInvoker = new JavaFxThreadInvoker();

    @Override
    public void setMainWindow() {
        mainWindow = this;
    }

    @Override
    public boolean isMainWindow() {
        return mainWindow == this;
    }

    /**
     * Runs an action on the JavaFX thread, from any thread.
     */
    protected void runOnUiThread(Runnable action) {
        threadInvoker.invokeLater(action);
    }

    protected void init(AbstractJavaFxWindow controller, String layoutName) {
        init(controller, layoutName, true);
    }

    protected void init(AbstractJavaFxWindow controller, String layoutName, boolean resizable) {
        Stage stage = new Stage();
        FXMLLoader fxmlLoader = new FXMLLoader(LayoutsResource.getInstance().getResource(layoutName));
        fxmlLoader.setController(controller);
        try {
            Parent root = fxmlLoader.load();
            Scene scene = new Scene(root);
            stage.setScene(scene);
            controller.setStage(stage);
            stage.setResizable(resizable);
        } catch (IOException e) {
            log.error("Error while create MainWindow", e);
        }
    }

    private void centerToScreen() {
        Rectangle2D primScreenBounds = Screen.getPrimary().getVisualBounds();
        stage.setX((primScreenBounds.getWidth() - stage.getWidth()) / 2);
        stage.setY((primScreenBounds.getHeight() - stage.getHeight()) / 2);
    }

    @Override
    public void showWindow() {
        threadInvoker.invokeLater(() -> {
            if (stage != null) {
                stage.show();
                centerToScreen();
            }
        });
    }

    @Override
    public void closeWindow() {
        threadInvoker.invokeLater(() -> {
            if (stage != null)
                stage.close();
        });
    }

    @Override
    public void setOnClosingListener(Runnable listener) {
        threadInvoker.invokeLater(() -> {
            if (stage == null) return;
            stage.setOnCloseRequest(event -> {
                try {
                    if (listener != null)
                        listener.run();
                } catch (RuntimeException | LinkageError e) {
                    // A failing shutdown step must not keep the window on screen.
                    log.error("Error while closing the window", e);
                } finally {
                    if (isMainWindow()) {
                        // Exiting the toolkit from inside the close handler makes JavaFX throw
                        // "Not on FX application thread" when it hides the stage right after, so the
                        // exit is queued and the window closes first.
                        Platform.runLater(Platform::exit);
                    }
                }
            });
        });
    }

    @Override
    public void setTitle(String title) {
        threadInvoker.invokeLater(() -> {
            if (stage != null)
                stage.setTitle(title);
        });
    }
}
