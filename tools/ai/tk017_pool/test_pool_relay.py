"""End-to-end TK-017 relay checks on Linux. Only the game client is substituted."""

import base64
import hashlib
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from unittest.mock import patch
import zipfile

HERE = Path(__file__).resolve()
READY = "=== TK017_ALL_DONE_DEPLOYED_READY_TO_PLAY ==="
PNG = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk"
                       "+A8AAQUBAScY42YAAAAASUVORK5CYII=")


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def publish(path, data):
    tmp = path.with_suffix(".part-" + str(os.getpid()))
    tmp.write_text(json.dumps(data), encoding="utf-8")
    tmp.replace(path)


def mock_client():
    """Observe real process lifetimes and let the test release runs in a chosen order."""
    env = os.environ
    root = Path(env["TK017_POOL_ROOT"]).resolve()
    slot = env["TK017_SLOT"]
    client = env["TK017_CLIENT_ID"]
    parent = os.getppid()
    assert (root / "mock-only").is_file()
    assert env["LIBGL_ALWAYS_SOFTWARE"] == "1" and env["GALLIUM_DRIVER"] == "llvmpipe"
    assert env["LP_NUM_THREADS"] == "2"
    command = root / f"slot_{slot}_cmd.json"
    ack = root / f"slot_{slot}_ack.json"

    def event(kind, task="", distance=None):
        record = dict(event=kind, slot=slot, client=client, pid=os.getpid(), task=task,
                      sha=env["TK017_JAR_SHA256"], vs=env["TK017_VS2"], distance=distance)
        with (root / "clients.jsonl").open("a", encoding="utf-8") as log:
            log.write(json.dumps(record) + "\n")

    event("start")
    deadline = time.monotonic() + 45
    last_id = None
    try:
        while os.getppid() == parent and time.monotonic() < deadline:
            time.sleep(0.01)
            try:
                cmd = read(command)
            except FileNotFoundError:
                continue
            if cmd["client_id"] != client or cmd["id"] == last_id:
                continue
            last_id = cmd["id"]
            if cmd["action"] == "shutdown":
                return 0
            assert cmd["action"] == "run"
            task = cmd["task_id"]
            scene = cmd["scene"]
            assert task == scene["tag"]
            event("run", task, scene.get("render_distance"))
            while scene.get("hold") and not (root / f"release-{task}").exists():
                if read(command).get("action") == "shutdown":
                    return 0
                if os.getppid() != parent or time.monotonic() >= deadline:
                    return 9
                time.sleep(0.01)
            if scene.get("crash"):
                return 11
            target = Path(cmd["screenshot"])
            assert target.is_absolute() and target.resolve().is_relative_to(root)
            target.parent.mkdir(parents=True, exist_ok=True)
            if "await_marker" in scene and not scene.get("early_ack"):
                pictures = Path("screenshots")
                pictures.mkdir(exist_ok=True)
                (pictures / (task + ".png")).write_bytes(PNG)
                Path(scene["await_marker"]).touch()
            if not scene.get("no_image"):
                target.write_bytes(PNG)
            publish(ack, dict(id=last_id, client_id=client, ok=not scene.get("fail"),
                              summary=f"mock {task}"))
        return 8
    finally:
        event("stop")


