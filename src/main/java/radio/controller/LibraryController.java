package radio.controller;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioSystem;

import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import radio.model.domain.ContentType;
import radio.model.domain.ReferenceItem;

public class LibraryController {
    private static final ReferenceImporter SAMPLE_IMPORTER = (wav, title, type, owner) -> {
        AudioFileFormat format = AudioSystem.getAudioFileFormat(wav.toFile());
        if (!AudioFileFormat.Type.WAVE.equals(format.getType()) || format.getFrameLength() == 0) {
            throw new IOException("Choose a WAV file that contains audio.");
        }
        return null;
    };

    private final ObjectProperty<Path> selectedWav = new SimpleObjectProperty<>();
    private final BooleanProperty importing = new SimpleBooleanProperty();
    private ReferenceImporter importer = SAMPLE_IMPORTER;
    private java.util.function.BiConsumer<ReferenceItem, Path> onImported = (item, wav) -> {};

    @FXML
    private Button chooseWavButton;
    @FXML
    private Label fileNameLabel;
    @FXML
    private TextField titleField;
    @FXML
    private ComboBox<ContentType> contentTypeBox;
    @FXML
    private TextField ownerField;
    @FXML
    private Button importButton;
    @FXML
    private ProgressIndicator importProgress;
    @FXML
    private Label importStatusLabel;
    @FXML
    private VBox savedReferences;
    @FXML
    private TableView<ReferenceItem> referenceTable;
    @FXML
    private TableColumn<ReferenceItem, String> referenceTitle;
    @FXML private TableColumn<ReferenceItem, Long> referenceId;
    @FXML
    private TableColumn<ReferenceItem, String> referenceType;
    @FXML
    private TableColumn<ReferenceItem, String> referenceOwner;
    @FXML
    private TableColumn<ReferenceItem, String> referenceDuration;

    @FXML
    private void initialize() {
        contentTypeBox.getItems().setAll(ContentType.values());
        contentTypeBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(ContentType type) {
                if (type == null) {
                    return "";
                }
                String name = type.name().toLowerCase(Locale.ROOT);
                return Character.toUpperCase(name.charAt(0)) + name.substring(1);
            }

            @Override
            public ContentType fromString(String text) {
                return text == null || text.isBlank() ? null : ContentType.valueOf(text.strip().toUpperCase(Locale.ROOT));
            }
        });

        importButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> importing.get() || selectedWav.get() == null || titleField.getText().isBlank()
                        || contentTypeBox.getValue() == null || ownerField.getText().isBlank(),
                importing, selectedWav, titleField.textProperty(), contentTypeBox.valueProperty(), ownerField.textProperty()));
        chooseWavButton.disableProperty().bind(importing);
        titleField.disableProperty().bind(importing);
        contentTypeBox.disableProperty().bind(importing);
        ownerField.disableProperty().bind(importing);
        importProgress.visibleProperty().bind(importing);
        importProgress.managedProperty().bind(importing);
        referenceTitle.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().title()));
        referenceId.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().id()));
        referenceType.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(
                contentTypeBox.getConverter().toString(cell.getValue().type())));
        referenceOwner.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().owner()));
        referenceDuration.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(
                String.format(Locale.ROOT, "%.2f s", cell.getValue().durationMs() / 1_000.0)));
    }

    public void setImporter(ReferenceImporter importer) {
        this.importer = Objects.requireNonNull(importer);
    }

    public void setOnImported(java.util.function.BiConsumer<ReferenceItem, Path> action) {
        onImported = action;
    }

    public void addReference(ReferenceItem item) {
        referenceTable.getItems().add(item);
        onImported.accept(item, null);
    }

    public List<ReferenceItem> savedItems() {
        return List.copyOf(referenceTable.getItems());
    }

    public void showSavedReferences(List<ReferenceItem> items) {
        referenceTable.getItems().setAll(items);
        savedReferences.setVisible(true);
        savedReferences.setManaged(true);
    }

    public void prefill(Path wav, String title, ContentType type, String owner) {
        selectWav(wav.toFile());
        titleField.setText(title);
        contentTypeBox.setValue(type);
        ownerField.setText(owner);
    }

    @FXML
    private void importWav() {
        if (importButton.isDisabled()) {
            return;
        }

        Path wav = selectedWav.get();
        String title = titleField.getText().strip();
        ContentType type = contentTypeBox.getValue();
        String owner = ownerField.getText().strip();
        ReferenceImporter currentImporter = importer;

        importing.set(true);
        importStatusLabel.setText("Importing " + title + "...");
        var task = new Task<ReferenceItem>() {
            @Override
            protected ReferenceItem call() throws Exception {
                return currentImporter.importWav(wav, title, type, owner);
            }
        };
        task.setOnSucceeded(event -> {
            if (task.getValue() != null) {
                referenceTable.getItems().add(task.getValue());
                onImported.accept(task.getValue(), wav);
            }
            selectedWav.set(null);
            fileNameLabel.setText("No WAV selected");
            titleField.clear();
            contentTypeBox.setValue(null);
            ownerField.clear();
            importStatusLabel.setText(currentImporter == SAMPLE_IMPORTER
                    ? "Sample import complete for " + title + "."
                    : "Imported " + title + ".");
            importing.set(false);
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            String message = failure.getMessage();
            importStatusLabel.setText("Import failed. "
                    + (message == null || message.isBlank() ? failure.getClass().getSimpleName() : message));
            importing.set(false);
        });
        Thread.startVirtualThread(task);
    }

    @FXML
    private void chooseWav() {
        var chooser = new FileChooser();
        chooser.setTitle("Choose WAV");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("WAV audio", "*.wav", "*.WAV"));
        selectWav(chooser.showOpenDialog(chooseWavButton.getScene().getWindow()));
    }

    private void selectWav(File file) {
        if (file == null) {
            return;
        }

        String name = file.getName();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".wav") || !file.isFile() || !file.canRead()) {
            selectedWav.set(null);
            fileNameLabel.setText("Choose a readable WAV file.");
            return;
        }

        selectedWav.set(file.toPath());
        fileNameLabel.setText(name);
    }

    @FunctionalInterface
    public interface ReferenceImporter {
        ReferenceItem importWav(Path wav, String title, ContentType type, String owner) throws Exception;
    }
}
