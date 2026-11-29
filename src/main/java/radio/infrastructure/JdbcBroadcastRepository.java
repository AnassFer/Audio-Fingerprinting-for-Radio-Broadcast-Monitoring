package radio.infrastructure;

import java.util.List;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.persistence.BroadcastRepository;

public class JdbcBroadcastRepository implements BroadcastRepository {
    @Override
    public void saveRecording(Recording recording) {
        throw new UnsupportedOperationException("JdbcBroadcastRepository is awaiting implementation");
    }

    @Override
    public void saveDetection(Detection detection) {
        throw new UnsupportedOperationException("JdbcBroadcastRepository is awaiting implementation");
    }

    @Override
    public List<Detection> findDetections(long recordingId) {
        throw new UnsupportedOperationException("JdbcBroadcastRepository is awaiting implementation");
    }
}
