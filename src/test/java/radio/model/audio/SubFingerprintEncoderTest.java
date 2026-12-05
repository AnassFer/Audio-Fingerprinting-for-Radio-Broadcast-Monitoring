package radio.model.audio;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import radio.model.domain.FingerprintFrame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SubFingerprintEncoderTest {
    @Test
    void encodesChangesInTheBandGaps() {
        double[] previous = Arrays.copyOf(new double[]{7, 5, 3, 2}, 33);
        double[] current = Arrays.copyOf(new double[]{13, 6, 6, 1}, 33);

        FingerprintFrame frame = SubFingerprintEncoder.encode(2, previous, current);

        assertEquals(2L, frame.frameIndex());
        assertEquals(0b0101, frame.bits());
        assertEquals(List.of(5.0, 2.0, 4.0, 1.0), frame.reliability().subList(0, 4));
    }

    @Test
    void leavesBitsClearWhenTheGapsStayTheSame() {
        double[] previous = new double[33];
        double[] current = new double[33];
        Arrays.fill(previous, 2.0);
        Arrays.fill(current, 5.0);

        FingerprintFrame frame = SubFingerprintEncoder.encode(1, previous, current);

        assertEquals(0, frame.bits());
        assertEquals(Collections.nCopies(32, 0.0), frame.reliability());
    }

    @Test
    void setsTheHighestBitForTheLastBandPair() {
        double[] previous = new double[33];
        double[] current = new double[33];
        previous[32] = 8;
        current[32] = 3;

        FingerprintFrame frame = SubFingerprintEncoder.encode(1, previous, current);

        assertEquals(Integer.MIN_VALUE, frame.bits());
        assertEquals(5.0, frame.reliability().get(31));
    }

    @Test
    void rejectsAFrameWithTheWrongNumberOfBands() {
        double[] previous = new double[33];
        double[] current = new double[32];

        assertThrows(IllegalArgumentException.class, () -> SubFingerprintEncoder.encode(1, previous, current));
    }
}
