package dev.world.geology.exploration;

/** Stable IDs shared by the drill save and menu; never rely on enum ordinals. */
public enum ExplorationDrillDiagnostic {
    READY(0, "ready"),
    RUNNING(1, "running"),
    WAIT_ENERGY(2, "wait_energy"),
    WAIT_CHUNK(3, "wait_chunk"),
    STOPPED(4, "stopped"),
    MOVED(5, "moved"),
    DEPTH_LIMIT(6, "depth_limit"),
    UNBREAKABLE(7, "unbreakable"),
    UNKNOWN_END(8, "unknown_end");

    private final int id;
    private final String key;

    ExplorationDrillDiagnostic(int id, String key) {
        this.id = id;
        this.key = key;
    }

    public int id() {
        return id;
    }

    public String key() {
        return key;
    }

    public static ExplorationDrillDiagnostic byId(int id) {
        return switch (id) {
            case 0 -> READY;
            case 1 -> RUNNING;
            case 2 -> WAIT_ENERGY;
            case 3 -> WAIT_CHUNK;
            case 4 -> STOPPED;
            case 5 -> MOVED;
            case 6 -> DEPTH_LIMIT;
            case 7 -> UNBREAKABLE;
            default -> UNKNOWN_END;
        };
    }

    public boolean finished() {
        return this == STOPPED
                || this == MOVED
                || this == DEPTH_LIMIT
                || this == UNBREAKABLE
                || this == UNKNOWN_END;
    }
}
