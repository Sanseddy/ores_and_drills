package dev.world.geology.exploration;

/** Shared strike clock and authored contact plane; does not change scanning or collision. */
public final class PrecisionSeismicStroke {
    public static final int PERIOD = 12;
    public static final int CONTACT = 4;
    public static final double REST_SOLE = 6.0D / 16.0D;

    private PrecisionSeismicStroke() {}

    public static double fraction(double phase) {
        return phase < CONTACT
                ? ease((phase - 1.0D) / (CONTACT - 1.0D))
                : 1.0D - ease((phase - CONTACT - 1.0D) / 6.0D);
    }

    /** A short, upward-only bounce after the sole first reaches the surface. */
    public static double recoil(double phase) {
        double after = phase - CONTACT - 0.4D;
        if (!(after > 0.0D && after < 3.0D)) {
            return 0.0D;
        }
        double envelope = 1.0D - after / 3.0D;
        return 0.067D * Math.abs(Math.sin(Math.PI * after)) * envelope * envelope;
    }

    public static double ease(double t) {
        double s = Math.clamp(t, 0.0D, 1.0D);
        return s * s * (3.0D - 2.0D * s);
    }

    public static double travelTo(double supportY) {
        return REST_SOLE - Math.clamp(supportY, -0.5D, 0.0D);
    }
}
