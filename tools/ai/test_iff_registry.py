"""Compile the real IffRegistry and IffSavedData against level/save stubs.

Run: python tools/ai/test_iff_registry.py
Cases 1-9 are the card. The source scan fails if any player-write, adopt, or clear path is missing.
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src" / "main" / "java"

SITES = [
    # PL-008 D3a: the search radar's IFF code lives in RadarSetState (field `set`); same write sites, same semantics
    ("block/entity/SearchRadarBlockEntity.java",
     'IffRegistry.setByPlayer(sl, sid, set.iffCode, "searchradar@ship="'),
    ("block/entity/SearchRadarBlockEntity.java",
     'IffRegistry.adopt(sl, id, set.iffCode, "searchradar@ship="'),
    ("block/entity/TrackingRadarBlockEntity.java",
     'IffRegistry.setByPlayer(sl, sid, this.iffCode, "trackingradar@ship="'),
    ("block/entity/TrackingRadarBlockEntity.java",
     'IffRegistry.adopt(sl, id, iffCode, "trackingradar@ship="'),
    ("block/entity/CiwsBlockEntity.java",
     'IffRegistry.setByPlayer(sl, sid, this.iffCode, "ciws@ship="'),
    ("block/entity/CiwsBlockEntity.java",
     'IffRegistry.adopt(sl, id, iffCode, "ciws@ship="'),
    ("block/entity/AirborneRadarBlockEntity.java",
     'IffRegistry.setByPlayer(sl, sid, this.iffCode, "airborneradar@ship="'),
    ("block/entity/AirborneRadarBlockEntity.java",
     'IffRegistry.adopt(sl, id, iffCode, "airborneradar@ship="'),
    ("navalfc/NavalFcActions.java",
     'IffRegistry.setByPlayer(sl, own, code, "navalfc@ship="'),
    ("navalfc/NavalFcSlewBridgeInner.java",
     'board.iffCode = IffRegistry.adopt(sl, shipId, board.iffCode, "navalfc@ship="'),
    ("navalfc/NavalFcSlewBridgeInner.java",
     'board.iffCode = NavalFcIffSync.adoptOnFire(sl, own, board.iffCode)'),
    ("radionet/RadioStationPublish.java",
     'IffRegistry.setByPlayer(sl, shipId, c, "radiostation@ship="'),
    ("wingman/DroneStationBlockEntity.java",
     "IffRegistry.setTransient(sl, cid, this.iffCode)"),
    ("radionet/TacticalRadioBlockEntity.java",
     'IffRegistry.adopt(sl, id, iffCode, "tacticalradio@ship="'),
    ("radionet/TacticalRadioBlockEntity.java",
     'IffRegistry.setByPlayer(sl, id, iffCode, "tacticalradio@ship="'),
]

CLAMP = """    public static int clamp(int code) {
        if (code < CODE_MIN) return CODE_MIN;
        return Math.min(CODE_MAX, code);
    }"""

FRIEND = """    public static boolean isFriend(ServerLevel level, long ownShipId, long otherShipId) {
        if (ownShipId == 0L || otherShipId == 0L || ownShipId == otherShipId) return false;
        int a = get(level, ownShipId);
        int b = get(level, otherShipId);
        if (a != 0 && a == b) return true;
        return TaovAllyIff.isAlly(level, ownShipId, otherShipId);
    }"""

STUBS = {
    "org/jetbrains/annotations/Nullable.java": """package org.jetbrains.annotations;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
@Retention(RetentionPolicy.RUNTIME)
public @interface Nullable {}
""",
    "net/minecraft/nbt/Tag.java": """package net.minecraft.nbt;
