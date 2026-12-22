package com.nvtec.climodelprovider.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The Claude models a subscription offers through the command line, by their short names. */
public final class Models {
    private Models() {
    }

    public record Model(String id, String displayName, int contextTokens, int maxOutputTokens) {
    }

    /** Short names the command line always understands; each points at the newest model of that family. */
    public static final List<Model> CATALOG = List.of(
            new Model("sonnet", "Claude Sonnet (latest, via subscription)", 200_000, 64_000),
            new Model("opus", "Claude Opus (latest, via subscription)", 200_000, 64_000),
            new Model("haiku", "Claude Haiku (latest, via subscription)", 200_000, 64_000),
            new Model("fable", "Claude Fable (latest, via subscription)", 200_000, 64_000));

    /** Parses a comma-separated list ("sonnet, opus") into models; empty gives the whole catalog. */
    public static List<Model> parse(String list) {
        if (list == null || list.isBlank()) {
            return CATALOG;
        }
        List<Model> out = new ArrayList<>();
        for (String raw : list.split(",")) {
            String id = raw.trim();
            if (id.isEmpty()) {
                continue;
            }
            Model known = CATALOG.stream().filter(m -> m.id().equalsIgnoreCase(id)).findFirst().orElse(null);
            out.add(known != null ? known : new Model(id, id + " (via subscription)", 200_000, 64_000));
        }
        return out.isEmpty() ? CATALOG : out;
    }

    /** A model name from a client (an alias, a full claude-... name) as the command line takes it. */
    public static String toCli(String requested) {
        if (requested == null || requested.isBlank()) {
            return "sonnet";
        }
        String r = requested.trim();
        String lower = r.toLowerCase(Locale.ROOT);
        for (Model m : CATALOG) {
            if (m.id().equals(lower)) {
                return m.id();
            }
        }
        if (lower.startsWith("claude-")) {
            return r;
        }
        for (Model m : CATALOG) {
            if (lower.contains(m.id())) {
                return m.id();
            }
        }
        return r;
    }
}
