"""No game startup. Run with the Forge VS beta.10 jar and a JDK 17+.
--classpath needs Kotlin stdlib, fastutil, JOML and Guava from the test runtime.
VS's own nested dependencies are unpacked temporarily.
"""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[3]
SOURCE = ROOT / "src/main/java/com/yourname/radaraddon/vs2/CombatHullTickets.java"
EXPECTED_SHA1 = "967582ebe64132988052626b22c2305b4fc0733f"
STUBS = {
    "net/minecraft/core/BlockPos": """
public record BlockPos(int x, int y, int z) {}
""",
    "net/minecraft/world/level/ChunkPos": """
public final class ChunkPos {
    public final int x, z;
    public ChunkPos(long key) { x = (int) key; z = (int) (key >>> 32); }
    public long toLong() { return ((long) z << 32) | (x & 0xffffffffL); }
    public int getMiddleBlockX() { return (x << 4) + 8; }
    public int getMiddleBlockZ() { return (z << 4) + 8; }
}
""",
    "net/minecraft/server/level/TicketType": """
public record TicketType<T>(int timeout) {
    public static <T> TicketType<T> create(String name, java.util.Comparator<T> order, int timeout) {
        return new TicketType<T>(timeout);
    }
}
""",
    "net/minecraft/server/level/ServerLevel": """
public final class ServerLevel {
    public String dimension = "arena";
    public long now;
    public int emptyResets;
    public boolean serverThread = true;
    private final ServerChunkCache cache = new ServerChunkCache(this);
    public ServerLevel getServer() { return this; }
    public boolean isSameThread() { return serverThread; }
    public long getGameTime() { return now; }
    public ServerChunkCache getChunkSource() { return cache; }
    public java.util.List<Object> players() { return java.util.List.of(); }
    public void resetEmptyTime() { emptyResets++; }
}
""",
    "net/minecraft/server/level/ServerChunkCache": """
import java.util.*;
import net.minecraft.world.level.ChunkPos;

public final class ServerChunkCache {
    public record Owner(long pos, Object value) {}
    public final Map<Owner, Long> expiry = new HashMap<>();
    private final ServerLevel level;
    public ServerChunkCache(ServerLevel level) { this.level = level; }
    public <T> void addRegionTicket(TicketType<T> type, ChunkPos pos, int radius, T value) {
        if (radius != 2 || type.timeout() <= 0) throw new AssertionError("ticket level or expiry");
        expiry.put(new Owner(pos.toLong(), value), level.now + type.timeout());
    }
    public <T> void removeRegionTicket(TicketType<T> type, ChunkPos pos, int radius, T value) {
        expiry.remove(new Owner(pos.toLong(), value));
    }
}
""",
    "com/yourname/radaraddon/vs2/VsPhysics": """
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.valkyrienskies.core.impl.game.ships.ShipData;

public final class VsPhysics {
    public static long shipId(Object ship) { return ((ShipData) ship).getId(); }
    public static boolean isShipInDimension(ServerLevel level, Object ship) {
        return level.dimension.equals(((ShipData) ship).getChunkClaimDimension());
    }
    public static boolean inChunkClaim(Object ship, int x, int z) {
        return ((ShipData) ship).getChunkClaim().contains(x,z);
    }
    public static boolean isShipyardBlock(ServerLevel level, BlockPos pos) {
        return (pos.z() >> 12) >= 3000 && (pos.z() >> 12) < 7001;
    }
    public static long[] activeChunks(Object ship) {
        List<Long> keys = new ArrayList<>();
        ((ShipData) ship).getActiveChunksSet().forEach((x,z) -> keys.add(((long) z << 32) | (x & 0xffffffffL)));
        return keys.stream().mapToLong(Long::longValue).toArray();
    }
}
""",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("vs_jar", type=Path)
    parser.add_argument("--classpath", required=True)
    args = parser.parse_args()
    vs_jar = args.vs_jar.resolve()
    if hashlib.sha1(vs_jar.read_bytes()).hexdigest() != EXPECTED_SHA1:
        parser.error("expected official VS 1.20.1 Forge 2.3.0-beta.10")
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        with zipfile.ZipFile(vs_jar) as jar:
            for entry in jar.namelist():
                if entry.startswith("META-INF/jars/") and entry.endswith(".jar"):
                    (work / Path(entry).name).write_bytes(jar.read(entry))
        inputs = [SOURCE]
        for name, body in STUBS.items():
            path = work / (name + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            package = name[:name.rindex("/")].replace("/", ".")
            path.write_text(f"package {package};\n{body}", encoding="utf-8")
            inputs.append(path)
        probe = work / "CombatHullTicketProbe.java"
        shutil.copyfile(Path(__file__).with_name("CombatHullTicketProbe.java.txt"), probe)
        dependencies = [work, vs_jar, *work.glob("*.jar")]
        for entry in args.classpath.split(os.pathsep):
            entry = Path(entry)
            dependencies.extend(entry.parent.glob("*.jar") if entry.name == "*" else [entry])
        cp = os.pathsep.join(map(str, dependencies))
        subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options",
                        "-d", work, "-cp", cp, *inputs, probe], check=True)
        subprocess.run(["java", "-ea", "-cp", cp, "CombatHullTicketProbe"], check=True)


if __name__ == "__main__":
    main()
