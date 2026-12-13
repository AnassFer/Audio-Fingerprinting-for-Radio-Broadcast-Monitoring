package radio.controller;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.Callable;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ComboBox;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.XYChart;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import radio.model.domain.ReferenceItem;
import radio.model.features.NoiseEvaluation;
import radio.model.features.NoiseEvaluation.Trial;
import radio.model.features.EvaluationResult;

public class EvaluationController {
    @FXML private VBox experiments;
    @FXML private ComboBox<ReferenceItem> reference;
    @FXML private Label wavName;
    @FXML private ComboBox<Double> noiseLevel;
    @FXML private LineChart<Number, Number> quality;
    @FXML private LineChart<Number, Number> timing;
    private List<Trial> trials = List.of();
    private final Map<Long, Path> sources = new HashMap<>();
    private Path speech;
    @FXML private javafx.scene.control.CheckBox useSpeech;

    public void configure(NoiseEvaluation evaluation, List<ReferenceItem> items, Path wav, ReferenceItem initial) {
        experiments.setManaged(true);
        experiments.setVisible(true);
        reference.getItems().setAll(items);
        reference.setConverter(new javafx.util.StringConverter<>() {
            public String toString(ReferenceItem item) {
                return item == null ? "" : item.title() + " · " + item.owner();
            }
            public ReferenceItem fromString(String value) { return null; }
        });
        if (initial != null) {
            sources.put(initial.id(), wav);
        }
        reference.valueProperty().addListener((p, old, item) -> {
            Path source = item == null ? null : sources.get(item.id());
            wavName.setText(source == null ? "Choose the reference WAV" : source.getFileName().toString());
        });
        reference.setValue(initial);
        noiseLevel.setOnAction(event -> {
            int index = noiseLevel.getSelectionModel().getSelectedIndex();
            if (index >= 0 && index < trials.size()) {
                showResult(trials.get(index).metrics());
            }
        });
        runButton.setText("Run noise evaluation");
        runButton.setDisable(false);
        experiments.disableProperty().bind(runButton.disableProperty());
        runButton.setOnAction(event -> {
            var item = reference.getValue();
            if (item == null || !sources.containsKey(item.id())) {
                statusLabel.setText("Select an imported reference and its matching WAV file.");
                return;
            }
            Path source = sources.get(item.id());
            Path background = useSpeech.isSelected() ? speech : null;
            long second = item.durationMs() + 5000;
            var placements = List.of(new NoiseEvaluation.Clip(item.id(), source, 2048, 1),
                    new NoiseEvaluation.Clip(item.id(), source, second, 0.75));
            runButton.setDisable(true);
            quality.getData().clear();
            timing.getData().clear();
            noiseLevel.getItems().clear();
            clearMetrics();
            var task = new Task<List<Trial>>() {
                protected List<Trial> call() throws Exception {
                    return evaluation.run(placements, second + item.durationMs() + 2000, List.of(0.0, 0.02, 0.08), background);
                }
            };
            statusLabel.setText("Scanning three noise levels…");
            task.setOnSucceeded(e -> {
                runButton.setDisable(false);
                plot(task.getValue());
                statusLabel.setText("Evaluation complete");
            });
            task.setOnFailed(e -> {
                runButton.setDisable(false);
                statusLabel.setText("Evaluation failed. " + task.getException().getMessage());
            });
            Thread.startVirtualThread(task);
        });
    }

    public void addReference(ReferenceItem item, Path source) {
        if (source != null) {
            sources.put(item.id(), source);
        }
        reference.getItems().add(item);
        if (reference.getValue() == null) {
            reference.setValue(item);
        }
    }

    @FXML
    private void chooseClip() {
        if (reference.getValue() == null) {
            statusLabel.setText("Select a library reference first.");
            return;
        }
        Path selected = chooseWav();
        if (selected != null) {
            sources.put(reference.getValue().id(), selected);
            wavName.setText(selected.getFileName().toString());
        }
    }

    @FXML
    private void chooseSpeech() {
        Path selected = chooseWav();
        if (selected != null) {
            speech = selected;
            useSpeech.setText(speech.getFileName().toString());
            useSpeech.setDisable(false);
            useSpeech.setSelected(true);
        }
    }

    private Path chooseWav() {
        var chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("WAV audio", "*.wav", "*.WAV"));
        var file = chooser.showOpenDialog(runButton.getScene().getWindow());
        return file == null ? null : file.toPath();
    }

    private void plot(List<Trial> result) {
        trials = result;
        quality.getData().clear();
        timing.getData().clear();
        var precision = series(quality, "Precision");
        var recall = series(quality, "Recall");
        var f1 = series(quality, "F1");
        var error = series(timing, "Mean timing error");
        for (var trial : trials) {
            double noise = trial.noise();
            var metrics = trial.metrics();
            precision.getData().add(new XYChart.Data<>(noise, metrics.precision()));
            recall.getData().add(new XYChart.Data<>(noise, metrics.recall()));
            f1.getData().add(new XYChart.Data<>(noise, metrics.f1()));
            metrics.meanAbsoluteTimingErrorMs().ifPresent(ms -> error.getData().add(new XYChart.Data<>(noise, ms)));
        }
        noiseLevel.getItems().setAll(trials.stream().map(Trial::noise).toList());
        noiseLevel.getSelectionModel().selectFirst();
        showResult(trials.getFirst().metrics());
    }

    private XYChart.Series<Number, Number> series(LineChart<Number, Number> chart, String name) {
        var series = new XYChart.Series<Number, Number>();
        series.setName(name);
        chart.getData().add(series);
        return series;
    }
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
        clearMetrics();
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

    private void clearMetrics() {
        precisionLabel.setText("-");
        recallLabel.setText("-");
        f1Label.setText("-");
        timingErrorLabel.setText("-");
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
