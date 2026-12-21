package com.ayush.monitoring.server.web;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Number and time formats for the templates, as {@code ${@fmt.num(x)}}. Each shows "–" for a missing value.
 */
@Component("fmt")
public class Formats {

    private static final String NONE = "–";

    /** One decimal, as in "12.5". */
    public String num(Number value) {
        return num(value, 1);
    }

    public String num(Number value, int decimals) {
        if (value == null) {
            return NONE;
        }
        NumberFormat format = NumberFormat.getNumberInstance(LocaleContextHolder.getLocale());
        format.setGroupingUsed(false);
        format.setMinimumFractionDigits(decimals);
        format.setMaximumFractionDigits(decimals);
        return format.format(value);
    }

    /** As in "12.5%". */
    public String pct(Number value) {
        return value == null ? NONE : num(value) + "%";
    }

    /** As in "12.5 ms". */
    public String ms(Number value) {
        return value == null ? NONE : num(value) + " ms";
    }

    /** As in "3 Feb 2026". */
    public String date(LocalDateTime time) {
        return time(time, "d MMM yyyy");
    }

    /** As in "3 Feb 2026, 14:05". */
    public String minute(LocalDateTime time) {
        return time(time, "d MMM yyyy, HH:mm");
    }

    /** As in "3 Feb 2026, 14:05:09". */
    public String second(LocalDateTime time) {
        return time(time, "d MMM yyyy, HH:mm:ss");
    }

    public String time(LocalDateTime time, String pattern) {
        return time == null ? NONE : DateTimeFormatter.ofPattern(pattern, LocaleContextHolder.getLocale()).format(time);
    }
}
