"""Test the real dispatch and ghost-mine packet against an isolated Forge environment."""
from pathlib import Path
import os
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
NETWORK = ROOT / "src/main/java/com/yourname/radaraddon/network"
ENV = dict(os.environ, JAVA_TOOL_OPTIONS="-Xmx300m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8")
CHECK = "com.yourname.radaraddon.network.DispatchCheck"

STUBS = {
    "net.minecraftforge.api.distmarker.Dist": "public enum Dist { CLIENT, DEDICATED_SERVER }",
    "net.minecraftforge.fml.loading.FMLEnvironment": """
        import net.minecraftforge.api.distmarker.Dist;
        public class FMLEnvironment { public static Dist dist = Dist.DEDICATED_SERVER; }""",
    "org.apache.logging.log4j.LogManager": """
        public class LogManager { public static Logger getLogger() { return new Logger(); } }""",
    "org.apache.logging.log4j.Logger": """
        public class Logger {
            public static int errors;
            public void error(String msg, Object owner, Object name, Object cause) {
                assert cause instanceof Throwable;
                errors++;
            }
        }""",
    "net.minecraftforge.network.NetworkEvent": """
        public class NetworkEvent {
            public static class Context {
                public Runnable pending;
                public boolean handled;
                public void enqueueWork(Runnable task) { pending = task; }
                public void setPacketHandled(boolean b) { handled = b; }
            }
        }""",
    "net.minecraft.network.FriendlyByteBuf": """
        public class FriendlyByteBuf {
            public void writeVarInt(int n) {} public void writeByte(int b) {} public void writeFloat(float f) {}
            public int readVarInt() { return 0; } public byte readByte() { return 0; } public float readFloat() { return 0; }
        }""",
    "com.yourname.radaraddon.minefield.GhostMine": """
        public class GhostMine { public GhostMineKind kind; public int id; public double x,y,z; public float yaw; }""",
    "com.yourname.radaraddon.minefield.GhostMineKind": """
        public class GhostMineKind { public byte id; public static GhostMineKind byId(byte b) { return null; } }""",
}


def write_java(temp, name, code):
    package, _, cls = name.rpartition(".")
    file = temp / (cls + ".java")
    file.write_text(f"package {package};\n{code}", encoding="utf-8")
    return file


def probe(baseline=None):
    with tempfile.TemporaryDirectory() as temp:
        temp = Path(temp)
        dispatch = NETWORK / "SafeClientDispatch.java"
        if baseline:
            path = dispatch.relative_to(ROOT).as_posix()
            dispatch = temp / dispatch.name
            dispatch.write_bytes(subprocess.check_output(["git", "show", f"{baseline}:{path}"], cwd=ROOT))
        stubs = [write_java(temp, name, body) for name, body in STUBS.items()]
        javac = ["javac", "-proc:none", "--release", "17", "-encoding", "UTF-8", "-classpath", temp, "-d", temp]
        java = ["java", "-ea", "-classpath", temp, CHECK]
        subprocess.run([*javac, dispatch, NETWORK / "GhostMineSyncPacket.java", HERE / "DispatchCheck.java", *stubs],
                       check=True, env=ENV)
        # Neither the source nor the class file for the client hooks exists for this launch.
        subprocess.run([*java, "server"], check=True, env=ENV)
        hooks = write_java(temp, "com.yourname.radaraddon.client.ClientPacketHooks", """
            import com.yourname.radaraddon.network.DispatchCheck;
            import com.yourname.radaraddon.network.GhostMineSyncPacket;
            public class ClientPacketHooks {
                static { DispatchCheck.initialized++; }
                public static void ghostMines(GhostMineSyncPacket p) { DispatchCheck.delivered++; }
                public static void select(String s) { DispatchCheck.selected = 10; }
        """ + "".join(f"public static void slot{i}(Object o) {{ DispatchCheck.selected = {i}; }}\n"
                     for i in range(300)) + "}")
        subprocess.run([*javac, hooks], check=True, env=ENV)
        subprocess.run([*java, baseline or "candidate"], check=True, env=ENV)


if __name__ == "__main__":
    probe(sys.argv[1] if len(sys.argv) > 1 else "1c8889a4d")
    probe()
