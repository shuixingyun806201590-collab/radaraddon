"""Linux TK-017 relay. The finalizer lock serializes queue and receipt mutations.

Slot locks span client lifetimes, including restarts. Never block on a slot
while holding finalizer.lock. Never hold finalizer.lock across game calls.
"""
import argparse
import contextlib
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time
import traceback

from player_guard import PlayerBusy, PlayerGuard


# Different checkouts must compete for the same two locks. Only mock tests
# get their own directory and shorter clock, never a second real pool.
MOCK = bool(os.environ.get("TK017_MOCK_CLIENT"))
ROOT = Path("/tmp/tk017_pool")
GRACE, POLL = 25.0, 2.0
if MOCK:
    sandbox = Path(os.environ["TK017_POOL_ROOT"]).resolve()
    if sandbox == ROOT or not (sandbox / "mock-only").is_file():
        raise ValueError("mock clients require an isolated test pool")
    ROOT = sandbox
    GRACE = max(0.0, float(os.environ.get("TK017_GRACE_SECONDS", "1")))
    POLL = max(0.01, float(os.environ.get("TK017_POLL_SECONDS", "0.05")))
SLOTS = [ROOT / "slots" / f"slot_{n}.lock" for n in range(2)]
CANDIDATE = ROOT / "candidate.json"
WORKER = Path(__file__).with_name("tk017_worker.sh")


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def write(path, value):
    tmp = path.with_suffix(".tmp")
    try:
        tmp.write_text(json.dumps(value, ensure_ascii=False, allow_nan=False) + "\n", encoding="utf-8")
        os.replace(tmp, path)
    finally:
        tmp.unlink(missing_ok=True)


def digest(path):
    sha = hashlib.sha256()
    with open(path, "rb") as src:
        for block in iter(lambda: src.read(1024 * 1024), b""):
            sha.update(block)
    return sha.hexdigest()


def snapshot(source):
    # A different session can rebuild the same pathname before our turn.
    with tempfile.NamedTemporaryFile(dir=ROOT / "jars", suffix=".jar", delete=False) as dst:
        copy = Path(dst.name)
        try:
            with source.open("rb") as src:
                shutil.copyfileobj(src, dst)
            dst.flush()
            sha = digest(copy)
            if not dst.tell() or sha != digest(source):
                raise ValueError("jar is empty or changed while being submitted")
            return copy, sha
        except BaseException:
            copy.unlink(missing_ok=True)
            raise


def check_mock(target):
    # An isolated mock run is never authorized to replace a player's mod.
    if not (ROOT / "mock-only").is_file():
        raise ValueError("TK017_MOCK_CLIENT requires a pool with a mock-only marker")
    if target and ROOT.resolve() not in Path(target).resolve().parents:
        raise ValueError("mock deployment must stay inside its test pool")


def deploy(candidate):
    target = Path(candidate["deploy_path"])
    if candidate["profile"].get("TK017_MOCK_CLIENT"):
        check_mock(target)
    if target.is_symlink():
        raise ValueError("deployment target must not be a symlink")
    target.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp = tempfile.mkstemp(dir=target.parent, prefix=".tk017-", suffix=".tmp")
    try:
        with os.fdopen(fd, "wb") as dst, open(candidate["jar"], "rb") as src:
            shutil.copyfileobj(src, dst)
            dst.flush()
            os.fsync(dst.fileno())
        if digest(tmp) != candidate["jar_sha256"]:
            raise ValueError("candidate SHA256 mismatch before deployment")
        # The player can join during the grace period or a large jar copy.
        PlayerGuard(ROOT if MOCK else None).check(force=True)
        os.replace(tmp, target)
        if digest(target) != candidate["jar_sha256"]:
            raise ValueError("deployed SHA256 mismatch")
    finally:
        Path(tmp).unlink(missing_ok=True)


def prune_leases():
    for path in (ROOT / "active_sessions").glob("*.json"):
        try:
            lease = read(path)
            pid = int(lease["pid"])
            if pid > 0 and time.time() - float(lease.get("updated", path.stat().st_mtime)) < 600:
                os.kill(pid, 0)
                continue
        except (ValueError, TypeError, OverflowError, KeyError, ProcessLookupError):
            pass
        path.unlink(missing_ok=True)


@contextlib.contextmanager
def locked():
    with (ROOT / "finalizer.lock").open("ab") as guard:
        fcntl.flock(guard, fcntl.LOCK_EX)
        yield


