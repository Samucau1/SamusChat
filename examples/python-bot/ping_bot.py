"""Run after installing a bot with read and send permissions.

PowerShell:
    $env:SAMUSCHAT_URL = 'https://YOUR-SAMUSCHAT-HOST'
    $env:SAMUSCHAT_BOT_TOKEN = 'TOKEN-COPIED-FROM-THE-APP'
    $env:SAMUSCHAT_CHANNEL_ID = '123'
    python ping_bot.py

Set SAMUSCHAT_CHANNEL_ID to a text channel returned by bot.channels().
Type !ping or !ajuda after the 'Bot ready' message. Ctrl+C stops the bot.
"""
import os
from pathlib import Path
from samuschat_bot import SamusBot


def main():
    bot = SamusBot(os.environ["SAMUSCHAT_URL"], os.environ["SAMUSCHAT_BOT_TOKEN"])
    channels = bot.channels()
    print("Authorized text channels:", channels, flush=True)
    if not os.environ.get("SAMUSCHAT_CHANNEL_ID"):
        print("Set SAMUSCHAT_CHANNEL_ID to one of these IDs and run again.")
        return
    channel_id = int(os.environ["SAMUSCHAT_CHANNEL_ID"])
    if not any(channel["id"] == channel_id for channel in channels):
        raise SystemExit("The bot is not installed in the selected channel's server.")

    def on_message(message):
        command = (message.get("content") or "").strip().lower()
        if command == "!ping":
            bot.send(channel_id, "Pong! Estou conectado ao SamusChat.")
        elif command == "!ajuda":
            bot.send(channel_id, "Comandos disponíveis: !ping e !ajuda.")

    cursor = Path(os.environ.get("SAMUSCHAT_CURSOR_FILE", f".samuschat-cursor-{channel_id}.json"))
    try:
        bot.run(channel_id, on_message, cursor)
    except KeyboardInterrupt:
        print("Bot stopped.")


if __name__ == "__main__":
    main()
