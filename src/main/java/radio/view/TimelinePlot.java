package radio.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.LongFunction;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollBar;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import radio.model.domain.BerTrace;
import radio.model.domain.ContentType;
import radio.model.domain.Detection;
import radio.model.domain.ReferenceItem;

public class TimelinePlot extends Region {
    private static final double AXIS_LEFT = 66;
    private static final double LANE_TOP = 62;
    private static final Color TEXT = Color.web("#f0f0f0");
    private static final Color MUTED = Color.web("#9e9e9e");
    private static final Color GRID = Color.web("#3d3d3d");
    private static final Color PANEL = Color.web("#222222");
    private static final Color HEADER = Color.web("#2b2b2b");
    private static final Color ALTERNATE_LANE = Color.web("#333333");
    private static final Color PLAYHEAD = Color.web("#c93b3b");
    private static final Color BER_LINE = Color.web("#e8e8e8");
    private static final Font TITLE_FONT = Font.font("Segoe UI", FontWeight.SEMI_BOLD, 14);
    private static final Font LABEL_FONT = Font.font("Segoe UI", 12);
    private static final Font BLOCK_FONT = Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13);
    private static final Font AXIS_FONT = Font.font("Consolas", 12);
    private static final List<Lane> LANES = List.of(
            new Lane("Songs", Color.web("#2b72b5"), Color.web("#245f98")),
            new Lane("Adverts", Color.web("#cc6e1b"), Color.web("#a45918")),
            new Lane("Jingles", Color.web("#1e877f"), Color.web("#18776f")),
            new Lane("Other", MUTED, Color.web("#333e4c")));

    private final Canvas canvas = new Canvas();
    private final ScrollBar panBar = new ScrollBar();
    private final BooleanProperty timelineVisible = new SimpleBooleanProperty(true);
    private final BooleanProperty berVisible = new SimpleBooleanProperty(true);
    private final Button collapseTimeline = panelButton("−", "Collapse or restore the timeline");
    private final Button focusTimeline = panelButton("□", "Toggle the expanded timeline layout");
    private final Button closeTimeline = panelButton("×", "Hide the timeline panel");
    private final Button closeBer = panelButton("×", "Hide the BER panel");
    private final List<DetectionBlock> hitAreas = new ArrayList<>();
    private List<Detection> detections = List.of();
    private Optional<BerTrace> berTrace = Optional.empty();
    private LongFunction<Optional<ReferenceItem>> references = id -> Optional.empty();
    private Consumer<Detection> playDetection = detection -> {};
    private Detection selected;
    private Detection playing;
    private boolean timelineCollapsed;
    private boolean sampleBer;
    private long playheadPositionMs = -1;
    private long durationMs = 10_000;
    private double zoom = 1;
    private double scrollPosition;

    public TimelinePlot() {
        panBar.setId("timelineScroll");
        panBar.setMax(1);
        panBar.setUnitIncrement(0.05);
        panBar.setBlockIncrement(0.25);
        panBar.setAccessibleText("Pan timeline and BER curve");
        getChildren().addAll(canvas, panBar, collapseTimeline, focusTimeline, closeTimeline, closeBer);
        timelineVisible.addListener((property, previous, visible) -> draw());
        berVisible.addListener((property, previous, visible) -> draw());
        collapseTimeline.setOnAction(event -> {
            timelineCollapsed = !timelineCollapsed;
            collapseTimeline.setText(timelineCollapsed ? "+" : "−");
            draw();
        });
        focusTimeline.setOnAction(event -> {
            timelineCollapsed = false;
            collapseTimeline.setText("−");
            berVisible.set(!berVisible.get());
        });
        closeTimeline.setOnAction(event -> timelineVisible.set(false));
        closeBer.setOnAction(event -> berVisible.set(false));
        setMinHeight(235);
        setPrefHeight(460);
        canvas.setOnMouseMoved(event -> canvas.setCursor(blockAt(event.getX(), event.getY()) == null
                ? Cursor.DEFAULT : Cursor.HAND));
        canvas.setOnMouseClicked(event -> {
            Detection detection = blockAt(event.getX(), event.getY());
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 1 && detection != null) {
                playDetection.accept(detection);
            }
        });
    }

    public void configure(long durationMs, LongFunction<Optional<ReferenceItem>> references,
                          Optional<BerTrace> berTrace, boolean sampleBer) {
        this.durationMs = Math.max(1, durationMs);
        this.references = references;
        this.berTrace = berTrace;
        this.sampleBer = sampleBer;
        draw();
    }

    public void setOnPlay(Consumer<Detection> action) {
        playDetection = action;
    }

    public void setDetections(List<Detection> detections) {
        this.detections = List.copyOf(detections);
        draw();
    }

    public void setSelected(Detection detection) {
        selected = detection;
        draw();
    }

    public void setPlaying(Detection detection) {
        playing = detection;
        draw();
    }

    public BooleanProperty timelineVisibleProperty() {
        return timelineVisible;
    }

    public BooleanProperty berVisibleProperty() {
        return berVisible;
    }

    public ScrollBar panBar() {
        return panBar;
    }

    public void setPlayheadPositionMs(long positionMs) {
        if (playheadPositionMs != positionMs) {
            playheadPositionMs = positionMs;
            draw();
        }
    }

    public void setViewport(double zoom, double scrollPosition) {
        this.zoom = zoom;
        this.scrollPosition = scrollPosition;
        draw();
    }

    @Override
    protected void layoutChildren() {
        canvas.setWidth(getWidth());
        canvas.setHeight(getHeight());
        draw();
    }

    private void draw() {
        hitAreas.clear();
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        if (width <= AXIS_LEFT + 24 || height < getMinHeight()) {
            return;
        }

        boolean showTimeline = timelineVisible.get();
        boolean drawTimeline = showTimeline && !timelineCollapsed;
        boolean showBer = berVisible.get();
        List<LaneDetection> entries = detections.stream().map(this::laneDetection).toList();
        int laneCount = entries.stream().anyMatch(entry -> entry.lane() == 3) ? 4 : 3;
        double laneHeight = Math.clamp((height * 0.52 - LANE_TOP) / laneCount, 20, 66);
        if (!showBer) {
            laneHeight = (height - LANE_TOP - 14) / laneCount;
        }
        double trackEnd = drawTimeline ? LANE_TOP + laneHeight * laneCount : 32;
        double berPanelTop = showTimeline ? trackEnd + (drawTimeline ? 20 : 9) : 0;
        double berTop = berPanelTop + 39;
        double berPanelEnd = height - (drawTimeline ? 0 : 14);
        double berBottom = berPanelEnd - 25;
        double span = durationMs / zoom;
        var axis = new TimeAxis((durationMs - span) * scrollPosition, span, width - AXIS_LEFT - 18);
        GraphicsContext graphics = canvas.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        placeButton(collapseTimeline, showTimeline, width - 73, 4);
        placeButton(focusTimeline, showTimeline, width - 49, 4);
        placeButton(closeTimeline, showTimeline, width - 25, 4);
        placeButton(closeBer, showBer, width - 25, berPanelTop + 4);
        panBar.setVisible(drawTimeline || showBer);
        panBar.resizeRelocate(0, drawTimeline ? trackEnd + 1 : height - 13, width, 13);
        if (showTimeline) {
            panel(graphics, width, 0, trackEnd);
            heading(graphics, "Broadcast Timeline", "", width - 74, 0);
        }
        if (showBer) {
            panel(graphics, width, berPanelTop, berPanelEnd - berPanelTop);
            heading(graphics, "Bit Error Rate (BER) Curve", berCaption(), width - 25, berPanelTop);
        }
        if (drawTimeline) {
            drawLanes(graphics, axis, laneCount, laneHeight);
            drawRuler(graphics, axis, trackEnd, LANE_TOP, 49);
            for (LaneDetection entry : entries) {
                drawDetection(graphics, axis, laneHeight, entry);
            }
        }
        if (showBer) {
            drawRuler(graphics, axis, berBottom, berTop, berBottom + 17);
            drawBerAxes(graphics, axis, berTop, berBottom);
            berTrace.ifPresent(trace -> drawBer(graphics, axis, berTop, berBottom, trace));
        }
        if (axis.contains(playheadPositionMs)) {
            double x = axis.x(playheadPositionMs);
            graphics.setStroke(PLAYHEAD);
            if (drawTimeline) {
                graphics.strokeLine(x, 54, x, trackEnd);
                graphics.setFill(PLAYHEAD);
                graphics.fillRect(x - 3, 52, 6, 6);
            }
            if (showBer) {
                graphics.strokeLine(x, berTop, x, berBottom);
            }
        }
        if (drawTimeline) {
            drawPlaybackNote(graphics, width, trackEnd, entries);
        }
    }

    private static Button panelButton(String symbol, String accessibleText) {
        var button = new Button(symbol);
        button.setAccessibleText(accessibleText);
        button.getStyleClass().add("panel-action");
        return button;
    }

    private static void placeButton(Button button, boolean visible, double x, double y) {
        button.setVisible(visible);
        button.resizeRelocate(x, y, 22, 24);
    }

    private static void panel(GraphicsContext graphics, double width, double y, double height) {
        graphics.setFill(PANEL);
        graphics.fillRect(0, y, width, height);
        graphics.setFill(HEADER);
        graphics.fillRect(0, y, width, Math.min(32, height));
        graphics.setStroke(GRID);
        graphics.strokeRect(0.5, y + 0.5, width - 1, height - 1);
        graphics.strokeLine(0, y + 32, width, y + 32);
    }

    private static void heading(GraphicsContext graphics, String title, String note, double width, double top) {
        graphics.setFont(TITLE_FONT);
        graphics.setFill(TEXT);
        graphics.fillText(title, 15, top + 23);
        graphics.setFill(MUTED);
        graphics.setFont(LABEL_FONT);
        graphics.setTextAlign(TextAlignment.RIGHT);
        graphics.fillText(note, width - 15, top + 23);
        graphics.setTextAlign(TextAlignment.LEFT);
    }

    private static void drawLanes(GraphicsContext graphics, TimeAxis axis, int laneCount, double laneHeight) {
        graphics.setFont(LABEL_FONT);
        for (int index = 0; index < laneCount; index++) {
            double y = LANE_TOP + index * laneHeight;
            if (index % 2 == 1) {
                graphics.setFill(ALTERNATE_LANE);
                graphics.fillRect(1, y, AXIS_LEFT + axis.width() + 16, laneHeight);
            }
            graphics.setStroke(GRID);
            graphics.strokeLine(0, y, AXIS_LEFT + axis.width() + 18, y);
            graphics.setFill(LANES.get(index).accent());
            double labelWidth = laneHeight >= 48 ? 26 : AXIS_LEFT - 2;
            graphics.fillRect(1, y + 1, labelWidth, laneHeight - 1);
            graphics.setFill(TEXT);
            graphics.save();
            graphics.translate(labelWidth / 2 + 1, y + laneHeight / 2);
            if (laneHeight >= 48) {
                graphics.rotate(-90);
            }
            graphics.setTextAlign(TextAlignment.CENTER);
            graphics.fillText(LANES.get(index).title().toUpperCase(Locale.ROOT), 0, 4);
            graphics.restore();
        }
    }

    private static void drawRuler(GraphicsContext graphics, TimeAxis axis, double bottom, double top, double labelY) {
        graphics.setFont(AXIS_FONT);
        graphics.setFill(MUTED);
        graphics.setStroke(GRID);
        graphics.strokeLine(AXIS_LEFT, top, AXIS_LEFT, bottom);
        double tick = 250;
        while (tick * axis.width() / axis.span() < 78) {
            tick *= 2;
        }
        if (labelY < top) {
            double minorTick = tick / 4;
            for (double time = Math.ceil(axis.start() / minorTick) * minorTick;
                 axis.contains(time); time += minorTick) {
                double x = axis.x(time);
                graphics.strokeLine(x, top - 4, x, top);
            }
        }
        for (double time = Math.ceil(axis.start() / tick) * tick; axis.contains(time); time += tick) {
            double x = axis.x(time);
            graphics.strokeLine(x, top, x, bottom);
            graphics.setTextAlign(x + 32 > AXIS_LEFT + axis.width() ? TextAlignment.RIGHT : TextAlignment.LEFT);
            graphics.fillText(axisTime((long) time), x, labelY);
        }
        graphics.setTextAlign(TextAlignment.LEFT);
    }

    private static void drawBerAxes(GraphicsContext graphics, TimeAxis axis, double top, double bottom) {
        graphics.setTextAlign(TextAlignment.RIGHT);
        int divisions = bottom - top >= 90 ? 5 : bottom - top >= 48 ? 2 : 1;
        for (int index = 0; index <= divisions; index++) {
            double value = (double) index / divisions;
            double y = top + (bottom - top) * value;
            graphics.strokeLine(AXIS_LEFT, y, AXIS_LEFT + axis.width(), y);
            graphics.fillText(String.format(Locale.ROOT, "%.1f", 1 - value), AXIS_LEFT - 9, y + 4);
        }
        graphics.setTextAlign(TextAlignment.LEFT);
    }

    private void drawDetection(GraphicsContext graphics, TimeAxis axis, double laneHeight, LaneDetection entry) {
        Detection detection = entry.detection();
        double left = Math.max(AXIS_LEFT, axis.x(detection.startMs()));
        double right = Math.min(AXIS_LEFT + axis.width(), axis.x(detection.endMs()));
        if (right - left <= 1) {
            return;
        }
        double width = right - left;
        double blockHeight = laneHeight - 12;
        double y = LANE_TOP + entry.lane() * laneHeight + 6;
        Lane lane = LANES.get(entry.lane());
        boolean active = detection.equals(playing);
        graphics.setFill(active ? lane.fill().darker() : lane.fill());
        graphics.fillRoundRect(left, y, width, blockHeight, 7, 7);
        graphics.setStroke(active ? Color.web("#ffc17d") : detection.equals(selected) ? TEXT : lane.accent());
        graphics.strokeRoundRect(left + 0.5, y + 0.5, width - 1, blockHeight - 1, 7, 7);
        double padding = active && width > 88 && blockHeight >= 26 ? 27 : 9;
        if (padding == 27) {
            double center = y + blockHeight / 2;
            graphics.setFill(Color.web("#222222"));
            graphics.fillOval(left + 5, center - 8, 16, 16);
            graphics.setFill(Color.WHITE);
            graphics.fillPolygon(new double[] {left + 11, left + 11, left + 17},
                    new double[] {center - 4, center + 4, center}, 3);
        }
        graphics.setFill(TEXT);
        if (width > 48 && blockHeight >= 22) {
            graphics.setFont(BLOCK_FONT);
            graphics.fillText(entry.title(), left + padding,
                    y + (blockHeight >= 38 ? 17 : blockHeight / 2 + 4), width - padding - 9);
        }
        if (width >= 65 && blockHeight >= 38) {
            graphics.setFont(AXIS_FONT);
            String details = Math.round(detection.confidence() * 100) + "% conf.";
            if (width >= 110) {
                details = axisTime(detection.startMs()) + "–" + axisTime(detection.endMs()) + "   " + details;
            }
            graphics.fillText(details, left + padding, y + 33, width - padding - 9);
        }
        hitAreas.add(new DetectionBlock(new Rectangle2D(left, y, width, blockHeight), detection));
    }

    private String berCaption() {
        if (berTrace.isEmpty()) {
            return "Scan a broadcast to see BER";
        }
        if (berTrace.get().points().isEmpty()) {
            return "No fingerprint comparisons to plot";
        }
        return sampleBer ? "Illustrative sample trace" : "Lowest measured BER per sampled block";
    }

    private static void drawBer(GraphicsContext graphics, TimeAxis axis, double top, double bottom, BerTrace trace) {
        double thresholdY = bottom - trace.threshold() * (bottom - top);
        graphics.setStroke(PLAYHEAD);
        graphics.setLineDashes(5, 4);
        graphics.strokeLine(AXIS_LEFT, thresholdY, AXIS_LEFT + axis.width(), thresholdY);
        graphics.setLineDashes();
        graphics.setFont(LABEL_FONT);
        graphics.setFill(Color.web("#f18e8e"));
        graphics.fillText(String.format(Locale.ROOT, "Threshold (%.2f)", trace.threshold()),
                AXIS_LEFT + 5, thresholdY - 5);

        graphics.save();
        graphics.beginPath();
        graphics.rect(AXIS_LEFT, top, axis.width(), bottom - top);
        graphics.clip();
        graphics.setStroke(BER_LINE);
        graphics.setFill(BER_LINE);
        graphics.setLineWidth(1.5);
        graphics.beginPath();
        List<BerTrace.Point> points = trace.points();
        BerTrace.Point previous = null;
        for (int index = 0; index < points.size(); index++) {
            BerTrace.Point point = points.get(index);
            if (point.timeMs() < axis.start() - trace.intervalMs()) {
                continue;
            }
            if (point.timeMs() > axis.start() + axis.span() + trace.intervalMs()) {
                break;
            }
            double x = axis.x(point.timeMs());
            double y = bottom - point.errorRate() * (bottom - top);
            if (previous != null && point.timeMs() - previous.timeMs() <= trace.intervalMs()) {
                graphics.lineTo(x, y);
            } else {
                graphics.moveTo(x, y);
                if (index == points.size() - 1 || points.get(index + 1).timeMs() - point.timeMs() > trace.intervalMs()) {
                    graphics.fillOval(x - 1.5, y - 1.5, 3, 3);
                }
            }
            previous = point;
        }
        graphics.stroke();
        graphics.restore();
    }

    private void drawPlaybackNote(GraphicsContext graphics, double width, double trackEnd, List<LaneDetection> entries) {
        if (playing == null) {
            return;
        }
        for (DetectionBlock block : hitAreas) {
            if (playing.equals(block.detection())) {
                String title = entries.stream().filter(entry -> entry.detection().equals(playing))
                        .map(LaneDetection::title).findFirst().orElse("Detection");
                double x = Math.min(block.bounds().getMinX(), width - 265);
                double y = block.bounds().getMaxY() + 25 < trackEnd
                        ? block.bounds().getMaxY() + 3 : block.bounds().getMinY() - 24;
                graphics.setFill(Color.web("#191919"));
                graphics.fillRoundRect(x, y, 257, 22, 4, 4);
                graphics.setStroke(GRID);
                graphics.strokeRoundRect(x, y, 257, 22, 4, 4);
                graphics.setFill(TEXT);
                graphics.setFont(LABEL_FONT);
                graphics.fillText("Now playing: " + title + "  " + axisTime(playing.startMs())
                        + "–" + axisTime(playing.endMs()), x + 8, y + 15, 241);
                return;
            }
        }
    }

    private LaneDetection laneDetection(Detection detection) {
        return references.apply(detection.itemId())
                .map(item -> new LaneDetection(detection, item.title(), laneIndex(item.type())))
                .orElseGet(() -> new LaneDetection(detection, "Item " + detection.itemId(), 3));
    }

    private static int laneIndex(ContentType type) {
        return switch (type) {
            case SONG -> 0;
            case ADVERT -> 1;
            case JINGLE -> 2;
        };
    }

    private Detection blockAt(double x, double y) {
        for (DetectionBlock area : hitAreas.reversed()) {
            if (area.bounds().contains(x, y)) {
                return area.detection();
            }
        }
        return null;
    }

    private static String axisTime(long millis) {
        String time = String.format(Locale.ROOT, "%02d:%02d", millis / 60_000, millis / 1_000 % 60);
        return millis % 1_000 == 0 ? time : time + String.format(Locale.ROOT, ".%03d", millis % 1_000);
    }

    private record Lane(String title, Color accent, Color fill) {}

    private record LaneDetection(Detection detection, String title, int lane) {}

    private record DetectionBlock(Rectangle2D bounds, Detection detection) {}

    private record TimeAxis(double start, double span, double width) {
        double x(double time) {
            return AXIS_LEFT + (time - start) / span * width;
        }

        boolean contains(double time) {
            return time >= start && time <= start + span;
        }
    }
}