def queue():
    return sorted((ROOT / "queue").glob("*.json"))


def running(task):
    return ROOT / "running" / (task["task_id"] + ".json")


def done(task):
    return ROOT / "done" / (task["task_id"] + ".json")


def failure(reason):
    return dict(ok=False, screenshot="", log="", summary=reason)


def publish(task, last):
    """Hold each slot's terminal receipt until handoff or confirmed shutdown."""
    result = task.get("result") or failure("worker exited before returning a result")
    candidate = read(CANDIDATE) if CANDIDATE.exists() else None
    if result["ok"] and task["deploy_target"] and (
            not candidate or task["submitted_ns"] > candidate["submitted_ns"]):
        previous = candidate
        candidate = {k: task[k] for k in ("task_id", "submitted_ns", "jar", "jar_sha256",
                                          "deploy_path", "profile")}
        write(CANDIDATE, candidate)
        if previous:
            Path(previous["jar"]).unlink(missing_ok=True)

    receipt = dict(result, task_id=task["task_id"], jar_sha256=task["jar_sha256"],
                   slot=task["slot"], reused=task.get("reused", False),
                   is_last_cleanup=last, deployed=False, deploy_path="",
                   deploy_status="no_target" if last else "not_last")
    if last and candidate:
        receipt.update(deploy_path=candidate["deploy_path"], deploy_task_id=candidate["task_id"],
                       deploy_sha256=candidate["jar_sha256"])
        try:
            deploy(candidate)
            receipt.update(deployed=True, deploy_status="deployed")
        except (OSError, ValueError) as exc:
            receipt.update(deploy_status="failed", deploy_error=str(exc))
    write(done(task), receipt)
    retire(task, receipt, candidate)


def retire(task, receipt, candidate):
    # done/ is the commit point. Keep running/ as a recovery record until
    # the previous batch can no longer leak its deployment into the next one.
    if receipt["is_last_cleanup"] and candidate:
        Path(candidate["jar"]).unlink(missing_ok=True)
        CANDIDATE.unlink()
    if not candidate or task["jar"] != candidate["jar"]:
        Path(task["jar"]).unlink(missing_ok=True)
    running(task).unlink()


def try_slot(slot):
    handle = SLOTS[slot].open("ab")
    try:
        fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except BlockingIOError:
        handle.close()
        return None
    return handle


def inspect_slots():
    """A held lock, never a PID or stale lease, defines a live slot."""
    active = {}
    for slot in range(len(SLOTS)):
        handle = try_slot(slot)
        if handle is None:
            active[slot] = None  # worker starting, has not claimed its first job
        else:
            handle.close()
    finished = []
    for path in (ROOT / "running").glob("*.json"):
        task = read(path)
        if done(task).exists():
            # Last worker died after writing the receipt. Never redeploy.
            retire(task, read(done(task)), read(CANDIDATE) if CANDIDATE.exists() else None)
        elif task["slot"] in active:
            active[task["slot"]] = task
        else:
            # Normal release or SIGKILL. Never re-run a possibly partial job.
            finished.append(task)
    if finished:
        prune_leases()
    while finished:
        # A spawned worker may still own a reservation without ever claiming
        # a job. Preserve the last receipt until it claims or unlocks.
        if len(finished) == 1 and active and not any(active.values()) and not queue():
            break
        publish(finished.pop(), not (active or finished or queue()))
    return active


def signature(task):
    return task["jar_sha256"], task["vs2"], task["resolution"], task["profile"]


def preferred(active, task):
    idle = [s for s, current in active.items() if current is None or
            ("result" in current and not current.get("closing"))]
    if task["mode"] == "hot_shader":
        for slot in idle:
            old = active[slot]
            if old and old["result"]["ok"] and signature(old) == signature(task):
                return slot
    return idle[0] if idle else None


def wake(active):
    queued = queue()
    if not queued or preferred(active, read(queued[0])) is not None:
        return
    for slot in range(len(SLOTS)):
        if slot in active:
            continue
        handle = try_slot(slot)
        if handle is None:
            continue
        # Reserve before spawning so concurrent submitters can't over-provision.
        # DO NOT explicitly unlock a descriptor shared with a child.
        with handle, (ROOT / "slots" / f"worker_{slot}.log").open("ab") as log:
            fd = handle.fileno()
            subprocess.Popen(["bash", str(WORKER), str(slot), str(fd)], pass_fds=(fd,),
                             stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT,
                             start_new_session=True)
        return


