"""One slot's private Forge test installation. No access to the player's saves."""
import ctypes
import json
import os
from pathlib import Path
import re
import select
import signal
import shutil
import subprocess
import sys
import time
import uuid

from player_guard import PlayerBusy


def atomic(path, data):
    tmp = path.with_name(path.name + "." + uuid.uuid4().hex + ".tmp")
    tmp.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    os.replace(tmp, path)


def flags(vs2):
    return ["-Xms512m", "-Xmx2560m", "-XX:+UseG1GC"] if vs2 else [
        "-Xms512m", "-Xmx1536m", "-XX:+UseSerialGC"]


def forge_args(home, name, game, size):
    # Same offline bootstrap as airc/realvs/launch.py.txt, without a shell,
    # launcher-provided heap arguments, player credentials or a shared gameDir.
    versions = home / "versions"
    forge = json.loads((versions / name / (name + ".json")).read_text())
    mc = json.loads((versions / "1.20.1/1.20.1.json").read_text())
    libs = home / "libraries"
    cp = {}
    for lib in forge["libraries"] + mc["libraries"]:
        rules = lib.get("rules", [])
        allowed = not rules
        for rule in rules:
            if rule.get("os", {}).get("name", "linux") == "linux":
                allowed = rule["action"] == "allow"
        artifact = lib.get("downloads", {}).get("artifact")
        if allowed and artifact:
            cp[str(libs / artifact["path"])] = None
    cp[str(versions / name / (name + ".jar"))] = None
    jvm = [v.replace("${library_directory}", str(libs)).replace("${classpath_separator}", ":")
            .replace("${version_name}", name) for v in forge["arguments"]["jvm"]]
    if any(v.startswith(("-Xmx", "-Xms", "-XX:", "@")) for v in jvm):
        raise ValueError("Unexpected JVM overrides in Forge manifest")
    return [*jvm, "-cp", ":".join(cp), forge["mainClass"], "--username", "Tester",
            "--version", name, "--gameDir", str(game), "--assetsDir", str(home / "assets"),
            "--assetIndex", mc["assetIndex"]["id"], "--uuid", "00000000000000000000000000000001",
            "--accessToken", "0", "--userType", "legacy", "--versionType", "release",
            "--width", size[0], "--height", size[1], "--quickPlaySingleplayer", "tk017",
            *forge["arguments"]["game"]]


def prepare(task, home, game):
    profile = home / "profiles" / ("vs2" if task["vs2"] else "plain")
    driver = Path(task["profile"]["TK017_DRIVER"])
    world = profile / "world"
    if not (world / "level.dat").is_file() or not driver.is_file():
        raise FileNotFoundError(f"Prepare test world {world} and driver {driver} per TK-017")
    for sub in ("mods", "config", "defaultconfigs"):
        if (profile / sub).is_dir():
            shutil.copytree(profile / sub, game / sub)
    shutil.copytree(world, game / "saves/tk017", ignore=shutil.ignore_patterns("session.lock"))
    mods = game / "mods"
    mods.mkdir(exist_ok=True)
    for source, name in ((driver, "tk017-driver.jar"), (task["jar"], "tk017-test.jar")):
        if (mods / name).exists():
            raise ValueError(f"Remove previous {name} from profile")
        shutil.copyfile(source, mods / name)
    distance = 2 if task["ui"] else 4
    pack = game / "resourcepacks/tk017"
    pack.mkdir(parents=True)
    atomic(pack / "pack.mcmeta", {"pack": {"pack_format": 15, "description": "TK-017"}})
    (game / "options.txt").write_text(
        f'version:3465\nrenderDistance:{distance}\nsimulationDistance:5\n'
        'resourcePacks:["vanilla","mod_resources","file/tk017"]\n'
        'onboardAccessibility:false\nshowAutosaveIndicator:false\n', encoding="utf-8")


