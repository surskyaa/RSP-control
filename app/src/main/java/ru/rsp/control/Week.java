package ru.rsp.control;
import java.time.*;

final class Week {
    // Low 11 bits store minutes since midnight, the next seven store Mon..Sun.
    static long next(int rule,ZonedDateTime now){
        if((rule>>>11)==0)return 0;
        for(int i=0;i<=14;i++){
            LocalDate date=now.toLocalDate().plusDays(i);
            if((rule & (1<<(10+date.getDayOfWeek().getValue())))==0)continue;
            LocalDateTime local=date.atStartOfDay().plusMinutes(rule&2047);
            ZonedDateTime time=local.atZone(now.getZone());
            if(time.isAfter(now)&&time.toLocalDateTime().equals(local))return time.toInstant().toEpochMilli();
        }
        return 0;
    }
}
