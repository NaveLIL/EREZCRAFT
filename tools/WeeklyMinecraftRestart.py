"""Run one graceful maintenance restart during a weekly empty-server window."""

import argparse
import datetime
import fcntl
import json
from pathlib import Path
import re
import subprocess
from zoneinfo import ZoneInfo


ROOT = Path("/opt/minecraft/erezcraft")
CONTAINER = "erezcraft-minecraft-1"
LOCAL_TZ = ZoneInfo("Asia/Yekaterinburg")


def command(*args, timeout=15):
    return subprocess.run(args, check=True, capture_output=True, text=True, timeout=timeout).stdout.strip()


def state():
    output = command("docker", "inspect", "-f", "{{.State.Running}} {{.State.Health.Status}} {{.State.StartedAt}}", CONTAINER)
    running, health, started = output.split()
    return running == "true" and health == "healthy", started


def online():
    output = command("docker", "exec", CONTAINER, "rcon-cli", "list")
    match = re.fullmatch(r"There are (\d+) of a max of \d+ players online:.*", output, re.S)
    if not match:
        raise RuntimeError("Cannot determine the online player count")
    return int(match[1])


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    now = datetime.datetime.now(LOCAL_TZ)
    date = now.date().isoformat()
    window = now.weekday() == 2 and now.hour == 6
    if args.check:
        healthy, started = state()
        print(json.dumps({"timezone": LOCAL_TZ.key, "inWindow": window, "healthy": healthy,
                          "serverStarted": started, "players": online() if healthy else None}))
        return
    if not window:
        return

    with (ROOT / ".weekly-restart.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        stamp = ROOT / ".weekly-restart-date"
        if stamp.exists() and stamp.read_text().strip() == date:
            return
        healthy, started = state()
        if not healthy:
            print(f"{now.isoformat()} skipped: server not healthy", flush=True)
            return
        players = online()
        if players:
            print(f"{now.isoformat()} deferred: {players} online", flush=True)
            return
        saved = command("docker", "exec", CONTAINER, "rcon-cli", "save-all flush", timeout=60)
        if "Saved the game" not in saved:
            raise RuntimeError("No confirmation that the world was saved")
        if online():
            print(f"{now.isoformat()} deferred: a player connected during save", flush=True)
            return
        stamp.write_text(date + "\n")
        command("docker", "compose", "-f", str(ROOT / "compose.json"), "restart", "--timeout", "120", "minecraft",
                timeout=150)
        _, new_start = state()
        if new_start == started:
            raise RuntimeError("No new Minecraft container start recorded")
        print(f"{now.isoformat()} restarted: {new_start}", flush=True)


if __name__ == "__main__":
    main()
