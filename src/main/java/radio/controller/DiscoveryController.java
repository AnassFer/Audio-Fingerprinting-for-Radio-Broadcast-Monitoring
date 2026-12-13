package radio.controller;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import radio.model.application.BroadcastScanService.ScanResult;
import radio.model.application.DiscoveryWorkflow;
import radio.model.domain.ContentType;
import radio.model.domain.ReferenceItem;
import radio.model.features.RepeatGroup;
import radio.model.features.TimeInterval;

public class DiscoveryController {
    @FXML private VBox controls;
    @FXML private Label source;
    @FXML private Label status;
    @FXML private Canvas heatmap;
    @FXML private Label mapRange;
    @FXML private ComboBox<String> groups;
    @FXML private ComboBox<String> occurrences;
    @FXML private TextField title;
    @FXML private TextField owner;
    @FXML private ComboBox<ContentType> type;
    @FXML private Button find;
    @FXML private Button save;
    private List<RepeatGroup> repeats = List.of();
    private double[][] similarity = new double[0][0];
    private final List<TimeInterval> known = new ArrayList<>();
    private ScanResult scan;
    private DiscoveryWorkflow discovery;
    private Consumer<ReferenceItem> imported;

    @FXML
    private void initialize() {
        type.getItems().setAll(ContentType.values());
        type.setValue(ContentType.JINGLE);
        groups.setOnAction(event -> selectGroup());
        save.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                () -> occurrences.getValue() == null || title.getText().isBlank() || owner.getText().isBlank(),
                occurrences.valueProperty(), title.textProperty(), owner.textProperty()));
        draw();
    }

    public void configure(DiscoveryWorkflow discovery, Consumer<ReferenceItem> imported) {
        this.discovery = discovery;
        this.imported = imported;
    }

    public void useScan(ScanResult result) {
        scan = result;
        known.clear();
        result.detections().forEach(d -> known.add(new TimeInterval(d.startMs(), d.endMs())));
        find.setDisable(false);
        source.setText(result.recording().audioPath().getFileName().toString());
        similarity = new double[0][0];
        mapRange.setText(String.format(Locale.ROOT, "Both axes: 0 – %.2f s", scan.durationMs() / 1000.0));
        showGroups(List.of());
        status.setText("");
    }

    @FXML
    private void findRepeats() {
        var input = scan;
        var excluded = List.copyOf(known);
        showGroups(List.of());
        FxWork.run(controls, status, "Comparing unknown segments…",
                () -> discovery.discover(input.recording().audioPath(), excluded), result -> {
                    if (scan == input) {
                        similarity = result.similarity();
                        showGroups(result.groups());
                        status.setText(repeats.size() + " repeat groups found.");
                    }
                });
    }

    private void showGroups(List<RepeatGroup> result) {
        repeats = result;
        groups.getItems().clear();
        occurrences.getItems().clear();
        for (int i = 0; i < repeats.size(); i++) {
            groups.getItems().add("Group " + (i + 1) + " · " + repeats.get(i).intervals().size() + " occurrences");
        }
        groups.getSelectionModel().selectFirst();
        selectGroup();
    }

    private void selectGroup() {
        occurrences.getItems().clear();
        int selected = groups.getSelectionModel().getSelectedIndex();
        if (selected >= 0 && selected < repeats.size()) {
            for (TimeInterval interval : repeats.get(selected).intervals()) {
                occurrences.getItems().add(String.format(Locale.ROOT, "%.2f – %.2f s",
                        interval.startMs() / 1000.0, interval.endMs() / 1000.0));
            }
            occurrences.getSelectionModel().selectFirst();
        }
        draw();
    }

    private void draw() {
        var pen = heatmap.getGraphicsContext2D();
        double size = heatmap.getWidth();
        pen.setFill(Color.web("#20252a"));
        pen.fillRect(0, 0, size, size);
        if (scan == null) {
            return;
        }
        double scale = size / scan.durationMs();
        for (int y = 0; y < similarity.length; y++) {
            double cell = size / similarity.length;
            for (int x = 0; x < similarity.length; x++) {
                double intensity = Math.pow(similarity[y][x], 3);
                pen.setFill(Color.web("#152230").interpolate(Color.LIGHTSKYBLUE, intensity));
                pen.fillRect(x * cell, y * cell, cell + 0.2, cell + 0.2);
            }
        }
        for (int group = 0; group < repeats.size(); group++) {
            pen.setStroke(group == groups.getSelectionModel().getSelectedIndex()
                    ? Color.TURQUOISE : Color.STEELBLUE);
            pen.setLineWidth(3);
            var intervals = repeats.get(group).intervals();
            for (var a : intervals) {
                for (var b : intervals) {
                    double length = Math.min(a.endMs() - a.startMs(), b.endMs() - b.startMs()) * scale;
                    pen.strokeLine(a.startMs() * scale, b.startMs() * scale,
                            a.startMs() * scale + length, b.startMs() * scale + length);
                }
            }
        }
    }

    @FXML
    private void importRepeat() {
        int group = groups.getSelectionModel().getSelectedIndex();
        int occurrence = occurrences.getSelectionModel().getSelectedIndex();
        var input = scan;
        var interval = repeats.get(group).intervals().get(occurrence);
        var name = title.getText().strip();
        var station = owner.getText().strip();
        var content = type.getValue();
        FxWork.run(controls, status, "Adding to library…",
                () -> discovery.importInterval(input.recording().audioPath(), interval, name, content, station), item -> {
                    imported.accept(item);
                    if (scan == input) {
                        known.addAll(repeats.get(group).intervals());
                        var remaining = new ArrayList<>(repeats);
                        remaining.remove(group);
                        showGroups(remaining);
                        title.clear();
                    }
                    status.setText("Added " + item.title() + ". Rescan the broadcast to identify its plays.");
                });
    }
}
