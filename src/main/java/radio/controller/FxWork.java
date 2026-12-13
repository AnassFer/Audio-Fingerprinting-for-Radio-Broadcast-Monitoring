package radio.controller;

import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.concurrent.Task;
import javafx.scene.Node;
import javafx.scene.control.Label;

final class FxWork {
    private FxWork() {}

    static <T> void run(Node controls, Label status, String message, Callable<T> work, Consumer<T> done) {
        if (controls.isDisable()) {
            return;
        }
        controls.setDisable(true);
        status.setText(message);
        var task = new Task<T>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> {
            controls.setDisable(false);
            status.setText("");
            done.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            controls.setDisable(false);
            Throwable error = task.getException();
            status.setText(error.getMessage() == null ? error.toString() : error.getMessage());
        });
        Thread.startVirtualThread(task);
    }
}
