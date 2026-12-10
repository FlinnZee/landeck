from __future__ import annotations

import logging
import time
from collections.abc import Awaitable, Callable
from pathlib import Path
from typing import Any

from . import config as cfg
from .discovery import Advertiser, Beacon, lan_ips
from .hub import Conn, Hub
from .security import Audit, DeviceStore, LinkSigner, Pairing, RateLimiter
from .tls import CertManager

log = logging.getLogger("landeck")

WsHandler = Callable[[Conn, dict[str, Any]], Awaitable[None]]


class Context:
    """Everything the server and the feature modules share."""

    def __init__(self, home: Path | None = None, dry_run: bool | None = None, dev: bool = False,
                 confirm_device: Callable[[str, str | None], bool] | None = None,
                 discover: bool = True):
        self.home = home or cfg.data_dir()
        first_run = not self.home.exists()
        self.home.mkdir(parents=True, exist_ok=True)
        if first_run and home is None:
            cfg.lock_down(self.home)

        self.dry_run = cfg.dry_run() if dry_run is None else dry_run
        self.dev = dev
        self.version = cfg.VERSION
        self.hostname = cfg.hostname()
        self.started = time.time()
        self.config = cfg.Config(self.home)
        self.devices = DeviceStore(self.home / "devices.json")
        self.audit = Audit(self.home / "audit.jsonl")
        self.limiter = RateLimiter()
        self.pin_limiter = RateLimiter(max_failures=5, window=300, block_for=900)
        self.pairing = Pairing()
        self.signer = LinkSigner()
        self.hub = Hub()
        self.certs = CertManager(self.home / "certs", self.hostname)
        self.port = self.config.port
        self.ips: list[str] = lan_ips() if discover else []
        self.advertiser = Advertiser(self.config.name, self.port, self.version)
        self.beacon = Beacon(cfg.DISCOVERY_PORT, self.beacon_info)
        self._ca_fp: str | None = None
        self.ssl_context = None
        self.ws_handlers: dict[str, WsHandler] = {}
        self.disconnect_hooks: list[Callable[[Conn], Awaitable[None]]] = []
        self.subscribe_hooks: dict[str, Callable[[Conn], Awaitable[None]]] = {}
        self.services: dict[str, Any] = {}
        self.background: list[Callable[[], Awaitable[None]]] = []
        self.shutdown_hooks: list[Callable[[], None]] = []
        self.confirm_device = confirm_device or self._native_confirm
        self.request_restart: Callable[[], None] | None = None
        self.on_viewing_changed: Callable[[bool], None] | None = None
        # shows / hides the "type this code on your phone" box on the PC's screen
        self.on_pair_request: Callable[[str, str | None, str, str], None] | None = None
        self.on_pair_finished: Callable[[], None] | None = None

    # --- helpers used all over -------------------------------------------

    @staticmethod
    def _native_confirm(name: str, ip: str | None) -> bool:
        from .native import ask_yes_no

        return ask_yes_no(
            "LanDeck - new device",
            f"Allow \"{name}\" ({ip or 'unknown address'}) to control this PC?\n\n"
            "Only say Yes if you just scanned the pairing code yourself.",
        )

    def ws(self, msg_type: str) -> Callable[[WsHandler], WsHandler]:
        def deco(fn: WsHandler) -> WsHandler:
            self.ws_handlers[msg_type] = fn
            return fn
        return deco

    def trusted_hosts(self) -> set[str]:
        sans = self.certs.sans()
        hosts = {h.lower() for h in sans["names"] + sans["ips"]}
        hosts.update(self.ips)
        hosts.update({"localhost", "127.0.0.1", "landeck.local"})
        return hosts

    def origin_ok(self, origin: str | None) -> bool:
        if not origin:
            return True
        from urllib.parse import urlsplit

        from .security import is_lan

        try:
            parts = urlsplit(origin)
            port = parts.port or (443 if parts.scheme == "https" else 80)
        except ValueError:
            return False
        if parts.scheme != "https" or port != self.port:
            return False
        host = (parts.hostname or "").lower()
        # a known name/IP, or any private-LAN address on our port: the latter keeps a browser
        # tab that was opened on one IP working after the PC's IP changes.
        return host in self.trusted_hosts() or is_lan(host)

    @property
    def ca_fp(self) -> str:
        """SHA-256 of our CA certificate as plain hex. The phone app pins this CA at pairing."""
        if self._ca_fp is None:
            try:
                self._ca_fp = self.certs.ca_fingerprint().replace(":", "")
            except OSError:
                return ""
        return self._ca_fp

    @property
    def security_code(self) -> str:
        """Short, human-comparable form of the CA fingerprint, e.g. 4F2A-91C0."""
        fp = self.ca_fp[:8]
        return f"{fp[:4]}-{fp[4:]}" if fp else ""

    def beacon_info(self) -> dict[str, Any]:
        return {
            "app": "landeck",
            "proto": 2,
            "id": self.config.agent_id,
            "name": self.config.name,
            "host": self.hostname,
            "port": self.port,
            "version": self.version,
            "fp": self.ca_fp[:16],
            "ips": self.ips,
        }

    def discovery_extra(self) -> dict[str, str]:
        return {"id": self.config.agent_id, "fp": self.ca_fp[:16]}

    def server_info(self) -> dict[str, Any]:
        return {
            "id": self.config.agent_id,
            "fp": self.ca_fp[:16],
            "name": self.config.name,
            "hostname": self.hostname,
            "version": self.version,
            "port": self.port,
            "ips": self.ips,
            "dry_run": self.dry_run,
        }

    def refresh_network(self) -> bool:
        """Re-read LAN addresses, re-issue the cert and re-announce if they moved."""
        ips = lan_ips()
        if ips == self.ips and self.certs.cert_path.exists():
            return False
        old = self.ips
        self.ips = ips
        reissued = self.certs.ensure(ips)
        if reissued and self.ssl_context is not None:
            try:
                self.ssl_context.load_cert_chain(str(self.certs.cert_path), str(self.certs.key_path))
            except Exception:
                log.exception("could not reload certificate")
        if ips != old:
            log.info("LAN addresses changed: %s -> %s", old, ips)
            self.advertiser.extra = self.discovery_extra()
            self.advertiser.update(ips)
            self.beacon.announce()
            self.hub.publish("system.net", {"ips": ips})
        return True
