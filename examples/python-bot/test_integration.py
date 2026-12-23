"""Opt-in end-to-end test against the disposable local H2 API.

SAMUSCHAT_BOT_TEST_URL must be http://127.0.0.1:18582; production is refused.
Run: python -m unittest discover -s examples/python-bot -p test_integration.py
"""
import json
import os
import subprocess
import sys
import tempfile
import time
import unittest
import uuid
from pathlib import Path
from urllib.request import Request, urlopen

from samuschat_bot import SamusBot, BotAPIError


@unittest.skipUnless(os.environ.get("SAMUSCHAT_BOT_TEST_URL"), "Requires an explicitly selected disposable local API")
class BotIntegrationTest(unittest.TestCase):
    def test_example_replies_and_stops_after_token_revocation(self):
        origin = os.environ["SAMUSCHAT_BOT_TEST_URL"]
        self.assertEqual(origin, "http://127.0.0.1:18582", "Refusing non-test API")

        def request(path, auth=None, body=None, method=None):
            data = json.dumps(body).encode() if body is not None else None
            headers = {"Content-Type": "application/json"}
            if auth:
                headers["Authorization"] = auth
            req = Request(origin + path, data=data, headers=headers, method=method)
            with urlopen(req, timeout=15) as response:
                return json.load(response).get("data")

        def register():
            identity = uuid.uuid4().hex
            result = request("/api/auth/register", body={"username": "py" + identity[:15], "email": identity + "@example.test", "password": "IntegrationTest123!"})
            return "Bearer " + result["token"]

        owner, guest = register(), register()
        server = request("/api/servers", owner, {"name": "Python integration test"})
        server_id, channel_id = server["id"], server["channels"][0]["id"]
        invite = request(f"/api/servers/{server_id}/invites", owner, {"hours": 1, "maxUses": 1})
        preview = request("/api/server-invites/preview", guest, {"token": invite["token"]})
        self.assertEqual(preview["serverId"], server_id)
        joined = request("/api/server-invites/join", guest, {"token": invite["token"]})
        self.assertTrue(joined["member"])
        bot = request(f"/api/servers/{server_id}/bots", owner, {"name": "Python test bot", "readMessages": True, "sendMessages": True})
        client = SamusBot(origin, bot["token"])
        self.assertEqual(client.channels()[0]["id"], channel_id)

        with tempfile.TemporaryDirectory(prefix="samuschat-python-test-") as temp:
            folder = Path(temp)
            env = {**os.environ, "SAMUSCHAT_URL": origin, "SAMUSCHAT_BOT_TOKEN": bot["token"], "SAMUSCHAT_CHANNEL_ID": str(channel_id), "SAMUSCHAT_CURSOR_FILE": str(folder / "cursor.json"), "PYTHONIOENCODING": "utf-8"}
            with (folder / "bot.log").open("w", encoding="utf-8") as output:
                process = subprocess.Popen([sys.executable, str(Path(__file__).with_name("ping_bot.py"))], env=env, stdout=output, stderr=subprocess.STDOUT)
                try:
                    deadline = time.monotonic() + 20
                    while "Bot ready" not in (folder / "bot.log").read_text(encoding="utf-8"):
                        self.assertIsNone(process.poll(), "Bot exited during initialization")
                        self.assertLess(time.monotonic(), deadline, "Bot did not start")
                        time.sleep(0.2)
                    request(f"/api/channels/{channel_id}/messages", guest, {"content": "!ping"})
                    deadline = time.monotonic() + 20
                    while True:
                        messages = client.messages(channel_id)
                        if any(message.get("senderBot") and message.get("content", "").startswith("Pong!") for message in messages):
                            break
                        self.assertLess(time.monotonic(), deadline, "Python bot did not reply")
                        time.sleep(0.3)
                    request(f"/api/servers/{server_id}/bots/{bot['id']}/token", owner, method="DELETE")
                    process.wait(timeout=15)
                    self.assertNotEqual(process.returncode, 0)
                    with self.assertRaises(BotAPIError) as error:
                        client.channels()
                    self.assertEqual(error.exception.status, 401)
                    self.assertIn("Bot stopped", (folder / "bot.log").read_text(encoding="utf-8"))
                finally:
                    if process.poll() is None:
                        process.terminate()
                        process.wait(timeout=10)


if __name__ == "__main__":
    unittest.main()
