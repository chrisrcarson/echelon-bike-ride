package ca.gomagen.ride;

import java.nio.file.*;
import java.util.regex.*;

/** Replays frames captured from the real bike. Arguments: ble-log.txt ble-knob.txt */
public class RideTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }

    static byte[] hex(String s) {
        String[] p = s.trim().split(" ");
        byte[] b = new byte[p.length];
        for (int i = 0; i < p.length; i++) b[i] = (byte) Integer.parseInt(p[i], 16);
        return b;
    }

    static Ride replay(String file, StringBuilder levels, int[] peak) throws Exception {
        Ride r = new Ride();
        r.start();
        Matcher m = Pattern.compile("<- op=(..)  ((?:[0-9a-f]{2} )+)").matcher(new String(Files.readAllBytes(Paths.get(file))));
        while (m.find()) {
            r.onFrame(hex(m.group(2)));
            if (m.group(1).equals("D2")) levels.append(r.resistance).append(' ');
            peak[0] = Math.max(peak[0], r.cadence);
        }
        return r;
    }

    public static void main(String[] a) throws Exception {
        check(java.util.Arrays.equals(Protocol.frame(0xB0, 1), hex("f0 b0 01 01 a2")), "start frame matches QZ");
        check(java.util.Arrays.equals(Protocol.frame(0xA1), hex("f0 a1 00 91")), "info frame matches the app");
        check(!Protocol.valid(hex("f0 d2 01 11 00")), "bad checksum rejected");
        StringBuilder l1 = new StringBuilder(), l2 = new StringBuilder();
        int[] peak = {0};
        Ride one = replay(a[0], l1, peak);
        check(one.seconds == 59 && one.revs == 18 && peak[0] == 49, "ride 1: 59 s, 18 turns, peak 49 rpm");
        Ride two = replay(a[1], l2, new int[1]);
        check(l2.toString().equals("1 2 3 2 1 ") && two.maxResistance == 32, "ride 2: resistance " + l2 + "max 32");
        two.onFrame(Protocol.frame(0xD1, 0, 3, 0, 0, 0, 2, 0, 60, 0));
        check(two.seconds == 28 && two.revs == 11, "totals carry on after the bike's counters restart");
        Ride stale = new Ride();
        stale.start();
        stale.onFrame(Protocol.frame(0xD1, 9, 9, 0, 0, 9, 9, 0, 60, 0));
        check(stale.seconds == 0, "old totals ignored until the start is confirmed");
        check(Power.watts(20, 0) == 0 && Power.watts(20, 80) == 135.6 && Power.watts(99, 120) == 750, "power table");
        System.out.printf("ride 1: %.3f km, %.2f kcal%n", one.distanceKm(), one.calories());
    }
}