def claim(slot):
    active = inspect_slots()
    queued = queue()
    if not queued:
        return None
    first = queued[0]
    task = read(first)
    if preferred(active, task) != slot:
        return None
    old = active[slot]
    if old:
        publish(old, False)
    task.update(slot=slot, worker_pid=os.getpid())
    write(first, task)
    os.replace(first, running(task))
    return task


def worker(slot, fd):
    if slot not in range(len(SLOTS)) or not os.path.samefile(fd, SLOTS[slot]):
        raise ValueError("worker requires an inherited TK-017 slot")
    fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
    client = current = deadline = None
    guard = PlayerGuard(ROOT if MOCK else None)
    try:
        while True:
            with locked():
                task = claim(slot)
                if task is None and (current is None or (time.monotonic() >= deadline and not queue())):
                    if current:
                        current["closing"] = True
                        write(running(current), current)
                    break
            if task is None:
                try:
                    guard.check()
                except PlayerBusy:
                    # Don't keep a warm JVM while the player is starting.
                    if client is not None:
                        client.close(timeout=3)
                    break
                time.sleep(min(POLL, max(0.01, deadline - time.monotonic())))
                continue

            try:
                guard.check(force=True)
                # Import only after claiming. A broken installation produces a
                # failure receipt rather than spawning new workers indefinitely.
                if client is None:
                    from client import Client
                    client = Client(ROOT, slot, fd)
                task["reused"] = bool(current and current["result"]["ok"] and client.alive()
                                      and task["mode"] == "hot_shader"
                                      and signature(current) == signature(task))
                if not task["reused"]:
                    client.close()
                    client.start(task, guard)
                result = client.run(task, guard)
            except PlayerBusy as exc:
                # Refuse this task explicitly. No delayed retest or silent deployment.
                result = failure(str(exc))
                if client is not None:
                    client.close(timeout=3)
                task.update(result=result, closing=True)
                with locked():
                    write(running(task), task)
                break
            except Exception as exc:
                traceback.print_exc()
                result = failure(str(exc))
            task["result"] = result
            if not result["ok"] and client is not None:
                client.close()
            current = task
            with locked():
                write(running(task), task)
            deadline = time.monotonic() + GRACE
    finally:
        try:
            if client is not None:
                client.close()
        finally:
            # Hold finalizer through unlock + observation + deployment. An arriving
            # task either belongs to this batch or starts strictly after publication.
            with locked():
                os.close(fd)
                wake(inspect_slots())


def profile(deploy_path):
    # A worker may have been started by another checkout with a different
    # Forge installation. Capture launch settings from the submitting session.
    mock = os.getenv("TK017_MOCK_CLIENT")
    if mock:
        check_mock(deploy_path)
        return {"TK017_MOCK_CLIENT": str(Path(mock).resolve())}
    if not os.getenv("TK017_HOME"):
        raise ValueError("set TK017_HOME to the prepared Forge test installation")
    home = Path(os.environ["TK017_HOME"]).resolve()
    java = os.getenv("TK017_JAVA", "java")
    return {
        "TK017_HOME": str(home),
        "TK017_DRIVER": str(Path(os.getenv("TK017_DRIVER", home / "tk017-driver.jar")).resolve()),
        "TK017_VERSION": os.getenv("TK017_VERSION", "1.20.1-forge-47.2.0"),
        "TK017_JAVA": str(Path(java).absolute()) if "/" in java else shutil.which(java) or java,
    }


