package radio.model.monitoring;

import java.util.Set;
import radio.model.domain.FingerprintFrame;

public class ExactCandidates implements CandidateGenerator {

    @Override
    public Set<Integer> generate(FingerprintFrame frame) {
        return Set.of(frame.bits());
    }
}
