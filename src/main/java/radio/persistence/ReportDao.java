package radio.persistence;

import radio.model.domain.DailyPlayCount;
import radio.model.domain.MissedAdvert;
import radio.model.domain.OwnerAirtime;

import radio.model.domain.ScheduledAdvert;

import java.util.List;

public interface ReportDao {

    List<DailyPlayCount> findDailyPlayCounts();
    List<OwnerAirtime> findOwnerAirtime();
    void saveSchedule(List<ScheduledAdvert> schedule);
    List<MissedAdvert> findMissedAdverts();

}
