package radio.controller;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Callable;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import radio.model.features.EvaluationResult;

public class EvaluationController {
    @FXML
    private Button runButton;
    @FXML
    private Label precisionLabel;
    @FXML
    private Label recallLabel;
    @FXML
    private Label f1Label;
    @FXML
    private Label timingErrorLabel;
    @FXML
    private Label statusLabel;

    public void setEvaluation(Callable<EvaluationResult> evaluation) {
        runButton.setOnAction(event -> runEvaluation(evaluation));
        runButton.setDisable(false);
    }

    private void runEvaluation(Callable<EvaluationResult> evaluation) {
        runButton.setDisable(true);
        precisionLabel.setText("-");
        recallLabel.setText("-");
        f1Label.setText("-");
        timingErrorLabel.setText("-");
        statusLabel.setText("Evaluating...");

        var task = new Task<EvaluationResult>() {
            @Override
            protected EvaluationResult call() throws Exception {
                return Objects.requireNonNull(evaluation.call(), "Evaluation returned no result");
            }
        };
        task.setOnSucceeded(event -> {
            showResult(task.getValue());
            statusLabel.setText("Evaluation complete");
            runButton.setDisable(false);
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            String message = failure.getMessage();
            statusLabel.setText("Evaluation failed. "
                    + (message == null || message.isBlank() ? failure.getClass().getSimpleName() : message));
            runButton.setDisable(false);
        });
        Thread.startVirtualThread(task);
    }

    private void showResult(EvaluationResult result) {
        NumberFormat percent = NumberFormat.getPercentInstance(Locale.ROOT);
        percent.setMaximumFractionDigits(1);
        precisionLabel.setText(percent.format(result.precision()));
        recallLabel.setText(percent.format(result.recall()));
        f1Label.setText(percent.format(result.f1()));

        NumberFormat millis = NumberFormat.getNumberInstance(Locale.ROOT);
        millis.setMaximumFractionDigits(2);
        var timingError = result.meanAbsoluteTimingErrorMs();
        timingErrorLabel.setText(timingError.isPresent()
                ? millis.format(timingError.getAsDouble()) + " ms"
                : "Unavailable");
    }
}