def arguments(argv):
    parser = argparse.ArgumentParser(prog="tk017_submit.sh")
    parser.add_argument("--task-id", required=True)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--mode", choices=("hot_shader", "java_restart"), required=True)
    parser.add_argument("--scene", required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--deploy-target", default=os.environ.get("TK017_DEPLOY_TARGET"))
    parser.add_argument("--vs2", action="store_true")
    parser.add_argument("--ui", action="store_true")
    parser.add_argument("--resolution", default="960x540x24")
    args = parser.parse_args(argv)
    if not re.fullmatch(r"[\w-][\w.-]{0,95}", args.task_id):
        parser.error("task-id must be a unique filename stem")
    if not re.fullmatch(r"[1-9]\d{1,4}x[1-9]\d{1,4}x24", args.resolution):
        parser.error("resolution must have the form WIDTHxHEIGHTx24")
    if not args.jar.is_file() or args.jar.suffix.lower() != ".jar":
        parser.error("--jar must identify an existing jar")
    try:
        scene = json.loads(args.scene) if args.scene.lstrip().startswith("{") else read(Path(args.scene))
        if not isinstance(scene, dict):
            raise ValueError("expected a JSON object")
        if "await_marker" in scene:
            marker = scene["await_marker"]
            if not isinstance(marker, str) or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,95}[.]done", marker):
                raise ValueError("await_marker requires a safe basename ending in .done")
        if "timeout_seconds" in scene:
            timeout = scene["timeout_seconds"]
            if "await_marker" not in scene or type(timeout) is not int or not 1 <= timeout <= 1800:
                raise ValueError("timeout_seconds requires await_marker and an integer from 1 to 1800")
        json.dumps(scene, allow_nan=False)
    except (OSError, ValueError) as exc:
        parser.error(f"invalid scene: {exc}")

    target = deploy_path = ""
    if args.deploy_target:
        path = Path(args.deploy_target).absolute()
        target = str(path)
        if path.is_dir() or path.suffix.lower() != ".jar":
            path = path / args.jar.name
        deploy_path = str(path)
        if scene.get("grab_screenshot", True) is not True:
            parser.error("deployment requires screenshot validation")
    try:
        settings = profile(deploy_path)
    except ValueError as exc:
        parser.error(str(exc))
    return args.jar, dict(task_id=args.task_id, mode=args.mode, scene=scene, out=str(args.out.absolute()),
                          vs2=args.vs2, ui=args.ui, resolution=args.resolution,
                          deploy_target=target, deploy_path=deploy_path, profile=settings)


def submit(source, task):
    task_id = task["task_id"]
    lease = ROOT / "active_sessions" / (task_id + ".json")
    jar, sha = snapshot(source)
    leased = queued = False
    try:
        with locked():
            prune_leases()
            active = inspect_slots()
            if (done(task).exists() or running(task).exists() or lease.exists() or
                    any(path.name.partition("_")[2] == task_id + ".json" for path in queue())):
                raise ValueError(f"duplicate task-id: {task_id}")
            write(lease, dict(pid=os.getpid(), task_id=task_id, updated=time.time()))
            leased = True
            stamp = time.time_ns()
            task.update(jar=str(jar), jar_sha256=sha, submitted_ns=stamp)
            write(ROOT / "queue" / f"{stamp:020d}_{task_id}.json", task)
            queued = True
            wake(active)

        heartbeat = time.monotonic()
        announced = False
        while not done(task).exists():
            time.sleep(min(0.25, POLL))
            with locked():
                if time.monotonic() - heartbeat >= 30:
                    write(lease, dict(pid=os.getpid(), task_id=task_id, updated=time.time()))
                    prune_leases()
                    heartbeat = time.monotonic()
                wake(inspect_slots())
                if not announced and running(task).exists():
                    result = read(running(task)).get("result")
                    if result:
                        print("Waiting for handoff or cleanup:", result.get("screenshot") or result["summary"],
                              flush=True)
                        announced = True
        return read(done(task))
    finally:
        if leased:
            with locked():
                lease.unlink(missing_ok=True)
        if not queued:
            jar.unlink(missing_ok=True)


def main():
    for folder in ("slots", "active_sessions", "queue", "running", "done", "jars"):
        (ROOT / folder).mkdir(parents=True, exist_ok=True)
    if sys.argv[1] == "worker":
        worker(int(sys.argv[2]), int(sys.argv[3]))
        return 0

    receipt = submit(*arguments(sys.argv[2:]))
    print("RECEIPT", done(receipt))
    print("SCREENSHOT", receipt["screenshot"])
    for extra in receipt.get("extra_screenshots", []):
        print("EXTRA_SCREENSHOT", extra)
    print("LOG", receipt["log"], receipt["summary"])
    print("IS_LAST_CLEANUP=" + str(receipt["is_last_cleanup"]).lower())
    print("DEPLOY_STATUS=" + receipt["deploy_status"])
    if receipt["deployed"]:
        print("DEPLOYED", receipt["deploy_path"], receipt["deploy_sha256"])
        print("=== TK017_ALL_DONE_DEPLOYED_READY_TO_PLAY ===")
        print("所有测试客户端已关闭，最新 Mod 已覆盖部署完成，现在可以直接进入游戏实测了！")
    if "deploy_error" in receipt:
        print(receipt["deploy_error"], file=sys.stderr)
    return int(not receipt["ok"] or receipt["deploy_status"] == "failed")


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError) as error:
        sys.exit(f"TK-017: {error}")