public abstract class Tag {
    public static final int TAG_COMPOUND = 10;
    public abstract Tag copy();
}
""",
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt;
import java.util.HashMap;
import java.util.Map;
public class CompoundTag extends Tag {
    private final Map<String, Object> values = new HashMap<>();
    public void put(String k, Tag v) { values.put(k, v); }
    public void putInt(String k, int v) { values.put(k, v); }
    public void putLong(String k, long v) { values.put(k, v); }
    public void putString(String k, String v) { values.put(k, v); }
    public int getInt(String k) { return values.get(k) instanceof Number n ? n.intValue() : 0; }
    public long getLong(String k) { return values.get(k) instanceof Number n ? n.longValue() : 0L; }
    public String getString(String k) { return values.get(k) instanceof String s ? s : ""; }
    public boolean contains(String k) { return values.containsKey(k); }
    public ListTag getList(String k, int type) {
        return values.get(k) instanceof ListTag list ? list : new ListTag();
    }
    public CompoundTag copy() {
        CompoundTag out = new CompoundTag();
        for (Map.Entry<String, Object> e : values.entrySet()) {
            Object v = e.getValue();
            out.values.put(e.getKey(), v instanceof Tag t ? t.copy() : v);
        }
        return out;
    }
}
""",
    "net/minecraft/nbt/ListTag.java": """package net.minecraft.nbt;
import java.util.ArrayList;
import java.util.List;
public class ListTag extends Tag {
    private final List<Tag> values = new ArrayList<>();
    public boolean add(Tag t) { return values.add(t); }
    public int size() { return values.size(); }
    public CompoundTag getCompound(int i) { return (CompoundTag) values.get(i); }
    public ListTag copy() {
        ListTag out = new ListTag();
        for (Tag t : values) out.add(t.copy());
        return out;
    }
}
""",
    "net/minecraft/world/level/saveddata/SavedData.java": """package net.minecraft.world.level.saveddata;
import net.minecraft.nbt.CompoundTag;
public abstract class SavedData {
    public boolean dirty;
    public void setDirty() { dirty = true; }
    public abstract CompoundTag save(CompoundTag tag);
}
""",
    "net/minecraft/world/level/storage/DimensionDataStorage.java": """package net.minecraft.world.level.storage;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;
public class DimensionDataStorage {
    private final Map<String, SavedData> live = new HashMap<>();
    private final Map<String, CompoundTag> stored = new HashMap<>();
    @SuppressWarnings("unchecked")
    public <T extends SavedData> T computeIfAbsent(Function<CompoundTag, T> load, Supplier<T> create, String key) {
        SavedData have = live.get(key);
        if (have != null) return (T) have;
        CompoundTag tag = stored.get(key);
        T created = tag == null ? create.get() : load.apply(tag.copy());
        live.put(key, created);
        return created;
    }
    public CompoundTag export(String key) {
        SavedData data = live.get(key);
        CompoundTag tag = data == null ? stored.get(key) : data.save(new CompoundTag());
        if (tag == null) return null;
        CompoundTag copy = tag.copy();
        stored.put(key, copy.copy());
        return copy;
    }
    public void importTag(String key, CompoundTag tag) {
        live.remove(key);
        stored.put(key, tag == null ? new CompoundTag() : tag.copy());
    }
}
""",
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
public class Level {}
""",
    "net/minecraft/resources/ResourceKey.java": """package net.minecraft.resources;
public final class ResourceKey<T> {
    private final String id;
    private ResourceKey(String id) { this.id = id; }
    public static <T> ResourceKey<T> create(String id) { return new ResourceKey<>(id); }
    public boolean equals(Object o) { return o instanceof ResourceKey<?> other && id.equals(other.id); }
    public int hashCode() { return id.hashCode(); }
    public String toString() { return id; }
}
""",
    "net/minecraft/server/level/ServerPlayer.java": """package net.minecraft.server.level;
public class ServerPlayer {
    public final String name;
    public ServerPlayer(String name) { this.name = name; }
    public String getScoreboardName() { return name; }
}
""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.DimensionDataStorage;
public class ServerLevel {
    private final ResourceKey<Level> dim;
    private final DimensionDataStorage storage = new DimensionDataStorage();
    public long time = 1000L;
    public ServerLevel(ResourceKey<Level> dim) { this.dim = dim; }
    public ResourceKey<Level> dimension() { return dim; }
    public DimensionDataStorage getDataStorage() { return storage; }
    public long getGameTime() { return time; }
}
""",
    "com/yourname/radaraddon/debug/AgentDebugLog.java": """package com.yourname.radaraddon.debug;
import java.util.ArrayList;
import java.util.List;
public final class AgentDebugLog {
    public static final List<String> LINES = new ArrayList<>();
    public static void info(String cat, String loc, String msg, String dataJson) {
        LINES.add(msg == null ? "" : msg);
    }
    public static void clear() { LINES.clear(); }
    private AgentDebugLog() {}
}
""",
    "com/yourname/radaraddon/compat/taov/TaovAllyIff.java": """package com.yourname.radaraddon.compat.taov;
import net.minecraft.server.level.ServerLevel;
public final class TaovAllyIff {
    public static boolean isAlly(ServerLevel level, long ownShipId, long otherShipId) { return false; }
    private TaovAllyIff() {}
}
""",
    "com/yourname/radaraddon/IffShipDevices.java": """package com.yourname.radaraddon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
