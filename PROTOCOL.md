# Echelon EX-4s Bluetooth messages

Observed on one EX-4s. The bike advertises a name starting with `ECH`.

| Characteristic | Use |
|---|---|
| `0bf669f2-45f2-11e7-9598-0800200c9a66` | Write to the bike |
| `0bf669f3-…`, `0bf669f4-…` (same suffix) | Notifications from the bike |

## Frame

`F0`, opcode, payload length, payload, checksum. The checksum is the low byte of the sum of all earlier bytes.
Leave about 300 ms between writes: the bike drops frames sent back to back.

## To the bike

| Frame | Meaning |
|---|---|
| `F0 A0 01 nn cs` | Poll, every 2 s; `nn` counts 1 to 255. The bike echoes it |
| `F0 A1 00 91` | Device information |
| `F0 A3 00 93` | Resistance range |
| `F0 B0 01 01 A2` | Start workout |
| `F0 B0 01 00 A1` | Stop workout |

**Do not send `F0 72 01 01 64`.** The only place the Echelon app's serial and USB code was seen sending it is the
firmware update routine.

## From the bike

| Opcode | Payload |
|---|---|
| `A3` | Maximum resistance (32), then a second value (1) |
| `D0` | Workout state; 1 = started |
| `D1` | About once a second: elapsed seconds (2 bytes), pedal turns (4), cadence in rpm (2), heart rate (1). All zero until a workout is started |
| `D2` | Resistance level, sent at the start and after each change |
| `8B` | Knob turned: first byte 1 = up, 2 = down. The new level follows in `D2` |
| `E0` | Verification request. Never seen on this bike |

Multi-byte numbers are big-endian.
