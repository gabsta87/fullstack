package com.serv.common;

import java.time.LocalDate;
import java.time.ZoneId;

/** Rules of the advertisers' presence calendar (a forecast of the days they expect to be in a city). */
public final class PresenceCalendar {

    private PresenceCalendar() {}

    /** The days are Swiss days, whatever the server's time zone. */
    public static final ZoneId TIME_ZONE = ZoneId.of("Europe/Zurich");

    /** How far ahead a stay may end. */
    public static final int HORIZON_DAYS = 365;

    /** Stays at most in one calendar. */
    public static final int PERIODS_MAX = 60;

    public static LocalDate today() {
        return LocalDate.now(TIME_ZONE);
    }
}