public final class IffShipDevices {
    public static void notifyIfDiffer(ServerLevel level, long ship, int code, ServerPlayer player) {}
    private IffShipDevices() {}
}
""",
}

HARNESS = r"""
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.IffSavedData;
import com.yourname.radaraddon.debug.AgentDebugLog;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public class IffRegistryHarness {
    static int failed;

    static void check(String name, boolean ok) {
        if (ok) {
            System.out.println("PASS " + name);
        } else {
            System.out.println("FAIL " + name);
            failed++;
        }
    }

    static ServerLevel fresh() {
        ServerLevel level = new ServerLevel(ResourceKey.create("minecraft:overworld"));
        IffRegistry.clearDimension(level.dimension());
        AgentDebugLog.clear();
        level.time = 1000L;
        return level;
    }

    static int conflicts() {
        int n = 0;
        for (String line : AgentDebugLog.LINES) if (line.contains("conflict")) n++;
        return n;
    }

    static void roundTrip(ServerLevel from, ServerLevel to) {
        CompoundTag tag = from.getDataStorage().export("radaraddon_iff");
        IffRegistry.clearDimension(from.dimension());
        if (tag != null) to.getDataStorage().importTag("radaraddon_iff", tag);
    }

    public static void main(String[] args) {
        case1();
        case2();
        case3();
        case4();
        case5();
        case6();
        case7();
        case8();
        case9();
        caseFire();
        if (failed != 0) {
            System.out.println("FAILED " + failed);
            System.exit(1);
        }
        System.out.println("ALL PASS 9");
        System.out.println("PASS fire path adoptOnFire");
    }

    static void case1() {
        ServerLevel a = fresh();
        IffRegistry.setByPlayer(a, 42L, 1234, "ciws@ship=42", null);
        CompoundTag tag = a.getDataStorage().export("radaraddon_iff");
        boolean nbt = tag != null && tag.getInt("v") == 1;
        ListTag ships = tag == null ? null : tag.getList("ships", 10);
        nbt = nbt && ships != null && ships.size() == 1;
        if (nbt) {
            CompoundTag row = ships.getCompound(0);
            nbt = row.getLong("id") == 42L && row.getInt("code") == 1234
                    && "ciws@ship=42".equals(row.getString("src")) && row.getLong("t") == 1000L;
        }
        ServerLevel b = new ServerLevel(ResourceKey.create("minecraft:overworld"));
        roundTrip(a, b);
        check("1", nbt && IffRegistry.get(b, 42L) == 1234);
    }

    static void case2() {
        ServerLevel level = fresh();
        IffRegistry.setByPlayer(level, 7L, 1234, "radio@ship=7", null);
        int got = IffRegistry.adopt(level, 7L, 0, "tacticalradio@ship=7");
        check("2", got == 1234 && IffRegistry.get(level, 7L) == 1234 && conflicts() == 0);
    }

    static void case3() {
        ServerLevel level = fresh();
        IffRegistry.setByPlayer(level, 7L, 1234, "ciws@ship=7", null);
        int first = IffRegistry.adopt(level, 7L, 5678, "searchradar@ship=7");
        int mid = conflicts();
        int second = IffRegistry.adopt(level, 7L, 5678, "searchradar@ship=7");
        check("3", first == 1234 && second == 1234 && IffRegistry.get(level, 7L) == 1234
                && mid == 1 && conflicts() == 1);
    }

    static void case4() {
        ServerLevel level = fresh();
        IffRegistry.setByPlayer(level, 9L, 4321, "navalfc@ship=9", null);
        boolean ok = true;
        for (int i = 0; i < 10; i++) {
            if (Boolean.getBoolean("iff.forceWrite")) {
                IffRegistry.setByPlayer(level, 9L, 1111, "navalfc@ship=9", null);
            } else {
                int got = IffRegistry.adopt(level, 9L, 1111, "navalfc@ship=9");
                if (got != 4321) ok = false;
            }
        }
        check("4", ok && IffRegistry.get(level, 9L) == 4321);
    }

    static void case5() {
        ServerLevel level = fresh();
        int wrote = IffRegistry.adopt(level, 3L, 9999, "searchradar@ship=3");
        check("5", wrote == 9999 && IffRegistry.get(level, 3L) == 9999);
    }

    static void case6() {
        ServerLevel level = fresh();
        IffRegistry.setTransient(level, 88L, 5555);
        CompoundTag tag = level.getDataStorage().export("radaraddon_iff");
        boolean absent = true;
        if (tag != null) {
            ListTag ships = tag.getList("ships", 10);
            for (int i = 0; i < ships.size(); i++) {
                if (ships.getCompound(i).getLong("id") == 88L) absent = false;
            }
        }
        check("6", IffRegistry.get(level, 88L) == 5555 && absent);
    }

    static void case7() {
        ServerLevel level = fresh();
        IffRegistry.setByPlayer(level, 5L, 2468, "ciws@ship=5", null);
        IffRegistry.clearDimension(level.dimension());
        check("7", IffRegistry.get(level, 5L) == 2468);
    }

    static void case8() {
        ServerLevel level = fresh();
        boolean emptyLoad = true;
        try {
            IffSavedData loaded = IffSavedData.load(new CompoundTag());
            emptyLoad = loaded != null && loaded.find(1L) == null;
        } catch (RuntimeException ex) {
            emptyLoad = false;
        }
        check("8", emptyLoad && IffRegistry.get(level, 1L) == 0);
    }

    static void case9() {
        ServerLevel a = fresh();
        IffRegistry.setByPlayer(a, 11L, 1234, "ciws@ship=11", null);
        IffRegistry.setByPlayer(a, 11L, 0, "ciws@ship=11", null);
        ServerLevel b = new ServerLevel(ResourceKey.create("minecraft:overworld"));
        roundTrip(a, b);
        int adopted = IffRegistry.adopt(b, 11L, 1234, "searchradar@ship=11");
        check("9", adopted == 0 && IffRegistry.get(b, 11L) == 0);
    }

    static void caseFire() {
        ServerLevel level = fresh();
        IffRegistry.setByPlayer(level, 9L, 4321, "searchradar@ship=9", null);
        int board = com.yourname.radaraddon.navalfc.NavalFcIffSync.adoptOnFire(level, 9L, 1111);
        check("fire", board == 4321 && IffRegistry.get(level, 9L) == 4321);
    }
}
"""


def jdk_bin():
    candidates = []
    env = os.environ.get("JAVA_HOME")
    if env:
        candidates.append(Path(env))
    candidates.append(Path(r"C:/Program Files/BellSoft/LibericaJDK-17"))
    candidates.append(Path(r"C:/Program Files/Eclipse Adoptium/jdk-17.0.12+7"))
    for home in candidates:
        javac = home / "bin" / "javac.exe"
        java = home / "bin" / "java.exe"
        if javac.is_file() and java.is_file():
            return javac, java
    javac = shutil.which("javac")
    java = shutil.which("java")
    if not javac or not java:
        raise SystemExit("JDK 17 javac not found")
    return Path(javac), Path(java)


def check_sources():
    reg = (SRC / "com/yourname/radaraddon/IffRegistry.java").read_text(encoding="utf-8")
    missing = []
    for sig in (
        "public static int clamp(int code) {",
        "public static int get(ServerLevel level, long shipId) {",
        "public static boolean isFriend(ServerLevel level, long ownShipId, long otherShipId) {",
    ):
        if sig not in reg:
            missing.append("signature " + sig)
    if CLAMP not in reg:
        missing.append("clamp body")
    if FRIEND not in reg:
        missing.append("isFriend body")
    base = SRC / "com/yourname/radaraddon"
    for rel, needle in SITES:
        text = (base / rel).read_text(encoding="utf-8")
        if needle not in text:
            missing.append(rel + " missing " + needle)
    hits = []
    for path in SRC.rglob("*.java"):
        text = path.read_text(encoding="utf-8", errors="replace")
        if "IffRegistry.set(" in text:
            hits.append(str(path.relative_to(ROOT)))
    if hits:
        missing.append("IffRegistry.set( still in " + ", ".join(hits))
    if missing:
        print("FAIL sources")
        for item in missing:
            print("  " + item)
        return False
    print("PASS sources %d write sites, reader signatures unchanged, IffRegistry.set( empty" % len(SITES))
    return True


def main():
    ok = check_sources()
    javac, java = jdk_bin()
    with tempfile.TemporaryDirectory(prefix="iff-reg-") as tmp:
        work = Path(tmp)
        for rel, body in STUBS.items():
            dest = work / rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(body, encoding="utf-8")
        for name in ("IffRegistry.java", "IffSavedData.java", "IffEntry.java"):
            src = SRC / "com/yourname/radaraddon" / name
            dest = work / "com/yourname/radaraddon" / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(src.read_text(encoding="utf-8"), encoding="utf-8")
        fire_src = SRC / "com/yourname/radaraddon/navalfc/NavalFcIffSync.java"
        fire_dest = work / "com/yourname/radaraddon/navalfc/NavalFcIffSync.java"
        fire_dest.parent.mkdir(parents=True, exist_ok=True)
        fire_dest.write_text(fire_src.read_text(encoding="utf-8"), encoding="utf-8")
        harness = work / "IffRegistryHarness.java"
        harness.write_text(HARNESS, encoding="utf-8")
        files = [str(p) for p in work.rglob("*.java")]
        out = work / "out"
        out.mkdir()
        compiled = subprocess.run(
            [str(javac), "-encoding", "UTF-8", "-d", str(out), *files],
            capture_output=True, text=True,
        )
        if compiled.returncode != 0:
            print(compiled.stdout)
            print(compiled.stderr)
            return 1
        props = []
        if "--demo-force" in sys.argv:
            props.append("-Diff.forceWrite=true")
        ran = subprocess.run(
            [str(java), *props, "-cp", str(out), "IffRegistryHarness"],
            capture_output=True, text=True,
        )
        print(ran.stdout, end="")
        if ran.stderr:
            print(ran.stderr, end="")
        if ran.returncode != 0 or not ok:
            return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
