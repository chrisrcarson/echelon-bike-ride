#!/usr/bin/env python3
"""Direct Bluetooth probe for the Echelon EX-4s. No Echelon app or account.

Sends only: queries A4/A1/A3/A5, poll A0 every 2 s, and workout start (B0 01).
Never sends resistance commands. Stops if the bike asks for verification (E0).

Usage: .venv/bin/python echelon_ble.py [seconds] [--no-start] [--knob]
--knob prints prompts telling you when to turn the resistance knob.
"""
import asyncio
import sys
from datetime import datetime

from bleak import BleakClient, BleakScanner

from echelon_live import describe

WRITE = "0bf669f2-45f2-11e7-9598-0800200c9a66"
NOTIFY = ("0bf669f3-45f2-11e7-9598-0800200c9a66", "0bf669f4-45f2-11e7-9598-0800200c9a66")


def frame(op, *payload):
    b = bytes([0xF0, op, len(payload), *payload])
    return b + bytes([sum(b) & 0xFF])


def show(arrow, f):
    if len(f) > 1 and (f[1] == 0xA0 or f == frame(0xA5)):
        return
    op = f"{f[1]:02X}" if len(f) > 1 else "??"
    print(f"{datetime.now():%H:%M:%S.%f}"[:12], arrow, f"op={op}  {f.hex(' '):<39} {describe(f)}", flush=True)


async def main():
    nums = [a for a in sys.argv[1:] if a.isdigit()]
    seconds = int(nums[0]) if nums else 60
    print("Scanning for the bike (up to 15 s)...", flush=True)
    dev = await BleakScanner.find_device_by_filter(
        lambda d, ad: (ad.local_name or d.name or "").upper().startswith("ECH"), timeout=15)
    if not dev:
        sys.exit("Bike not found. Is it awake, near the Mac, and is the Echelon app stopped?")
    print("Found", dev.name, flush=True)
    stop = asyncio.Event()

    def received(_, data):
        f = bytes(data)
        show("<-", f)
        if len(f) > 1 and f[1] == 0xE0:
            print("Bike asked for verification: stopping without answering.", flush=True)
            stop.set()

    async with BleakClient(dev, disconnected_callback=lambda _: stop.set()) as c:
        print("Connected", flush=True)

        async def send(f, wait=0.4):
            if stop.is_set() or not c.is_connected:
                return
            show("->", f)
            await c.write_gatt_char(WRITE, f)
            await asyncio.sleep(wait)

        for u in NOTIFY:
            await c.start_notify(u, received)
        for f in (frame(0xA4), frame(0xA1), frame(0xA3), frame(0xA5)):
            await send(f)
        if "--no-start" not in sys.argv:
            await send(frame(0xB0, 1))
        loop = asyncio.get_running_loop()
        begin = loop.time()
        end, n = begin + seconds, 1
        prompts = [(5, "TURN THE KNOB UP 5 CLICKS NOW"), (20, "STOP. LEAVE THE KNOB ALONE"),
                   (28, "TURN THE KNOB DOWN 5 CLICKS NOW"), (43, "STOP. LEAVE THE KNOB ALONE")]
        prompts = prompts if "--knob" in sys.argv else []
        while loop.time() < end and not stop.is_set():
            while prompts and loop.time() - begin >= prompts[0][0]:
                print(f"\n======== {prompts.pop(0)[1]} ========\n", flush=True)
            await send(frame(0xA0, n), 0.2)
            await send(frame(0xA5), 0)
            n = n % 255 + 1
            try:
                await asyncio.wait_for(stop.wait(), 1.8)
            except asyncio.TimeoutError:
                pass
        print("Finished" if c.is_connected else "Bike disconnected", flush=True)


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
