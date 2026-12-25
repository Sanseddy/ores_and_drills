package dev.world.level.storage;

import java.util.List;
import java.util.Optional;

/**
 * Local draft attached to exactly one Create World screen. Empty order and inherited are distinct.
 */
public interface WorldPriorityDraft {
    Optional<List<String>> oresAndDrills$localPriorities();

    void oresAndDrills$setLocalPriorities(List<String> order);
}
