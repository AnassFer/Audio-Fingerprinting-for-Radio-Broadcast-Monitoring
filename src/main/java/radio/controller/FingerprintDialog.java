package radio.controller;

import java.nio.file.Path;
import java.util.Locale;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Window;
import radio.model.application.FingerprintInspection;
import radio.model.domain.Detection;

final class FingerprintDialog {
    static void show(Window owner, FingerprintInspection inspector, Path wav, Detection detection) {
        var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle("Fingerprint comparison");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        var status = new Label();
        var images = new HBox(12);
        var content = new VBox(10, images, status);
        dialog.getDialogPane().setContent(content);
        dialog.setResizable(true);
        dialog.show();
        FxWork.run(images, status, "Loading aligned blocks…", () -> inspector.inspect(wav, detection), block -> {
            int[] query = block.broadcast();
            int[] reference = block.reference();
            int[] differences = new int[query.length];
            for (int i = 0; i < query.length; i++) {
                differences[i] = query[i] ^ reference[i];
            }
            images.getChildren().setAll(grid("Broadcast", query, Color.WHITE),
                    grid("Reference", reference, Color.WHITE), grid("Mismatched bits", differences, Color.SALMON));
            var match = block.match();
            status.setText(String.format(Locale.ROOT, "Broadcast frame %d · Reference frame %d · BER %.2f%%",
                    match.broadcastStartFrame(), match.referenceStartFrame(), match.bitErrorRate() * 100));
            if (dialog.isShowing()) {
                dialog.getDialogPane().getScene().getWindow().sizeToScene();
            }
        });
    }

    private static VBox grid(String name, int[] words, Color setBit) {
        var image = new Canvas(words.length * 3, 32 * 4);
        var pen = image.getGraphicsContext2D();
        pen.setFill(Color.BLACK);
        pen.fillRect(0, 0, image.getWidth(), image.getHeight());
        pen.setFill(setBit);
        for (int frame = 0; frame < words.length; frame++) {
            for (int bit = 0; bit < 32; bit++) {
                if ((words[frame] & (1 << bit)) != 0) {
                    pen.fillRect(frame * 3, (31 - bit) * 4, 3, 4);
                }
            }
        }
        return new VBox(4, new Label(name), image);
    }
}
