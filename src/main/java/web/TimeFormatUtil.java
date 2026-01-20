package web;

public final class TimeFormatUtil {

    private TimeFormatUtil() {}

    public static String formatElapsed(long nanos) {
        if (nanos < 1_000) {
            return nanos + " ns";
        }
        if (nanos < 1_000_000) {
            return String.format("%.3f µs", nanos / 1_000.0);
        }
        if (nanos < 1_000_000_000) {
            return String.format("%.3f ms", nanos / 1_000_000.0);
        }
        return String.format("%.3f s", nanos / 1_000_000_000.0);
    }
}
