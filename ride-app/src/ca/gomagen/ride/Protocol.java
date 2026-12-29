package ca.gomagen.ride;

/** Echelon frame format: F0, opcode, payload length, payload, checksum (low byte of the sum). */
final class Protocol {
    static final int POLL = 0xA0, INFO = 0xA1, RANGE = 0xA3, WORKOUT = 0xB0;
    static final int WORKOUT_STATE = 0xD0, STATS = 0xD1, RESISTANCE = 0xD2, RESISTANCE_ALT = 0xD6, VERIFY = 0xE0;

    private Protocol() {}

    static byte[] frame(int op, int... payload) {
        byte[] f = new byte[payload.length + 4];
        f[0] = (byte) 0xF0;
        f[1] = (byte) op;
        f[2] = (byte) payload.length;
        for (int i = 0; i < payload.length; i++) f[i + 3] = (byte) payload[i];
        f[f.length - 1] = checksum(f);
        return f;
    }

    static boolean valid(byte[] f) {
        return f != null && f.length >= 4 && u(f, 0) == 0xF0 && f.length == u(f, 2) + 4
                && f[f.length - 1] == checksum(f);
    }

    static int u(byte[] f, int i) { return f[i] & 0xFF; }

    private static byte checksum(byte[] f) {
        int sum = 0;
        for (int i = 0; i < f.length - 1; i++) sum += f[i];
        return (byte) sum;
    }
}
