"""Messages both ways: phone -> Windows toast, PC events -> notification center on the phone."""
from __future__ import annotations

import logging
import threading
import time
import uuid
from collections import deque
from typing import TYPE_CHECKING, Any

from fastapi import APIRouter, Body, Depends, Request

from ..api import ApiError, client_ip, device_dep, feature_dep
from ..config import resource_dir

if TYPE_CHECKING:
    from ..context import Context

log = logging.getLogger("landeck.notify")


class Toaster:
    def __init__(self, dry_run: bool):
        self.dry_run = dry_run
        self.sent: list[dict[str, Any]] = []

    def show(self, title: str, body: str, sound: bool = True) -> None:
        if self.dry_run:
            self.sent.append({"title": title, "body": body, "sound": sound})
            return
        threading.Thread(target=self._show, args=(title, body, sound), daemon=True).start()

    def _show(self, title: str, body: str, sound: bool) -> None:
        try:
            from winotify import Notification, audio

            icon = resource_dir() / "assets" / "icon.png"
            toast = Notification(app_id="LanDeck", title=title, msg=body,
                                 icon=str(icon) if icon.exists() else "")
            toast.set_audio(audio.Default if sound else audio.Silent, loop=False)
            toast.show()
        except Exception:
            log.exception("toast failed")


class NotificationCenter:
    def __init__(self, ctx: "Context"):
        self.ctx = ctx
        self.items: deque[dict[str, Any]] = deque(maxlen=100)
        self._lock = threading.Lock()

    def push(self, kind: str, title: str, body: str = "", level: str = "info", **data: Any) -> dict[str, Any]:
        item = {"id": uuid.uuid4().hex[:10], "ts": time.time(), "kind": kind, "level": level,
                "title": title, "body": body, **data}
        with self._lock:
            self.items.appendleft(item)
        self.ctx.hub.publish("notify", item)
        return item

    def list(self) -> list[dict[str, Any]]:
        with self._lock:
            return list(self.items)

    def clear(self) -> None:
        with self._lock:
            self.items.clear()


class DownloadWatcher:
    """Tells the phone when a download lands in Downloads.

    ReadDirectoryChangesW blocks until Windows has something to report, so this thread
    is asleep (zero CPU) until a file actually shows up.
    """

    PARTIAL = (".crdownload", ".part", ".partial", ".tmp", ".download", ".opdownload", ".!qb",
               ".aria2", ".bc!", ".!ut", ".xltd", ".td", ".dlpart")

    def __init__(self, ctx: "Context", folder: str):
        self.ctx = ctx
        self.folder = folder
        self._seen: dict[str, float] = {}

    def start(self) -> None:
        threading.Thread(target=self._run, name="downloads", daemon=True).start()

    def _run(self) -> None:
        try:
            import win32con
            import win32file
        except ImportError:
            return
        try:
            handle = win32file.CreateFile(
                self.folder, 0x0001,  # FILE_LIST_DIRECTORY
                win32con.FILE_SHARE_READ | win32con.FILE_SHARE_WRITE | win32con.FILE_SHARE_DELETE,
                None, win32con.OPEN_EXISTING, win32con.FILE_FLAG_BACKUP_SEMANTICS, None)
        except Exception:
            log.info("not watching %s", self.folder)
            return
        while True:
            try:
                changes = win32file.ReadDirectoryChangesW(handle, 64 * 1024, False,
                                                          win32con.FILE_NOTIFY_CHANGE_FILE_NAME, None, None)
            except Exception:
                log.debug("download watch stopped", exc_info=True)
                return
            for action, name in changes:
                if action in (1, 5):  # added, renamed-to
                    self._candidate(name)

    def _candidate(self, name: str) -> None:
        low = name.lower()
        if low.endswith(self.PARTIAL) or low.startswith(("~$", ".")) or "\\" in name:
            return
        threading.Timer(3.0, self._settle, args=(name, -1)).start()

    def _settle(self, name: str, last_size: int) -> None:
        import os

        path = os.path.join(self.folder, name)
        try:
            size = os.path.getsize(path)
        except OSError:
            return
        if size <= 0:
            return
        if size != last_size:
            # still being written (a torrent, a copy): look again shortly
            threading.Timer(2.0, self._settle, args=(name, size)).start()
            return
        now = time.time()
        if now - self._seen.get(low := name.lower(), 0) < 60:
            return
        self._seen = {k: v for k, v in self._seen.items() if now - v < 60}
        self._seen[low] = now
        if not (self.ctx.config.get("alert_downloads") and self.ctx.config.feature("notify")):
            return
        center = self.ctx.services.get("notify")
        if center:
            center.push("download", "Download finished", name, size=size,
                        file={"root": "downloads", "path": name})


def build(ctx: "Context") -> APIRouter:
    center = NotificationCenter(ctx)
    toaster = Toaster(ctx.dry_run)
    ctx.services["notify"] = center
    ctx.services["toaster"] = toaster

    if not ctx.dry_run:
        async def watch_downloads() -> None:
            from .files import KNOWN_FOLDERS, known_folder

            folder = known_folder(KNOWN_FOLDERS["downloads"][1])
            if folder:
                DownloadWatcher(ctx, folder).start()

        ctx.background.append(watch_downloads)
    r = APIRouter()
    gate = feature_dep(ctx, "notify")
    device = device_dep(ctx)

    @r.get("/notifications")
    async def list_items(dev: dict = Depends(device)):
        return {"items": center.list()}

    @r.delete("/notifications")
    async def clear(dev: dict = Depends(device)):
        center.clear()
        return {"ok": True}

    @r.post("/notify")
    async def send_to_pc(request: Request, body: dict[str, Any] = Body(...), dev: dict = Depends(gate)):
        title = str(body.get("title") or "").strip()[:120]
        text = str(body.get("body") or "").strip()[:1000]
        if not title and not text:
            raise ApiError(400, "empty", "Write something first.")
        toaster.show(title or f"Message from {dev['name']}", text, bool(body.get("sound", True)))
        ctx.audit("notify.toast", title, device=dev, ip=client_ip(request))
        return {"ok": True}

    return r
