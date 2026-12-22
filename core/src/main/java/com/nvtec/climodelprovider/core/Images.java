package com.nvtec.climodelprovider.core;

import java.util.Base64;
import java.util.List;
import java.util.Locale;

/** Checks and normalises pictures before they go to Claude. */
public final class Images {
    private Images() {
    }

    /** Claude's own limits: at most this many pictures per request, each at most 5 MB. */
    public static final int MAX_IMAGES = 20;
    public static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final List<String> TYPES = List.of("image/png", "image/jpeg", "image/gif", "image/webp");

    /** A picture from a {@code data:image/png;base64,...} link, or null when it isn't one. */
    public static Conversation.Image fromDataUrl(String url) {
        if (url == null || !url.regionMatches(true, 0, "data:", 0, 5)) {
            return null;
        }
        int comma = url.indexOf(',');
        if (comma < 0) {
            return null;
        }
        String meta = url.substring(5, comma).toLowerCase(Locale.ROOT);
        if (!meta.contains(";base64")) {
            return null;
        }
        String type = meta.substring(0, meta.indexOf(';'));
        return of(type, url.substring(comma + 1));
    }

    /** A picture from a type (may be blank: it's read from the bytes) and Base64 data. */
    public static Conversation.Image of(String mediaType, String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        String data = base64.replaceAll("\\s+", "");
        String type = normalise(mediaType);
        if (type == null) {
            type = sniff(data);
        }
        return new Conversation.Image(type, data);
    }

    private static String normalise(String t) {
        if (t == null || t.isBlank()) {
            return null;
        }
        String s = t.trim().toLowerCase(Locale.ROOT);
        return s.equals("image/jpg") ? "image/jpeg" : s;
    }

    /** The picture's type from its first bytes (PNG, JPEG, GIF, WebP). */
    static String sniff(String base64) {
        try {
            // 16 Base64 characters are exactly 12 bytes: enough for every signature below.
            byte[] b = Base64.getDecoder().decode(base64.length() >= 16 ? base64.substring(0, 16) : base64);
            if (b.length >= 4 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
                return "image/png";
            }
            if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8) {
                return "image/jpeg";
            }
            if (b.length >= 3 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') {
                return "image/gif";
            }
            if (b.length >= 12 && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
                return "image/webp";
            }
        } catch (RuntimeException ignored) {
            // not Base64: checked again below
        }
        return "application/octet-stream";
    }

    /** Refuses pictures Claude can't take, with a sentence saying why. */
    public static void check(List<Conversation.Image> images) throws ClaudeCli.CliException {
        if (images.size() > MAX_IMAGES) {
            throw rejected("Too many pictures: " + images.size() + " (Claude takes at most " + MAX_IMAGES + " per request)");
        }
        int n = 0;
        for (Conversation.Image img : images) {
            n++;
            if (!TYPES.contains(img.mediaType())) {
                throw rejected("Picture " + n + " is " + img.mediaType() + ": only PNG, JPEG, GIF and WebP are supported");
            }
            byte[] bytes;
            try {
                bytes = Base64.getDecoder().decode(img.base64());
            } catch (IllegalArgumentException e) {
                throw rejected("Picture " + n + " isn't valid Base64 data");
            }
            if (bytes.length > MAX_IMAGE_BYTES) {
                throw rejected("Picture " + n + " is " + (bytes.length / (1024 * 1024)) + " MB: Claude takes at most 5 MB per picture");
            }
        }
    }

    private static ClaudeCli.CliException rejected(String message) {
        return new ClaudeCli.CliException(message, ClaudeCli.CliException.Kind.REJECTED, null, null);
    }
}
