package radio.model.audio;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HannWindowTest {
    private static final double TOLERANCE = 0.000001;

    @Test
    void multipliesTheSamplesByTheWindowWeights() {
        double[] frame = {1, 2, 3, 4, 5};
        HannWindow window = new HannWindow(frame.length);

        window.apply(frame);

        assertArrayEquals(new double[]{0, 1, 3, 2, 0}, frame, TOLERANCE);
    }

    @Test
    void tapersBothEndsOfA1024SampleFrame() {
        double[] frame = new double[1_024];
        Arrays.fill(frame, 1.0);
        HannWindow window = new HannWindow(frame.length);

        window.apply(frame);

        assertEquals(0.0, frame[0], TOLERANCE);
        assertEquals(0.0, frame[1_023], TOLERANCE);
        assertEquals(frame[128], frame[895], TOLERANCE);
    }

    @Test
    void keepsASingleSample() {
        double[] frame = {0.75};
        HannWindow window = new HannWindow(frame.length);

        window.apply(frame);

        assertEquals(0.75, frame[0]);
    }

    @Test
    void rejectsAnEmptyWindow() {
        assertThrows(IllegalArgumentException.class, () -> new HannWindow(0));
    }

    @Test
    void rejectsAFrameWithTheWrongLength() {
        HannWindow window = new HannWindow(5);
        double[] frame = new double[4];

        assertThrows(IllegalArgumentException.class, () -> window.apply(frame));
    }
}
