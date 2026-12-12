package radio.model.monitoring;

import java.util.Set;
import radio.model.domain.FingerprintFrame;

public interface CandidateGenerator {
    Set<Integer> generate(FingerprintFrame frame);
}
