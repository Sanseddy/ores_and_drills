package dev.config;

import java.util.LinkedHashSet;
import java.util.List;

/** Stable precedence and storage rules shared by world data, previews and generation. */
public final class ModPriorityOrder {
    private ModPriorityOrder() {}

    public static List<String> snapshot(
            List<? extends String> first, List<? extends String> fallback) {
        var result = new LinkedHashSet<String>();
        for (String id : first) add(result, id);
        for (String id : fallback) add(result, id);
        return List.copyOf(result);
    }

    private static void add(LinkedHashSet<String> result, String raw) {
        String id = raw.trim();
        if (!id.isEmpty()) result.add(id);
    }
}
