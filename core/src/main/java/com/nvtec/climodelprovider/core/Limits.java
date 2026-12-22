package com.nvtec.climodelprovider.core;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognises what went wrong when Claude Code refuses to answer: a used-up subscription limit (with when it
 * resets, if Claude Code said), a sign-in problem, or anything else.
 */
public final class Limits {
    private Limits() {
    }

    /** When a limit resets: an exact moment when it could be read, and Claude Code's own words. */
    public record Reset(Instant at, String text) {
        /** "3:00 PM (America/Mexico_City), in 2 h 5 min" or Claude Code's words. */
        public String describe(ZoneId zone) {
            if (at != null) {
                ZonedDateTime z = at.atZone(zone);
                boolean today = z.toLocalDate().equals(LocalDate.now(zone));
                String when = z.format(DateTimeFormatter.ofPattern(today ? "h:mm a" : "MMM d, h:mm a", Locale.ENGLISH));
                return when + " (" + zone.getId() + "), " + in(Duration.between(Instant.now(), at));
            }
            return text;
        }

        private static String in(Duration d) {
            if (d.isNegative() || d.isZero()) {
                return "any moment now";
            }
            long h = d.toHours();
            long m = d.toMinutesPart();
            if (h >= 24) {
                return "in " + d.toDays() + " d " + d.toHoursPart() + " h";
            }
            return h > 0 ? "in " + h + " h " + m + " min" : "in " + Math.max(1, m) + " min";
        }
    }

    private static final Pattern LIMIT = Pattern.compile(
            "(?i)(usage limit|hit your limit|limit reached|limit exceeded|rate limit|out of (extra )?usage"
                    + "|weekly limit|session limit|hour limit|too many requests|overloaded)");
    private static final Pattern AUTH = Pattern.compile(
            "(?i)(invalid api key|not logged in|please run /login|claude auth login|oauth token (has )?expired"
                    + "|authentication|unauthori[sz]ed|invalid bearer|credentials|login has expired|time limit and cannot be renewed)");
    private static final Pattern EPOCH = Pattern.compile("\\|(\\d{10}|\\d{13})\\b");
    private static final Pattern RESETS = Pattern.compile(
            "(?i)resets?\\s+(?:at\\s+|on\\s+)?([^\\n|]+?)\\s*(?:\\(([A-Za-z_]+/[A-Za-z_/]+|UTC)\\))?\\s*(?:[.\\n]|$)");
    private static final Pattern CLOCK = Pattern.compile("(?i)^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?$");

    /** Builds the right failure from Claude Code's error text and HTTP status (when it gave one). */
    public static ClaudeCli.CliException classify(String message, Integer status, String text) {
        String all = (message == null ? "" : message) + "\n" + (text == null ? "" : text);
        boolean limit = (status != null && status == 429) || LIMIT.matcher(all).find();
        boolean auth = (status != null && (status == 401 || status == 403)) || AUTH.matcher(all).find();
        if (limit && !(auth && (status == null || status != 429))) {
            Reset reset = parseReset(all);
            return new ClaudeCli.CliException(limitMessage(reset), ClaudeCli.CliException.Kind.LIMIT, reset, null);
        }
        if (auth) {
            return new ClaudeCli.CliException("Claude Code isn't signed in or its sign-in expired: " + firstLine(message)
                    + ". On the gateway computer run `claude auth login` (or give the provider a token from "
                    + "`claude setup-token`).", ClaudeCli.CliException.Kind.AUTH, null, null);
        }
        return new ClaudeCli.CliException(message, ClaudeCli.CliException.Kind.ERROR, null, null);
    }

    /** The sentence people see when the subscription is used up. */
    public static String limitMessage(Reset reset) {
        String when = reset == null ? null : reset.describe(ZoneId.systemDefault());
        return "Your Claude subscription has reached its usage limit"
                + (when == null || when.isBlank() ? " (Claude Code didn't say when it resets)" : "; it resets " + when)
                + ". Catalyst can use Claude again after that.";
    }

    static Reset parseReset(String text) {
        if (text == null) {
            return null;
        }
        Matcher e = EPOCH.matcher(text);
        if (e.find()) {
            long v = Long.parseLong(e.group(1));
            return new Reset(e.group(1).length() == 13 ? Instant.ofEpochMilli(v) : Instant.ofEpochSecond(v), null);
        }
        Matcher r = RESETS.matcher(text);
        if (r.find()) {
            String when = r.group(1).trim();
            String zoneName = r.group(2);
            String words = when + (zoneName == null ? "" : " (" + zoneName + ")");
            ZoneId zone;
            try {
                zone = zoneName == null ? ZoneId.systemDefault() : ZoneId.of(zoneName);
            } catch (RuntimeException ex) {
                zone = ZoneId.systemDefault();
            }
            Matcher c = CLOCK.matcher(when);
            if (c.find()) {
                int hour = Integer.parseInt(c.group(1));
                int minute = c.group(2) == null ? 0 : Integer.parseInt(c.group(2));
                String ampm = c.group(3);
                if (ampm != null) {
                    hour = hour % 12 + (ampm.equalsIgnoreCase("pm") ? 12 : 0);
                }
                if (hour < 24 && minute < 60) {
                    ZonedDateTime now = ZonedDateTime.now(zone);
                    ZonedDateTime at = now.with(LocalTime.of(hour, minute)).withSecond(0).withNano(0);
                    if (!at.isAfter(now)) {
                        at = at.plusDays(1);
                    }
                    return new Reset(at.toInstant(), words);
                }
            }
            return new Reset(null, words);
        }
        return null;
    }

    private static String firstLine(String s) {
        return ClaudeCli.firstLine(s);
    }
}
