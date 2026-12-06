"""Android TV Remote protocol v2 bridge (no ADB / no Developer Options)."""
from __future__ import annotations

import asyncio
import concurrent.futures
import json
import os
import threading
from pathlib import Path

from androidtvremote2 import AndroidTVRemote, CannotConnect, ConnectionClosed, InvalidAuth
from zeroconf import ServiceStateChange
from zeroconf.asyncio import AsyncServiceBrowser, AsyncServiceInfo, AsyncZeroconf

BASE = Path(__file__).resolve().parent
CERT = str(BASE / "king_tv_remote_cert.pem")
KEY = str(BASE / "king_tv_remote_key.pem")
STATE = BASE / "king_tv_remote.json"
SERVICE = "_androidtvremote2._tcp.local."
KEY_MAP = {
    "UP": "DPAD_UP", "DOWN": "DPAD_DOWN", "LEFT": "DPAD_LEFT",
    "RIGHT": "DPAD_RIGHT", "OK": "DPAD_CENTER", "BACK": "BACK",
    "HOME": "HOME", "MENU": "MENU", "VOLUME_UP": "VOLUME_UP",
    "VOLUME_DOWN": "VOLUME_DOWN", "MUTE": "MUTE",
    "PLAY_PAUSE": "MEDIA_PLAY_PAUSE", "POWER": "POWER",
}

_loop = asyncio.new_event_loop()
_ready = threading.Event()
_remote: AndroidTVRemote | None = None
_pending_remote: AndroidTVRemote | None = None
_host = ""


def _run_loop() -> None:
    asyncio.set_event_loop(_loop)
    _ready.set()
    _loop.run_forever()


threading.Thread(target=_run_loop, name="KING-TV-Remote", daemon=True).start()
_ready.wait(5)


def call(coro, timeout: float = 30):
    future = asyncio.run_coroutine_threadsafe(coro, _loop)
    return future.result(timeout=timeout)


async def discover(timeout: float = 4.0) -> list[dict]:
    found: dict[str, dict] = {}
    zc = AsyncZeroconf()

    async def read_service(name: str) -> None:
        info = AsyncServiceInfo(SERVICE, name)
        try:
            if await info.async_request(zc.zeroconf, 2500):
                for address in info.parsed_scoped_addresses():
                    found[address] = {
                        "host": address,
                        "name": name.removesuffix("." + SERVICE),
                        "service": "Android TV Remote Service (no debugging)",
                        "endpoint": address + ":6466",
                    }
        except Exception:
            pass

    def changed(zeroconf, service_type, name, state_change):
        if state_change is ServiceStateChange.Added:
            asyncio.create_task(read_service(name))

    browser = AsyncServiceBrowser(zc.zeroconf, [SERVICE], handlers=[changed])
    try:
        await asyncio.sleep(timeout)
    finally:
        await browser.async_cancel()
        await zc.async_close()
    return list(found.values())


def _new_remote(host: str) -> AndroidTVRemote:
    return AndroidTVRemote("KING Remote", CERT, KEY, host, enable_ime=False)


async def start_pairing(host: str) -> dict:
    global _pending_remote
    remote = _new_remote(host)
    await remote.async_generate_cert_if_missing()
    await remote.async_start_pairing()
    _pending_remote = remote
    return {"ok": True, "host": host, "pairing_started": True}


async def pair(host: str, code: str) -> dict:
    global _remote, _host, _pending_remote
    if not code.isdigit() or len(code) < 4 or len(code) > 12:
        raise ValueError("TV par dikhaya gaya numeric pairing PIN enter karein.")
    remote = _pending_remote if _pending_remote and _pending_remote.host == host else _new_remote(host)
    if remote is not _pending_remote:
        await remote.async_generate_cert_if_missing()
        await remote.async_start_pairing()
    await remote.async_finish_pairing(code)
    await remote.async_connect()
    remote.keep_reconnecting()
    _remote, _host, _pending_remote = remote, host, None
    STATE.write_text(json.dumps({"host": host}), encoding="utf-8")
    return {"ok": True, "host": host, "mode": "android-tv-remote-v2"}

async def connect(host: str) -> dict:
    global _remote, _host
    remote = _new_remote(host)
    created = await remote.async_generate_cert_if_missing()
    if created:
        raise ValueError("First-time pairing required. TV par Android TV Remote pairing PIN kholein.")
    try:
        await remote.async_connect()
    except InvalidAuth as exc:
        raise ValueError("TV pairing dobara chahiye. TV par remote pairing PIN kholein.") from exc
    remote.keep_reconnecting()
    _remote, _host = remote, host
    STATE.write_text(json.dumps({"host": host}), encoding="utf-8")
    return {"ok": True, "host": host, "mode": "android-tv-remote-v2"}


def send_key(key: str) -> dict:
    if _remote is None:
        raise RuntimeError("TV abhi connect nahi hai.")
    mapped = KEY_MAP.get(key.upper())
    if not mapped:
        raise ValueError("Unsupported TV key.")
    _remote.send_key_command(mapped)
    return {"ok": True, "key": mapped}


def saved_host() -> str:
    try:
        return str(json.loads(STATE.read_text(encoding="utf-8")).get("host", ""))
    except Exception:
        return ""