def exit_with_worker():
    # Linux only, single-threaded worker. An abnormal worker exit must not
    # strand Xvfb or a hung bootstrap JVM that has not yet loaded our driver.
    parent = os.getppid()
    if ctypes.CDLL(None).prctl(1, signal.SIGTERM, 0, 0, 0) != 0 or os.getppid() != parent:
        os._exit(1)


def stop_owned(proc, timeout):
    if proc is None:
        return
    try:
        proc.wait(timeout=timeout)
    except subprocess.TimeoutExpired:
        proc.terminate()
        try:
            proc.wait(timeout=10)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait()


class Client:
    def __init__(self, root, slot, lock_fd):
        self.root, self.slot, self.lock_fd = Path(root).resolve(), slot, lock_fd
        self.cmd = self.root / f"slot_{slot}_cmd.json"
        self.ack = self.root / f"slot_{slot}_ack.json"
        self.proc = self.display = self.path = None
        self.mock = None

    def alive(self):
        return self.proc is not None and self.proc.poll() is None

    def _screen(self, size, log):
        read, write = os.pipe()
        try:
            try:
                self.display = subprocess.Popen(
                    ["Xvfb", "-displayfd", str(write), "-screen", "0", size, "-nolisten", "tcp"],
                    preexec_fn=exit_with_worker, pass_fds=(write,), stdout=log, stderr=subprocess.STDOUT)
            finally:
                os.close(write)
            if not select.select([read], [], [], 10)[0]:
                raise TimeoutError("Xvfb did not become ready")
            return ":" + str(int(os.read(read, 32)))
        finally:
            os.close(read)

    def start(self, task, guard):
        if self.proc is not None:
            raise RuntimeError("Close the current client before restarting")
        profile = task["profile"]
        self.mock = profile.get("TK017_MOCK_CLIENT")
        self.id = uuid.uuid4().hex
        self.path = self.root / "clients" / self.id
        self.shots = self.path / "shots"
        self.shots.mkdir(parents=True)
        self.log = self.path / "console.log"
        self.cold, self.pack, self.offset = True, False, 0
        env = os.environ.copy()
        for key in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS"):
            env.pop(key, None)
        env.update(LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="2",
                   TK017_POOL_ROOT=str(self.root), TK017_SLOT=str(self.slot), TK017_CLIENT_ID=self.id,
                   TK017_JAR_SHA256=task["jar_sha256"], TK017_VS2=str(int(task["vs2"])))
        size = task["resolution"]
        try:
            if not re.fullmatch(r"[1-9]\d{1,4}x[1-9]\d{1,4}x24", size):
                raise ValueError("Expected WIDTHxHEIGHTx24")
            with self.log.open("wb") as log:
                if self.mock:
                    args = [sys.executable, self.mock, "--mock-client"]
                else:
                    home = Path(profile["TK017_HOME"]).resolve()
                    prepare(task, home, self.path)
                    args = [profile["TK017_JAVA"], *flags(task["vs2"]),
                            f"-Dtk017.root={self.root}", f"-Dtk017.slot={self.slot}",
                            f"-Dtk017.clientId={self.id}", f"-Dtk017.workerPid={os.getpid()}",
                            *forge_args(home, profile["TK017_VERSION"],
                                        self.path, size.split("x"))]
                    # Closing the prior JVM and preparing the test world may take seconds.
                    guard.check()
                    env["DISPLAY"] = self._screen(size, log)
                self.proc = subprocess.Popen(args, env=env, stdin=subprocess.DEVNULL,
                    stdout=log, stderr=subprocess.STDOUT, cwd=self.path, pass_fds=(self.lock_fd,),
                    preexec_fn=None if self.mock else exit_with_worker)
        except BaseException:
            self.close()
            raise

    def _resources(self, scene):
        source = scene.pop("resource_pack", None)
        if self.mock or not (source or self.pack):
            return
        pack = self.path / "resourcepacks/tk017"
        # Each task supplies the complete overlay. Never write to a source pack.
        if source:
            src = Path(source)
            if not src.is_absolute() or not (src / "assets").is_dir():
                raise ValueError("resource_pack must be an absolute directory containing assets")
            shutil.copytree(src / "assets", pack / "next")
        if (pack / "assets").is_dir():
            shutil.rmtree(pack / "assets")
        if source:
            (pack / "next").rename(pack / "assets")
        self.pack = bool(source)
        scene["reload_resources"] = True

    def _probe_shots(self):
        directory = self.path / "screenshots"
        if directory.is_symlink():
            raise ValueError("Invalid probe screenshot directory")
        stamps = {}
        for path in directory.glob("*.png"):
            if not path.is_symlink() and path.is_file():
                st = path.stat()
                stamps[path] = (st.st_ino, st.st_mtime_ns, st.st_size)
        return stamps

    def run(self, task, guard):
        token = uuid.uuid4().hex
        shot = self.shots / (token + ".png")
        out = Path(task["out"])
        out.mkdir(parents=True, exist_ok=True)
        dest, trace = (out / (task["task_id"] + suffix) for suffix in (".png", ".log"))
        result = dict(ok=False, screenshot="", log=str(trace), client_id=self.id)
        try:
            scene = dict(task["scene"])
            scene["render_distance"] = 2 if task["ui"] else 4
            marker = self.path / scene["await_marker"] if "await_marker" in scene else None
            if marker is not None:
                if marker.is_symlink() or marker.exists():
                    raise ValueError("Stale await_marker, use a unique filename per task")
                before = self._probe_shots()
            self._resources(scene)
            atomic(self.cmd, dict(action="run", id=token, client_id=self.id, task_id=task["task_id"],
                                  scene=scene, screenshot=str(shot)))
            deadline = time.monotonic() + scene.get("timeout_seconds", 420 if self.cold else 90)
            while self.alive():
                guard.check()
                if time.monotonic() >= deadline:
                    raise TimeoutError("Timed out waiting for driver receipt")
                if self.ack.exists():
                    reply = json.loads(self.ack.read_text(encoding="utf-8"))
                    if reply.get("id") == token and reply.get("client_id") == self.id:
                        self.cold = False
                        if reply.get("ok") is not True:
                            raise RuntimeError(reply.get("summary", "driver failed"))
                        if marker is not None:
                            if marker.is_symlink() or not marker.is_file():
                                raise RuntimeError("Driver acknowledged before await_marker")
                            result["extra_screenshots"] = []
                            archive = out / (task["task_id"] + "-screenshots")
                            for path, stamp in sorted(self._probe_shots().items()):
                                if before.get(path) == stamp:
                                    continue
                                if not result["extra_screenshots"]:
                                    archive.mkdir()
                                shutil.copyfile(path, archive / path.name)
                                result["extra_screenshots"].append(str(archive / path.name))
                        if scene.get("grab_screenshot", True):
                            with shot.open("rb") as stream:
                                if stream.read(8) != b"\x89PNG\r\n\x1a\n":
                                    raise ValueError("Missing PNG signature")
                            tmp = dest.with_suffix("." + token + ".tmp")
                            shutil.copyfile(shot, tmp)
                            os.replace(tmp, dest)
                            result["screenshot"] = str(dest)
                        result.update(ok=True, summary=reply.get("summary", "complete"))
                        return result
                time.sleep(.05)
            raise RuntimeError(f"Client exited {self.proc.returncode} before completion")
        except PlayerBusy:
            raise
        except Exception as error:
            result["summary"] = str(error)
            return result
        finally:
            with self.log.open("rb") as src, trace.open("wb") as dst:
                src.seek(self.offset)
                shutil.copyfileobj(src, dst)
                self.offset = src.tell()

    def close(self, timeout=30):
        try:
            if self.alive():
                atomic(self.cmd, dict(action="shutdown", id=uuid.uuid4().hex, client_id=self.id))
        finally:
            stop_owned(self.proc, timeout)
            stop_owned(self.display, 0)
            self.proc = self.display = None
            if self.path and self.path.parent == self.root / "clients" and self.path.is_dir():
                shutil.rmtree(self.path)
            self.path = None
