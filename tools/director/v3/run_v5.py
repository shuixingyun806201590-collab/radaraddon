"""Run one V5 shoot on a fresh set, or check the gates offline."""

import argparse
import re
import subprocess
import sys
import time
import zipfile

import front_v5
from release import require
from shoot_v3 import BASE, HERE, ROOT, shoot, forge, fingerprint, game_processes, check_pool


def check_release(jar, sha):
    require(fingerprint(jar)==sha.lower(), "installed pack changed")
    with zipfile.ZipFile(jar) as z:
        data = z.read("radaraddon/build.properties").decode().splitlines()
    props = dict(v.split("=",1) for v in data if "=" in v)
    revision = props.get("commit","")
    require(re.fullmatch("[0-9a-f]{12,40}",revision) and props.get("dirty")=="false",
            "unverified gameplay build")
    for ancestor in ("61ca51682c4b","ef7b43b27d85"):
        require(subprocess.run(["git","merge-base","--is-ancestor",ancestor,revision],cwd=ROOT).returncode==0,
                "production requires "+ancestor+" in the installed version")


def command(mode, label, sha, duration=None):
    require(re.fullmatch(r"v3[a-z][a-z0-9]{0,14}", label), "invalid v3 session ID")
    require(re.fullmatch(r"[0-9a-fA-F]{64}", sha), "expected the deployed jar SHA-256")
    cmd = [sys.executable, "-B", str(HERE / "shoot_v3.py"), label, "--release-sha256", sha.lower()]
    if mode == "air":
        require(duration is None, "air uses the sealed V3m recording")
        return cmd + ["--project", "--refresh", "--air"]
    require(mode in ("duel", "claw"), "unknown pickup")
    cmd.extend(["--pickup", mode])
    if duration is not None:
        require(0 < duration < 6000, "duration outside the source clock")
        cmd.extend(["--duration", str(duration)])
    return cmd


def ready(game, root, mode):
    require(not (game / "quit").exists(), "game stopping")
    require(not (root / "rejected.txt").exists(), "already rejected")
    require(not (root / "approved.txt").exists(), "unexpected prior approval")
    checks = game / "checks.txt"
    if not checks.is_file():
        return False
    log = checks.read_text(encoding="utf8")
    require(" FAIL " not in log and "INCOMPLETE no release" not in log, "field crew failure")
    if " sealed " not in log or "/director rec stop" not in log:
        return False
    # CaptureWriter moves its completed .part to .json asynchronously after rec stop.
    takes = list((root / "takes").glob("take_*_v3.json"))
    require(len(takes) <= 1, "ambiguous capture")
    if not takes:
        return False
    with (game / "field.tsv").open(encoding="utf8") as rows:
        modes = [fields[5] for row in rows if " PICKUP " in row
                 and (fields := row.split(maxsplit=6))[2] == "PICKUP"]
    require(modes == [mode], "recorded pickup does not match the requested action")
    return True


def supervise(process, game, root, mode, sha, repeat=False):
    if mode != "air" and not repeat:
        while process.poll() is None:
            if ready(game, root, mode):
                front_v5.approve(game, sha.lower())
                break
            time.sleep(.5)
        require((root / "approved.txt").is_file(), "process exited before pickup approval")
    require(process.wait() == 0, "isolated Forge run did not finish successfully")
    approval = (root / "approved.txt").read_text(encoding="utf8").splitlines()
    passes = 3 if mode == "air" else 2
    require(len(approval) == 5 + passes and approval[0] == "NATIVE_V3_PASS", "unexpected approval")
    export = root / "exports" / approval[1]
    for index in range(1, passes + 1):
        require((export / f"pass_{index}.json").is_file(), f"missing pass {index}")
    print("Completed", mode, export, flush=True)


def replay_pickup(game,mode):
    # Paired hashes refer to the raw capture and server log only. Never import a
    # partial render or the result of a previous gate.
    name,expected_take,expected_log={
        'duel':('v3v5d05','317a2d1d6279b9c9cbe8c12e4784aa5094a572ba65cbc6ed8cb17b887193a838',
                'e67a7583c1a5e4cb00a94ea71b720c50c1659f691e681a13abb4f1fa8641d69f'),
        'claw':('v3v5c04','ff20a99b79197fbada62ab1b441aabb14d9988c9174b10f424006eb338ee773e',
                'eccfb87fd362bc3553cb00b696181742d572250551b82032928adc2c400cc1da')
    }[mode]
    original=BASE/('run-promo'+name)/'game'
    release='e63be06f35b5323f222d62dd06c8585a9bbb5ec25a60cd1c333534e132e9fbe5'
    front_v5.approve(original,release,projection=(game,mode,expected_take,expected_log))


def run(mode, label, sha, duration=None, repeat=False):
    require(not repeat or (mode in ('duel','claw') and duration is None),'invalid projection')
    cmd = command(mode, label, sha, duration)
    out = BASE / ("run-promo" + label)
    require(not out.exists(), f"choose a new session ID, {out} exists")
    require(not game_processes(), "wait for player exit")
    check_pool()
    check_release(shoot.MINE/'versions'/shoot.PACK/'mods'/forge.GAME_JAR, sha)
    game = out / "game"
    root = game / "config/radaraddon/director"
    print("Session", game, flush=True)
    process = None
    try:
        # shoot_v3 owns deployment checks, isolated world creation and the Forge watchdog.
        # Air revalidates the archived recording and packet hashes in reproject.prepare.
        subprocess.run(cmd + ["--prepare"], check=True)
        if repeat:
            replay_pickup(game,mode)
        if mode == "air":
            require((root / "approved.txt").is_file(), "V3m projection was not approved")
        process = subprocess.Popen(cmd + ["--ready"], creationflags=subprocess.CREATE_NEW_PROCESS_GROUP)
        supervise(process, game, root, mode, sha, repeat)
    except (Exception, KeyboardInterrupt) as exc:
        marker = game / "v3-session"
        if marker.is_file() and marker.read_text(encoding="utf8") == "Field92" + label:
            root.mkdir(parents=True, exist_ok=True)
            rejection = root / "rejected.txt"
            if not rejection.exists():
                rejection.write_text(f"{mode} {type(exc).__name__} {exc}\n", encoding="utf8")
            print("Rejected", rejection, flush=True)
        if process is not None:
            process.wait()
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    actions = parser.add_subparsers(dest="mode", required=True)
    actions.add_parser("check", help="run the offline V4 evidence regression without Java")
    for mode in ("duel", "claw", "air"):
        action = actions.add_parser(mode)
        action.add_argument("label", help="unused shoot_v3 ID, e.g. v3v5d01")
        action.add_argument("--release-sha256", required=True, help="full SHA-256 of the installed jar")
        if mode != "air":
            action.add_argument("--duration", type=int, help="recording limit in ticks")
            action.add_argument("--replay-pickup", action="store_true", help="recheck and project the sealed V5 recording")
    args = parser.parse_args()
    if args.mode == "check":
        from check_front_v5 import run as check
        check(BASE / "run-promov3t/game")
    else:
        run(args.mode, args.label, args.release_sha256, getattr(args,"duration",None),getattr(args,"replay_pickup",False))


if __name__ == "__main__":
    main()
