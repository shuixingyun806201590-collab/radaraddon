"""Line client for the Java training bridge. Responses stay on stdout; this process adds none."""
import subprocess
import threading


class LearnWorker:
    def __init__(self, process, timeout=2.0):
        self.process = process
        self.timeout = timeout
        self.seq = 1
        self.open = False

    @classmethod
    def start(cls, java, classpath, timeout=2.0):
        process = subprocess.Popen(
            [str(java), "-cp", str(classpath), "com.yourname.radaraddon.deadlystrike.learn.DsTrainBridge"],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        return cls(process, timeout)

    def command(self, line):
        if self.process.poll() is not None:
            raise RuntimeError("crashed")
        self.process.stdin.write(line + "\n")
        self.process.stdin.flush()
        box = []

        def read():
            box.append(self.process.stdout.readline())

        thread = threading.Thread(target=read)
        thread.start()
        thread.join(self.timeout)
        if thread.is_alive():
            self.process.kill()
            raise TimeoutError("learn worker")
        if not box or box[0] == "":
            raise RuntimeError("closed")
        return box[0].rstrip("\n")

    def reset(self, ship):
        line = self.command(f"reset {int(ship)} 1")
        self.open = line.startswith("ok")
        self.seq = 1
        return line

    def act(self, tick, action):
        line = self.command(f"act {self.seq} {int(tick)} {action}")
        if line.startswith("ok"):
            self.seq += 1
        return line

    def close(self):
        line = self.command("close")
        self.open = False
        return line

    def cancel(self):
        line = self.command("cancel")
        self.open = False
        return line

    def stop(self):
        if self.process.poll() is None:
            self.process.kill()
        self.process.wait(timeout=5)
