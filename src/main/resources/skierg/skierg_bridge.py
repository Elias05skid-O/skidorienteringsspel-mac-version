"""Skickar farten från en Concept2 SkiErg (PM5-mätaren, via Bluetooth) till spelet.

Spelet startar det här programmet själv när du trycker på "Anslut SkiErg". Det
går också att köra för hand:

    pip install bleak
    python3 skierg_bridge.py                 # letar upp en PM5 och skickar farten
    python3 skierg_bridge.py scan            # listar PM5-mätare i närheten
    python3 skierg_bridge.py connect <id>    # ansluter till en viss mätare
    python3 skierg_bridge.py --demo          # utan SkiErg: skickar påhittad fart

Spelet lyssnar på UDP-port 47321 på den här datorn och vill ha meddelanden som
"speed=4.21 spm=38": farten i meter per sekund och tempot i drag per minut.

Med "scan" och "connect" skriver programmet en rad för varje händelse, som
spelet läser:

    FOUND <id>\t<namn>\t<signal>    en mätare hittades
    DONE                            sökningen är klar
    STATUS connecting|connected <namn>|disconnected|notfound
    DATA <m/s> <drag/min>           en mätning
    ERROR <text>                    något gick fel

Programmet avslutas när spelet stängs (när standard in tar slut).
"""

import argparse
import asyncio
import math
import os
import socket
import sys
import threading
import time

GAME = ("127.0.0.1", 47321)

# Concept2 PM5: "rowing"-tjänsten och dess "additional status"-värde, som innehåller fart och tempo.
# Samma tjänst används av SkiErg, RowErg och BikeErg.
C2_SERVICES = ("ce060000-43e5-11e4-916c-0800200c9a66", "ce060030-43e5-11e4-916c-0800200c9a66")
ADDITIONAL_STATUS = "ce060032-43e5-11e4-916c-0800200c9a66"
RECONNECT_SECONDS = 3


def out(line):
    try:
        print(line, flush=True)
    except (BrokenPipeError, OSError):
        # The game has closed: stop quietly.
        os._exit(0)


def send(sock, speed, spm):
    sock.sendto(f"speed={speed:.3f} spm={spm:.0f}".encode(), GAME)


def parse_additional_status(data):
    """Byte 3-4: fart i 0,001 m/s (minst signifikanta byten först), byte 5: tempo i drag/min."""
    speed = (data[3] | data[4] << 8) / 1000.0
    spm = data[5]
    return speed, spm


def is_pm5(name, service_uuids):
    return (name or "").startswith("PM5") or any(u.lower() in C2_SERVICES for u in service_uuids or [])


def quit_when_game_closes():
    """Spelet håller standard in öppen; när den tar slut har spelet stängts."""
    def watch():
        for _ in sys.stdin:
            pass
        os._exit(0)
    threading.Thread(target=watch, daemon=True).start()


class Reporter:
    """Skickar farten till spelet, och skriver den till spelet högst fyra gånger i sekunden."""

    def __init__(self, sock):
        self.sock = sock
        self.last = 0.0

    def __call__(self, speed, spm):
        send(self.sock, speed, spm)
        now = time.time()
        if now - self.last >= 0.25:
            self.last = now
            out(f"DATA {speed:.3f} {spm:.0f}")


# ------------------------------------------------------------------ Bluetooth

async def scan(seconds):
    from bleak import BleakScanner
    seen = set()

    def found(device, adv):
        name = adv.local_name or device.name or ""
        if device.address in seen or not is_pm5(name, adv.service_uuids):
            return
        seen.add(device.address)
        out(f"FOUND {device.address}\t{name or 'PM5'}\t{adv.rssi}")

    scanner = BleakScanner(detection_callback=found)
    await scanner.start()
    await asyncio.sleep(seconds)
    await scanner.stop()
    out("DONE")


async def connect(address, sock):
    from bleak import BleakClient, BleakScanner
    report = Reporter(sock)
    while True:
        out("STATUS connecting")
        try:
            device = await BleakScanner.find_device_by_address(address, timeout=15.0)
            if device is None:
                out("STATUS notfound")
            else:
                async with BleakClient(device) as client:
                    out(f"STATUS connected {device.name or 'PM5'}")

                    def on_status(_, data):
                        report(*parse_additional_status(data))

                    await client.start_notify(ADDITIONAL_STATUS, on_status)
                    while client.is_connected:
                        await asyncio.sleep(0.5)
                out("STATUS disconnected")
        except Exception as e:  # noqa: BLE001 - every problem is shown to the player
            out(f"ERROR {type(e).__name__}: {e}")
        await asyncio.sleep(RECONNECT_SECONDS)


async def run_pm5(sock):
    """Utan kommando: letar upp den första PM5:an och skickar farten (för att köra för hand)."""
    from bleak import BleakScanner
    print("Letar efter en PM5 (slå på SkiErgens mätare) ...")
    device = await BleakScanner.find_device_by_filter(
        lambda d, ad: is_pm5(ad.local_name or d.name, ad.service_uuids), timeout=30.0)
    if device is None:
        print("Hittade ingen PM5. Är mätaren på och inte redan ansluten till en annan app (ErgData)?")
        return
    print(f"Hittade {device.name}.")
    await connect(device.address, sock)


# ------------------------------------------------------------------ demo, utan SkiErg

async def demo_scan(seconds):
    await asyncio.sleep(min(1.0, seconds))
    out("FOUND DEMO-1\tPM5 430000001 Ski (demo)\t-55")
    await asyncio.sleep(min(1.0, seconds))
    out("FOUND DEMO-2\tPM5 430000002 Row (demo)\t-80")
    out("DONE")


async def demo_connect(sock):
    report = Reporter(sock)
    out("STATUS connecting")
    await asyncio.sleep(1.0)
    out("STATUS connected PM5 430000001 Ski (demo)")
    start = time.time()
    while True:
        t = time.time() - start
        report(3.4 + 0.8 * math.sin(t / 5), 36 + 6 * math.sin(t / 5))
        await asyncio.sleep(0.25)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", nargs="?", choices=["scan", "connect"], help="scan eller connect")
    parser.add_argument("address", nargs="?", help="mätarens id, för connect")
    parser.add_argument("--seconds", type=float, default=8.0, help="hur länge scan letar")
    parser.add_argument("--demo", action="store_true", help="påhittad SkiErg, för att prova spelet")
    args = parser.parse_args()
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    if args.command:
        quit_when_game_closes()
    try:
        if args.command == "scan":
            asyncio.run(demo_scan(args.seconds) if args.demo else scan(args.seconds))
        elif args.command == "connect":
            if not args.address:
                parser.error("connect behöver mätarens id")
            asyncio.run(demo_connect(sock) if args.demo else connect(args.address, sock))
        else:
            asyncio.run(demo_connect(sock) if args.demo else run_pm5(sock))
    except KeyboardInterrupt:
        print()
    except Exception as e:  # noqa: BLE001
        out(f"ERROR {type(e).__name__}: {e}")
        sys.exit(1)


if __name__ == "__main__":
    main()
