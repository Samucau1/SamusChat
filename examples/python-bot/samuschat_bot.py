"""Small SamusChat bot client, Python 3.10+, standard library only.

Bot code runs outside SamusChat. Grant read/send access explicitly when installing.
The API uses bounded HTTP polling (not Discord's Gateway or slash commands).
Keep the token in SAMUSCHAT_BOT_TOKEN; never put it in source control.
"""
from __future__ import annotations

import json
import os
import time
from pathlib import Path
from typing import Callable
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener


class BotAPIError(Exception):
    def __init__(self, status: int, retry_after: int = 0):
        super().__init__(f"SamusChat API returned HTTP {status}")
        self.status = status
        self.retry_after = retry_after


class NoRedirects(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None  # Never forward the bot credential to another endpoint.


class SamusBot:
    def __init__(self, base_url: str, token: str):
        url = urlsplit(base_url)
        local_http = url.scheme == "http" and url.hostname in {"127.0.0.1", "localhost", "::1"}
        if not (url.scheme == "https" or local_http) or not url.netloc or url.username or url.password or url.query or url.fragment or url.path not in {"", "/"}:
            raise ValueError("Use an HTTPS origin, or localhost HTTP for testing")
        if not token.startswith("scb_") or len(token) != 47 or not all(c.isascii() and (c.isalnum() or c in "_-") for c in token):
            raise ValueError("Invalid bot token format")
        self.base_url = base_url.rstrip("/")
        self._token = token
        self._http = build_opener(NoRedirects())

    def _request(self, path: str, payload: dict | None = None):
        body = json.dumps(payload).encode("utf-8") if payload is not None else None
        req = Request(self.base_url + "/api/bot-api/" + path, data=body,
                      headers={"Authorization": "Bot " + self._token, "Content-Type": "application/json"})
        try:
            with self._http.open(req, timeout=20) as response:
                return json.load(response)["data"]
        except HTTPError as error:
            retry = error.headers.get("Retry-After", "0")
            raise BotAPIError(error.code, min(3600, int(retry)) if retry.isdigit() else 60) from None

    def channels(self) -> list[dict]:
        return self._request("channels")

    def messages(self, channel_id: int, after_id: int = 0) -> list[dict]:
        return self._request(f"channels/{int(channel_id)}/messages?afterId={int(after_id)}")

    def send(self, channel_id: int, content: str) -> dict:
        return self._request(f"channels/{int(channel_id)}/messages", {"content": content})

    def run(self, channel_id: int, on_message: Callable[[dict], None], cursor_file: Path, interval: float = 5):
        """Poll one channel, persist its cursor, and ignore bot messages to avoid loops.

        A new cursor skips existing history. Delivery is at least once: callbacks
        should tolerate replay if the process exits after sending but before saving.
        Use a separate cursor file per bot, environment and channel.
        """
        channel_id = int(channel_id)
        if channel_id < 1 or interval < 2:
            raise ValueError("Use a positive channel ID and a polling interval >= 2 seconds")
        identity = {"origin": self.base_url, "channel": channel_id}
        cursor = None
        if cursor_file.exists():
            saved = json.loads(cursor_file.read_text(encoding="utf-8"))
            if saved.get("origin") != self.base_url or saved.get("channel") != channel_id:
                raise ValueError("Cursor belongs to a different origin or channel")
            cursor = int(saved["afterId"])
            if cursor < 0:
                raise ValueError("Invalid cursor")

        def save(value: int):
            temporary = cursor_file.with_suffix(cursor_file.suffix + ".tmp")
            temporary.write_text(json.dumps({**identity, "afterId": value}), encoding="utf-8")
            os.replace(temporary, cursor_file)

        delay = interval
        while True:
            try:
                if cursor is None:
                    # Baseline once before callbacks start. Do not answer old commands.
                    baseline = 0
                    while True:
                        batch = self.messages(channel_id, baseline)
                        if batch:
                            baseline = max(message["id"] for message in batch)
                        if len(batch) < 100:
                            break
                        time.sleep(interval)
                    save(baseline)
                    cursor = baseline
                    print("Bot ready. Waiting for new messages.", flush=True)
                batch = self.messages(channel_id, cursor)
                for message in batch:
                    if not message.get("senderBot", False):
                        on_message(message)
                    next_cursor = max(cursor, int(message["id"]))
                    save(next_cursor)
                    cursor = next_cursor
                delay = interval
            except BotAPIError as error:
                if error.status in {401, 403, 404}:
                    raise SystemExit("Bot stopped: verify its token, installation and channel permissions.") from None
                if error.status != 429 and error.status < 500:
                    raise
                delay = max(interval, error.retry_after, min(60, delay * 2))
                print(f"API temporarily unavailable ({error.status}); retrying in {delay:g}s.", flush=True)
            except OSError:
                delay = min(60, max(interval, delay * 2))
                print(f"Connection or cursor storage unavailable; retrying in {delay:g}s.", flush=True)
            time.sleep(delay)
