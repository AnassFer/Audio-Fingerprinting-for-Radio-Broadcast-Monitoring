package radio.controller;

import java.io.File;
import java.util.List;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.print.PrinterJob;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import radio.model.features.ReportService;
import radio.model.features.ReportService.CsvDelimiter;

public class ReportsController {
    @FXML private VBox controls;
    @FXML private ComboBox<String> reportType;
    @FXML private TableView<List<String>> table;
    @FXML private Label status;
    private ReportService reports;

    @FXML
    private void initialize() {
        reportType.getItems().setAll("Daily plays", "Owner airtime", "Missed adverts");
        reportType.getSelectionModel().selectFirst();
        reportType.setOnAction(event -> refresh());
        table.setPlaceholder(new Label("No rows for this report"));
    }

    public void configure(ReportService reports) {
        this.reports = reports;
    }

    @FXML
    public void refresh() {
        if (controls.isDisable()) {
            return;
        }
        int type = reportType.getSelectionModel().getSelectedIndex();
        List<String> headers = switch (type) {
            case 0 -> List.of("Item ID", "Date", "Plays");
            case 1 -> List.of("Owner", "Airtime (ms)");
            default -> List.of("Schedule ID", "Item ID", "Title", "Owner", "Scheduled (UTC)");
        };
        table.getItems().clear();
        table.getColumns().clear();
        for (String header : headers) {
            int index = table.getColumns().size();
            var column = new TableColumn<List<String>, String>(header);
            column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().get(index)));
            table.getColumns().add(column);
        }
        FxWork.run(controls, status, "Loading report…", () -> rows(type), rows -> table.getItems().setAll(rows));
    }

    private List<List<String>> rows(int type) {
        return switch (type) {
            case 0 -> reports.getDailyPlayCounts().stream()
                    .map(r -> List.of(String.valueOf(r.itemId()), r.playDate().toString(), String.valueOf(r.playCount()))).toList();
            case 1 -> reports.getOwnerAirtime().stream()
                    .map(r -> List.of(r.owner(), String.valueOf(r.totalAirtimeMs()))).toList();
            default -> reports.getMissedAdverts().stream()
                    .map(r -> List.of(String.valueOf(r.scheduleId()), String.valueOf(r.itemId()), r.title(),
                            r.owner(), r.scheduledAt().toString())).toList();
        };
    }

    @FXML
    private void importSchedule() {
        var chooser = csvChooser("Import advert schedule");
        File file = chooser.showOpenDialog(controls.getScene().getWindow());
        if (file != null) {
            FxWork.run(controls, status, "Importing schedule…", () -> reports.importSchedule(file.toPath()),
                    count -> {
                        status.setText("Imported " + count + " scheduled adverts.");
                        if (reportType.getSelectionModel().getSelectedIndex() == 2) {
                            refresh();
                        }
                    });
        }
    }

    @FXML
    private void exportReport() {
        int type = reportType.getSelectionModel().getSelectedIndex();
        var chooser = new FileChooser();
        chooser.setTitle("Export report");
        var commaCsv = new FileChooser.ExtensionFilter("Comma-separated CSV (,)", "*.csv");
        var semicolonCsv = new FileChooser.ExtensionFilter("Semicolon-separated CSV (;)", "*.csv");
        chooser.getExtensionFilters().addAll(commaCsv, semicolonCsv);
        chooser.setSelectedExtensionFilter(commaCsv);
        chooser.setInitialFileName(reportType.getValue() + ".csv");
        File file = chooser.showSaveDialog(controls.getScene().getWindow());
        if (file != null) {
            var delimiter = chooser.getSelectedExtensionFilter() == semicolonCsv
                    ? CsvDelimiter.SEMICOLON : CsvDelimiter.COMMA;
            FxWork.run(controls, status, "Exporting…", () -> {
                switch (type) {
                    case 0 -> reports.exportDailyPlayCounts(file.toPath(), delimiter);
                    case 1 -> reports.exportOwnerAirtime(file.toPath(), delimiter);
                    default -> reports.exportMissedAdverts(file.toPath(), delimiter);
                }
                return file.getName();
            }, name -> status.setText("Exported " + name));
        }
    }

    private FileChooser csvChooser(String title) {
        var chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        return chooser;
    }

    @FXML
    private void printReport() {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            status.setText("No printer available.");
            return;
        }
        if (!job.showPrintDialog(controls.getScene().getWindow())) {
            return;
        }
        var layout = job.getJobSettings().getPageLayout();
        var headers = table.getColumns().stream().map(TableColumn::getText).toList();
        int offset = 0;
        do {
            var grid = new GridPane();
            grid.setHgap(4);
            grid.setVgap(4);
            double pageWidth = layout.getPrintableWidth();
            double width = pageWidth / headers.size() - 4;
            addPrintRow(grid, headers, 0, width);
            var page = new VBox(8, new Label(reportType.getValue()), grid);
            new javafx.scene.Scene(page);
            int row = 1;
            while (offset < table.getItems().size()) {
                int before = grid.getChildren().size();
                addPrintRow(grid, table.getItems().get(offset), row, width);
                page.applyCss();
                if (row > 1 && page.prefHeight(pageWidth) > layout.getPrintableHeight()) {
                    grid.getChildren().remove(before, grid.getChildren().size());
                    break;
                }
                row++;
                offset++;
            }
            page.applyCss();
            page.resize(pageWidth, page.prefHeight(pageWidth));
            page.layout();
            if (!job.printPage(page)) {
                job.cancelJob();
                status.setText("Printing failed.");
                return;
            }
        } while (offset < table.getItems().size());
        status.setText(job.endJob() ? "Sent to printer." : "Printing failed.");
    }

    private void addPrintRow(GridPane page, List<String> values, int row, double width) {
        for (int i = 0; i < values.size(); i++) {
            var label = new Label(values.get(i));
            label.setWrapText(true);
            label.setMinWidth(width);
            label.setMaxWidth(width);
            label.setPrefWidth(width);
            page.add(label, i, row);
        }
    }
}
