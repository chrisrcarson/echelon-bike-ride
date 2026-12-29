package ca.gomagen.ride;

/** Ride totals built from the bike's frames. No Android code, so it can be tested on a computer. */
final class Ride {
    /** QZ's cadence-to-speed factor (km/h per rpm), as metres per pedal revolution. */
    static final double METRES_PER_REV = 0.37497622 * 1000 / 60;

    int cadence, resistance, maxResistance = 32, seconds, revs;
    double kilojoules;
    boolean active;
    /** False between sending the start command and the bike confirming it, so old totals are ignored. */
    private boolean confirmed;
    private int lastSeconds, lastRevs;

    void start() {
        seconds = revs = lastSeconds = lastRevs = cadence = 0;
        kilojoules = 0;
        active = true;
        confirmed = false;
    }

    void confirmStart() { confirmed = true; }

    boolean isConfirmed() { return confirmed; }

    /** After a reconnect the bike must confirm the start again; totals are kept. */
    void awaitConfirm() { confirmed = false; }

    void end() {
        active = false;
        cadence = 0;
    }

    void onFrame(byte[] f) {
        if (!Protocol.valid(f)) return;
        int op = Protocol.u(f, 1), len = Protocol.u(f, 2);
        if ((op == Protocol.RESISTANCE || op == Protocol.RESISTANCE_ALT) && len == 1) {
            resistance = Protocol.u(f, 3);
        } else if (op == Protocol.RANGE && len >= 1 && Protocol.u(f, 3) > 0) {
            maxResistance = Protocol.u(f, 3);
        } else if (op == Protocol.WORKOUT_STATE && len == 1 && Protocol.u(f, 3) == 1) {
            confirmed = true;
        } else if (op == Protocol.STATS && len == 9 && active && confirmed) {
            int s = Protocol.u(f, 3) << 8 | Protocol.u(f, 4);
            int r = Protocol.u(f, 5) << 24 | Protocol.u(f, 6) << 16 | Protocol.u(f, 7) << 8 | Protocol.u(f, 8);
            cadence = Protocol.u(f, 9) << 8 | Protocol.u(f, 10);
            // The bike's counters restart from zero after a reconnect; keep adding to the same ride.
            int ds = s >= lastSeconds ? s - lastSeconds : s;
            seconds += ds;
            revs += r >= lastRevs ? r - lastRevs : r;
            lastSeconds = s;
            lastRevs = r;
            kilojoules += watts() * Math.min(ds, 5) / 1000.0;
        }
    }

    double watts() { return Power.watts(resistance, cadence); }
    double speedKmh() { return cadence * METRES_PER_REV * 60 / 1000; }
    double distanceKm() { return revs * METRES_PER_REV / 1000; }
    /** Usual cycling rule of thumb: 1 kJ at the pedals is about 1 kcal burned. */
    double calories() { return kilojoules; }
}
