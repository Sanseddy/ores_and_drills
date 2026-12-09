package dev.world.geology;

import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/** Canonical ore selection shared by survey requests, saved jobs and archived reports. */
public final class OreFocus {
    private OreFocus() {}

    // Resource location IDs cannot contain commas. Older saves already store the single-ID form.
    public static Set<String> decode(String value) {
        return value.isEmpty()
                ? Set.of()
                : Arrays.stream(value.split(",", -1)).collect(Collectors.toUnmodifiableSet());
    }

    public static String encode(Collection<String> ores) {
        return ores.stream().distinct().sorted().collect(Collectors.joining(","));
    }
}
