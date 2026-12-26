"""Compile the production PCM mixer, then decode its test WAV with FFmpeg."""
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from assemble_cut import executable


def main():
    pcm = HERE.parents[2] / "src/main/java/com/yourname/radaraddon/client/director/DirectorPcm.java"
    with tempfile.TemporaryDirectory() as tmp:
        target = Path(tmp) / "test.wav"
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", tmp,
                        pcm, HERE / "AudioSelfTest.java"], check=True)
        subprocess.run(["java", "-cp", tmp, "com.yourname.radaraddon.client.director.AudioSelfTest",
                        target], check=True)
        raw = subprocess.check_output([executable(), "-nostdin", "-v", "error", "-i", target,
                                       "-map", "0:a", "-f", "s16le", "-"])
        if len(raw) != 48000 or not any(raw) or raw != target.read_bytes()[44:]:
            raise AssertionError("FFmpeg did not recover the original mono samples")
        print("FFmpeg round trip: 24,000 samples, byte-for-byte PCM match")


if __name__ == "__main__":
    main()
