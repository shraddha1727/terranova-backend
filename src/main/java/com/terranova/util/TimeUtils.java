package com.terranova.util;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Date;

/** Conversions between server-local LocalDateTime and the UTC instants MongoDB stores. */
public final class TimeUtils {

    private TimeUtils() {
    }

    public static Date toDate(LocalDateTime ldt) {
        return Date.from(ldt.atZone(ZoneId.systemDefault()).toInstant());
    }

    /** Current server UTC offset in MongoDB "+05:30" form, used for $dateToString grouping by local day. */
    public static String mongoOffset() {
        ZoneOffset offset = ZoneId.systemDefault().getRules().getOffset(Instant.now());
        return offset.getTotalSeconds() == 0 ? "+00:00" : offset.getId();
    }
}
