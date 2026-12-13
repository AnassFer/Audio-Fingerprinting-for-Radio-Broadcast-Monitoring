package radio.persistence;

import java.util.List;
import radio.model.domain.Detection;
import radio.model.domain.Recording;

public interface BroadcastRepository {
    void saveRecording(Recording recording);
    void saveDetection(Detection detection);
    void saveScan(Recording recording, List<Detection> detections);
    List<Detection> findDetections(long recordingId);
    List<Recording> findAllRecordings();
}
