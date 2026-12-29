#!/usr/bin/env python3
"""Live Echelon EX-4s frame dump, read from the tablet's logcat over adb.

Read-only: sends nothing to the bike. The Echelon app must be running and
connected to the bike, because it is the app's own frame log being decoded.

Usage: ./echelon_live.py [adb-serial] [--all]    (--all also shows poll/ack frames)
"""
import re
import subprocess
import sys

LINE = re.compile(r"^\S+ (\S+) .*?(ADBle|BLEPeripheral)\s*: (SND|RCV\(Notify\)) ([0-9A-Fa-f]+)\s*$")


def describe(f):
    if len(f) < 4 or f[0] != 0xF0 or len(f) != f[2] + 4:
        return "malformed frame"
    if sum(f[:-1]) & 0xFF != f[-1]:
        return "BAD CHECKSUM"
    op, p = f[1], f[3:-1]
    if op == 0xE0:
        return "*** 0xE0 VERIFICATION FRAME ***"
    if op == 0xD1 and len(p) == 9:
        t = p[0] << 8 | p[1]
        return (f"cadence={p[6] << 8 | p[7]} rpm  elapsed={t // 60}:{t % 60:02d}  "
                f"revs={int.from_bytes(p[2:6], 'big')}  hr={p[8]}")
    if op in (0xD2, 0xD6) and len(p) == 1:
        return f"RESISTANCE={p[0]} (change event)"
    if op == 0xA5:
        return f"RESISTANCE={p[0]} (query reply)" if len(p) == 1 else "query resistance"
    if op == 0x8B and len(p) == 2:  # knob turned; which value is up/down is unconfirmed
        return f"KNOB TURN direction={p[0]} (byte2={p[1]})"
    if op == 0xD0 and len(p) == 1:
        return f"workout state={p[0]}"
    if op == 0xB0 and len(p) == 1:
        return {0: "workout stop", 1: "WORKOUT START"}.get(p[0], f"workout state {p[0]}")
    return {0xA0: "poll", 0xA1: "device info", 0xA3: "query resistance range", 0xA4: "query A4"}.get(op, "unknown opcode")


def main():
    args = [a for a in sys.argv[1:] if a != "--all"]
    show_all = "--all" in sys.argv
    device = ["-s", args[0]] if args else []  # adb picks the device itself when only one is connected
    cmd = ["adb", *device, "logcat", "-v", "threadtime", "-T", "1", "ADBle:I", "BLEPeripheral:I", "*:S"]
    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, text=True, errors="replace")
    try:
        for line in proc.stdout:
            m = LINE.match(line.rstrip())
            if not m or len(m[4]) % 2:
                continue
            f = bytes.fromhex(m[4])
            if len(f) > 1 and f[1] == 0xA0 and not show_all:
                continue
            arrow = "->" if m[3] == "SND" else "<-"
            op = f"{f[1]:02X}" if len(f) > 1 else "??"
            print(f"{m[1]} {arrow} op={op}  {f.hex(' '):<39} {describe(f)}", flush=True)
    except KeyboardInterrupt:
        pass
    finally:
        proc.terminate()


if __name__ == "__main__":
    main()
