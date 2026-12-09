package dev.client.geology;

import dev.network.SeismicSurveyListPayload;
import dev.network.SeismicSurveyMapPayload;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

/**
 * What the server last sent for the open station screen. Only one station screen is open at a time,
 * so the latest payload of each kind is all that is kept; a revision counter tells the screen when
 * to rebuild its view.
 */
public final class SeismicClientData {
    @Nullable private static SeismicSurveyListPayload list;
    @Nullable private static SeismicSurveyMapPayload map;
    private static int revision;
    private static final int MAX_STATION_FILTERS = 128;
    private static final Map<ClientLevel, Map<BlockPos, Set<String>>> filters = new WeakHashMap<>();

    static Set<String> oreFilter(@Nullable ClientLevel level, BlockPos station) {
        Map<BlockPos, Set<String>> world = filters.get(level);
        return world == null ? Set.of() : world.getOrDefault(station, Set.of());
    }

    static void setOreFilter(@Nullable ClientLevel level, BlockPos station, Set<String> ores) {
        if (level == null) return;
        Map<BlockPos, Set<String>> world = filters.get(level);
        if (ores.isEmpty()) {
            if (world != null) world.remove(station);
            return;
        }
        if (world == null) {
            world =
                    new LinkedHashMap<>(16, 0.75F, true) {
                        @Override
                        protected boolean removeEldestEntry(
                                Map.Entry<BlockPos, Set<String>> oldest) {
                            return size() > MAX_STATION_FILTERS;
                        }
                    };
            filters.put(level, world);
        }
        world.put(station.immutable(), Set.copyOf(ores));
    }

    private SeismicClientData() {}

    public static void acceptList(SeismicSurveyListPayload payload) {
        list = payload;
        revision++;
    }

    public static void acceptMap(SeismicSurveyMapPayload payload) {
        map = payload;
        revision++;
    }

    @Nullable
    public static SeismicSurveyListPayload list(BlockPos station) {
        return list != null && list.station().equals(station) ? list : null;
    }

    @Nullable
    public static SeismicSurveyMapPayload map(BlockPos station) {
        return map != null && map.station().equals(station) ? map : null;
    }

    public static int revision() {
        return revision;
    }

    /**
     * Forgets only streamed data when the screen closes so another station never shows stale data.
     */
    public static void clear() {
        list = null;
        map = null;
        revision++;
    }
}