@unittest.skipUnless(sys.platform.startswith("linux"), "requires Linux or WSL")
class PoolRelay(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory(prefix="tk017-relay-")
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name).resolve()
        (self.root / "mock-only").touch()
        self.env = {k: v for k, v in os.environ.items() if not k.startswith("TK017_")}
        self.env.update(TK017_POOL_ROOT=str(self.root), TK017_MOCK_CLIENT=str(HERE),
                        TK017_GRACE_SECONDS="1", TK017_POLL_SECONDS="0.05",
                        HOME=str(self.root), PYTHONDONTWRITEBYTECODE="1")
        self.jar = self.make_jar("base")
        self.other = self.make_jar("latest")
        self.target = self.root / "部署 目录" / "game.jar"
        self.target.parent.mkdir()
        self.target.write_bytes(b"original")
        self.jobs = {}
        self.addCleanup(self.abort)

    def make_jar(self, name):
        path = self.root / (name + " mod.jar")
        with zipfile.ZipFile(path, "w") as jar:
            jar.writestr("META-INF/mods.toml", f'[[mods]]\nmodId="tk017"\nversion="{name}"\n')
            jar.writestr("payload", name.encode() * 32768)
        return path

    def abort(self):
        for task, job in self.jobs.items():
            self.release(task)
            if job.poll() is None:
                job.terminate()
            job.communicate(timeout=3)

    def submit(self, task, jar=None, mode="hot_shader", vs=False, ui=False, deploy=True, **scene):
        scene = json.dumps(dict(tag=task, **scene))
        args = ["bash", str(HERE.with_name("tk017_submit.sh")), "--task-id", task,
                "--jar", str(jar or self.jar), "--mode", mode, "--scene", scene,
                "--out", str(self.root / "artifacts" / task)]
        if deploy:
            args.extend(("--deploy-target", str(self.target)))
        if vs:
            args.append("--vs2")
        if ui:
            args.append("--ui")
        self.jobs[task] = subprocess.Popen(args, cwd=self.root, env=self.env, text=True,
                                           stdout=subprocess.PIPE, stderr=subprocess.STDOUT)

    def release(self, task):
        (self.root / f"release-{task}").touch()

    def events(self):
        log = self.root / "clients.jsonl"
        if not log.exists():
            return []
        return [json.loads(line) for line in log.read_text().splitlines(keepends=True)
                if line.endswith("\n")]

    def wait_until(self, test, message, timeout=10):
        end = time.monotonic() + timeout
        while not test():
            if time.monotonic() > end:
                self.fail(f"{message}: {self.events()}")
            time.sleep(0.025)

    def started(self, task):
        self.wait_until(lambda: any(e["task"] == task for e in self.events()), "not run " + task)

    def check_locks(self, busy):
        import fcntl
        for slot in range(2):
            with (self.root / "slots" / f"slot_{slot}.lock").open("ab") as handle:
                if busy:
                    with self.assertRaises(BlockingIOError):
                        fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
                else:
                    fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)

    def finish(self, failed=(), status=None):
        done = {}
        outputs = {}
        for task, job in self.jobs.items():
            stdout, _ = job.communicate(timeout=15)
            row = read(self.root / "done" / f"{task}.json")
            self.assertEqual(job.returncode, int(task in failed or row["deploy_status"] == "failed"), stdout)
            done[task], outputs[task] = row, stdout
            self.assertEqual(row["ok"], task not in failed, row)
            self.assertIn("IS_LAST_CLEANUP=" + str(row["is_last_cleanup"]).lower(), stdout)
            self.assertIn("DEPLOY_STATUS=" + row["deploy_status"], stdout)
            if row["ok"]:
                self.assertEqual(Path(row["screenshot"]).read_bytes(), PNG)
                self.assertTrue(Path(row["log"]).is_file(), row)
                self.assertIn(task, row["summary"])
        last, = [task for task, row in done.items() if row["is_last_cleanup"]]
        if status is None:
            status = "deployed" if len(failed) < len(done) else "no_target"
        deployed = status == "deployed"
        self.assertEqual(done[last]["deploy_status"], status)
        self.assertEqual(sum(row["deployed"] for row in done.values()), int(deployed))
        self.assertEqual(done[last]["deployed"], deployed)
        for task, stdout in outputs.items():
            self.assertEqual(stdout.count(READY), int(deployed and task == last), stdout)
        if deployed:
            self.assertEqual(Path(done[last]["deploy_path"]), self.target)
            self.assertEqual(done[last]["deploy_sha256"], hashlib.sha256(self.target.read_bytes()).hexdigest())
        for folder in ["queue", "running", "active_sessions"]:
            self.assertFalse(list((self.root / folder).glob("*.json")), folder)
        self.assertFalse(list((self.root / "jars").glob("*.jar")))
        self.assertFalse((self.root / "candidate.json").exists())
        self.check_locks(busy=False)
        return done

    def test_unclaimed_reservation_cannot_steal_last_receipt(self):
        import fcntl
        self.submit("alone", hold=True)
        self.started("alone")
        slot = int(next(e["slot"] for e in self.events() if e["task"] == "alone"))
        with (self.root / "slots" / f"slot_{1-slot}.lock").open("ab") as reservation:
            fcntl.flock(reservation, fcntl.LOCK_EX | fcntl.LOCK_NB)
            self.release("alone")
            self.wait_until(lambda: any(e["event"] == "stop" for e in self.events()), "not closed")
            time.sleep(0.15)
            self.assertFalse((self.root / "done/alone.json").exists())
            self.assertEqual(self.target.read_bytes(), b"original")
        self.assertTrue(self.finish()["alone"]["deployed"])

    def test_finalizer_died_after_receipt(self):
        self.submit("already")
        self.finish()
        self.jobs.clear()
        # Reconstruct a SIGKILL after publishing done, before deleting the
        # candidate. A new preview must not overwrite a later installation.
        jar = self.root / "jars/old.jar"
        jar.write_bytes(self.jar.read_bytes())
        stale = dict(task_id="already", jar=str(jar), slot=0, submitted_ns=1,
                     profile={"TK017_MOCK_CLIENT": str(HERE)}, deploy_path=str(self.target),
                     jar_sha256=hashlib.sha256(jar.read_bytes()).hexdigest())
        publish(self.root / "running/already.json", stale)
        publish(self.root / "candidate.json", stale)
        self.target.write_bytes(b"later installation")
        self.submit("preview", deploy=False)
        self.finish(status="no_target")
        self.assertEqual(self.target.read_bytes(), b"later installation")

    def test_probe_marker(self):
        self.submit("multi", await_marker="first.done", timeout_seconds=1800, hold=True)
        self.started("multi")
        self.assertFalse((self.root / "done/multi.json").exists())
        self.release("multi")
        row = self.finish()["multi"]
        self.assertEqual([Path(x).name for x in row["extra_screenshots"]], ["multi.png"])
        self.assertEqual(Path(row["extra_screenshots"][0]).read_bytes(), PNG)

    def test_probe_early_ack(self):
        self.submit("early", await_marker="missing.done", early_ack=True)
        row = self.finish(failed=("early",))["early"]
        self.assertIn("before await_marker", row["summary"])

    def test_probe_validation(self):
        for scene in (dict(await_marker="../wrong.done"), dict(timeout_seconds=1800),
                      dict(await_marker="probe.done", timeout_seconds=1801)):
            self.submit("invalid", **scene)
            job = self.jobs.pop("invalid")
            stdout, _ = job.communicate(timeout=4)
            self.assertEqual(job.returncode, 2, stdout)
            self.assertIn("invalid scene", stdout)

    def test_four_submitters(self):
        # A and B occupy both slots. C and D must queue. D finishes before older B.
        self.submit("A", hold=True)
        self.started("A")
        self.submit("B", hold=True)
        self.started("B")
        alias = self.root / "same contents.jar"
        alias.write_bytes(self.jar.read_bytes())
        self.submit("C", jar=alias, hold=True)
        self.wait_until(lambda: any((self.root / "queue").glob("*_C.json")), "C not queued")
        self.submit("D", jar=self.other, hold=True)
        self.wait_until(lambda: any((self.root / "queue").glob("*_D.json")), "D not queued")
        self.check_locks(busy=True)
        self.assertTrue(all(p.poll() is None for p in self.jobs.values()))
        latest = self.other.read_bytes()
        # A rebuild of the source path after submission must not change the snapshot.
        self.other.write_bytes(b"unverified rebuild")
        self.release("A")
        self.started("C")
        self.release("C")
        self.started("D")
        self.release("D")
        self.wait_until(lambda: (self.root / "done/D.json").exists(), "D not completed")
        self.assertEqual(self.target.read_bytes(), b"original")

        # Keep the original inode open through handoff to detect in-place overwrites.
        invalid = []
        stop = threading.Event()

        def monitor():
            while not stop.wait(0.002):
                try:
                    if self.target.read_bytes() not in (b"original", latest):
                        invalid.append("partial or stale contents")
                        return
                except OSError as exc:
                    invalid.append(str(exc))
                    return

        with self.target.open("rb") as old:
            watcher = threading.Thread(target=monitor, daemon=True)
            watcher.start()
            try:
                self.release("B")
                done = self.finish()
            finally:
                stop.set()
                watcher.join()
            self.assertEqual(old.read(), b"original")
        self.assertFalse(invalid)
        self.assertEqual(self.target.read_bytes(), latest)
        self.assertTrue(done["B"]["is_last_cleanup"])
        self.assertEqual(done["B"]["deploy_task_id"], "D")
        self.assertEqual([done[t]["reused"] for t in "ABCD"], [False, False, True, False])
        active = {}
        runs = {}
        peak = 0
        for e in self.events():
            slot = e["slot"]
            if e["event"] == "start":
                self.assertNotIn(slot, active)
                active[slot] = e["pid"]
                peak = max(peak, len(active))
            elif e["event"] == "stop":
                self.assertEqual(active.pop(slot), e["pid"])
            else:
                self.assertNotIn(e["task"], runs)
                runs[e["task"]] = e
        self.assertEqual((peak, len(active)), (2, 0))
        self.assertEqual(runs["A"]["pid"], runs["C"]["pid"])
        self.assertEqual(runs["C"]["slot"], runs["D"]["slot"])
        self.assertNotEqual(runs["C"]["pid"], runs["D"]["pid"])
        self.assertEqual(runs["D"]["sha"], hashlib.sha256(latest).hexdigest())

    def test_vs_and_java_restart(self):
        self.submit("keeper", hold=True)
        self.started("keeper")
        for task, vs, mode in (("base", False, "hot_shader"), ("vs", True, "hot_shader"),
                               ("java", True, "java_restart")):
            self.submit(task, vs=vs, mode=mode)
            self.started(task)
        self.release("keeper")
        done = self.finish()
        runs = [e for e in self.events() if e["event"] == "run" and e["task"] != "keeper"]
        self.assertEqual([e["vs"] for e in runs], ["0", "1", "1"])
        self.assertEqual(len({e["slot"] for e in runs}), 1)
        self.assertEqual(len({e["pid"] for e in runs}), 3)
        self.assertFalse(any(row["reused"] for row in done.values()))

    def test_same_jar_ui_toggles_without_restart(self):
        self.submit("keeper", hold=True)
        self.started("keeper")
        for task in ("world", "ui", "back"):
            self.submit(task, ui=task == "ui")
            self.started(task)
        self.release("keeper")
        done = self.finish()
        runs = [e for e in self.events() if e["event"] == "run" and e["task"] != "keeper"]
        self.assertEqual([e["distance"] for e in runs], [4, 2, 4])
        self.assertEqual(len({e["pid"] for e in runs}), 1)
        self.assertTrue(done["ui"]["reused"] and done["back"]["reused"])

    def test_failed_newer_does_not_replace_verified(self):
        self.submit("good", hold=True)
        self.started("good")
        self.submit("bad", jar=self.other, fail=True)
        self.wait_until(lambda: (self.root / "done/bad.json").exists(), "failed ack stuck")
        self.release("good")
        self.finish(failed=["bad"])
        self.assertEqual(self.target.read_bytes(), self.jar.read_bytes())

    def test_client_crash_and_stale_lease(self):
        leases = self.root / "active_sessions"
        leases.mkdir()
        publish(leases / "dead.json", dict(task_id="dead", pid=99999999, updated=time.time()))
        publish(leases / "old.json", dict(task_id="old", pid=os.getpid(), updated=time.time() - 3600))
        self.submit("broken", crash=True)
        self.finish(failed=["broken"])
        self.assertEqual(self.target.read_bytes(), b"original")

    @unittest.skipUnless(hasattr(signal, "pidfd_send_signal"), "requires Linux pidfds")
    def test_worker_lost_while_client_holds_slot(self):
        self.submit("lost", hold=True)
        self.started("lost")
        pid = read(self.root / "running/lost.json")["worker_pid"]
        # Pin the pid first and only target a worker spawned inside this unique pool.
        fd = os.pidfd_open(pid)
        try:
            env = Path(f"/proc/{pid}/environ").read_bytes().split(b"\0")
            self.assertIn(f"TK017_POOL_ROOT={self.root}".encode(), env)
            self.assertIn(b"pool.py", Path(f"/proc/{pid}/cmdline").read_bytes())
            signal.pidfd_send_signal(fd, signal.SIGKILL)
        finally:
            os.close(fd)
        self.finish(failed=["lost"])
        self.assertEqual(self.target.read_bytes(), b"original")

    def test_missing_screenshot_is_not_success(self):
        self.submit("empty", no_image=True)
        self.finish(failed=["empty"])
        self.assertEqual(self.target.read_bytes(), b"original")

    def test_launch_budget_and_isolated_profile(self):
        from client import flags, forge_args, prepare
        for vs, ui, heap, gc in [(False, True, 1536, "Serial"), (True, False, 2560, "G1")]:
            self.assertEqual(flags(vs), ["-Xms512m", f"-Xmx{heap}m", f"-XX:+Use{gc}GC"])
            home = self.root / ("vs" if vs else "plain")
            game = home / "test"
            profile = home / "profiles" / ("vs2" if vs else "plain")
            world = profile / "world"
            world.mkdir(parents=True)
            (world / "level.dat").write_bytes(b"isolated")
            (world / "session.lock").touch()
            task = dict(vs2=vs, ui=ui, jar=self.jar, profile={"TK017_DRIVER": self.other})
            prepare(task, home, game)
            self.assertFalse((game / "saves/tk017/session.lock").exists())
            self.assertEqual((game / "mods/tk017-test.jar").read_bytes(), self.jar.read_bytes())
            self.assertIn("renderDistance:" + ("2" if ui else "4"), (game / "options.txt").read_text())
            for name in ("forge", "1.20.1"):
                d = home / "versions" / name
                d.mkdir(parents=True)
                publish(d / (name + ".json"), dict(libraries=[], mainClass="test",
                        arguments=dict(jvm=[], game=[]), assetIndex=dict(id="5")))
            args = forge_args(home, "forge", game, ["960","540","24"])
            for key, value in [("--width","960"),("--height","540"),("--gameDir",str(game)),
                               ("--quickPlaySingleplayer","tk017")]:
                self.assertEqual(args[args.index(key)+1], value)

    def test_player_already_online(self):
        (self.root / "player.online").touch()
        self.submit("busy")
        done = self.finish(failed={"busy"})
        self.assertIn("TK017_PLAYER_ACTIVE", done["busy"]["summary"])
        self.assertFalse(self.events())
        self.assertEqual(self.target.read_bytes(), b"original")

    def test_player_joins_both_slots(self):
        self.submit("one", hold=True)
        self.started("one")
        self.submit("two", hold=True)
        self.started("two")
        self.submit("queued")
        self.wait_until(lambda: list((self.root / "queue").glob("*.json")), "not queued")
        (self.root / "player.online").touch()
        done = self.finish(failed={"one", "two", "queued"})
        for result in done.values():
            self.assertIn("TK017_PLAYER_ACTIVE", result["summary"])
        self.assertEqual(sum(e["event"] == "start" for e in self.events()), 2)
        self.assertEqual(sum(e["event"] == "stop" for e in self.events()), 2)
        self.assertEqual(self.target.read_bytes(), b"original")

    def test_player_joins_before_deployment(self):
        self.submit("verified")
        def completed():
            path = self.root / "running/verified.json"
            return path.exists() and read(path).get("result", {}).get("ok")
        self.wait_until(completed, "not verified")
        (self.root / "player.online").touch()
        done = self.finish(status="failed")
        self.assertIn("TK017_PLAYER_ACTIVE", done["verified"]["deploy_error"])
        self.assertEqual(self.target.read_bytes(), b"original")
        self.assertFalse(list(self.target.parent.glob(".tk017-*.tmp")))

    def test_host_probe(self):
        from player_guard import PlayerGuard, PlayerBusy
        with patch("player_guard.subprocess.run") as probe:
            guard = PlayerGuard()
            guard.wsl = False
            guard.check(force=True)
            probe.assert_not_called()
            guard.wsl = True
            probe.return_value.stdout = b"IDLE\r\n"
            guard.check(force=True)
            guard.check()
            self.assertEqual(probe.call_count, 1)
            for status in (b"BUSY", b"", b"unknown"):
                probe.return_value.stdout = status
                with self.assertRaises(PlayerBusy):
                    guard.check(force=True)
            probe.side_effect = subprocess.TimeoutExpired("powershell", 6)
            with self.assertRaisesRegex(PlayerBusy, "TK017_PROBE_FAILED"):
                guard.check(force=True)

    def test_no_target_no_ready(self):
        self.submit("observe", deploy=False)
        self.finish(status="no_target")
        self.assertEqual(self.target.read_bytes(), b"original")

    def test_deployment_refused_no_ready(self):
        original = self.target
        self.target = self.root / "not-allowed.jar"
        self.target.symlink_to(original)
        self.submit("refused")
        self.finish(status="failed")
        self.assertTrue(self.target.is_symlink())
        self.assertEqual(original.read_bytes(), b"original")

    def test_mock_rejects_external_target(self):
        with tempfile.TemporaryDirectory(prefix="tk017-other-") as temp:
            external = Path(temp) / "untouched.jar"
            external.write_bytes(b"untouched")
            (self.root / "link").symlink_to(temp, target_is_directory=True)
            self.target = self.root / "link" / external.name
            self.submit("outside")
            job = self.jobs["outside"]
            stdout, _ = job.communicate(timeout=5)
            self.assertEqual(job.returncode, 2, stdout)
            self.assertNotIn(READY, stdout)
            self.assertEqual(self.events(), [])
            self.assertEqual(external.read_bytes(), b"untouched")


if __name__ == "__main__":
    if sys.argv[1:] == ["--mock-client"]:
        raise SystemExit(mock_client())
    unittest.main(verbosity=2)
