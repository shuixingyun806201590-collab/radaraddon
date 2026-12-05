"""No game startup. Run with a JDK 17+ and the production Forge TAOV 0.7.2 jar."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SOURCE = ROOT / "src/main/java/com/yourname/radaraddon"
PACKAGE = "com.verr1.taov."
POOL = PACKAGE + "unstable.management.AIPool"
MANAGER = PACKAGE + "blocks.ai_manager.AIManagerBlockEntity"
EXPORTS = [f"--add-exports=java.base/jdk.internal.org.objectweb.asm{s}=ALL-UNNAMED"
           for s in ("", ".tree")]
JAVAC = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]


def bytecode(jar, name):
    return subprocess.check_output(["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-c", "-p",
                                   "-classpath", jar, name], text=True)


def method(disassembled, signature):
    start = disassembled.index(signature)
    return disassembled[start:].split("\n\n", 1)[0]


def check_sources(jar):
    manager = bytecode(jar, MANAGER)
    assert manager.count("// Method hasPlayersAround:()Z") == 1
    assert manager.count("// Method getPlayersAround:()Ljava/util/List;") == 1
    for which in ("getPlayersAround", "hasPlayersAround"):
        predicate = method(manager, f"private boolean lambda${which}")
        assert "net/minecraftforge/common/util/FakePlayer" in predicate
        assert "Method expireDistance:()D" in predicate
    # The list feeds the proximity-limited protection effect for destroyed ships.
    discard = method(manager, "public void discardOnCondition(")
    assert discard.index("AIDestroyType.NO_MASS:") < discard.index("// Method getPlayersAround:")
    assert "long ownerId;" in bytecode(jar, PACKAGE + "unstable.blocks.AiBoundFakePlayer")
    registered = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))["mixins"]
    assert "taov.MixinAIManagerFarKeep" in registered
    assert "taov.MixinAIManagerArenaKeep" not in registered
    assert "taov.MixinAIPoolArenaKeep" in registered
    pool_mixin = (SOURCE / "mixin/taov/MixinAIPoolArenaKeep.java").read_text(encoding="utf-8")
    assert 'getMethod("protectFromSweep", long.class)' in pool_mixin and "sideOfShipRaw" not in pool_mixin
    assert 'method = "discard", at = @At("RETURN")' in pool_mixin and '"releaseHoldOnPool"' in pool_mixin
    mixin = (SOURCE / "mixin/taov/MixinAIManagerFarKeep.java").read_text(encoding="utf-8")
    assert 'method = "hasPlayersAround"' in mixin and 'method = "getPlayersAround"' not in mixin
    keep = (SOURCE / "ai/AiFarKeep.java").read_text(encoding="utf-8")
    branch = keep.split("CombatRetention.participant(match, id)) {", 1)[1].split("if (!campaign", 1)[0]
    assert branch.index("if (!CombatRetention.active(match, id)) return false;") < branch.index("return true;")
    assert not any(key in branch for key in ["apply(be)", "setLifetime", "setExpireDistance", "send(", "Packet"])
    for type_name, name in [(PACKAGE + "util.TaovBattleUtils", "removeShipsInBattle"),
                            (PACKAGE + "items.ship_return_tip.ShipReturnTipItem", "surrender"),
                            (PACKAGE + "items.instrument_of_surrender.InstrumentOfSurrenderItem", "surrender")]:
        body = bytecode(jar, type_name)
        assert "AIPool.discard:(J)V" in method(body, " " + name + "(")
    assert "public void resetAlive();" in bytecode(jar, POOL)
    print("PASS TAOV recipient predicate + fake pilot field, production range mixin and pool sweep linkage", flush=True)


# Execute the actual StackWalker bridge with stubbed arena/level, including a lifecycle discard nested inside a sweep.
STUBS = {
    "net.minecraft.server.MinecraftServer": "public class MinecraftServer { public boolean isSameThread(){return true;} }",
    "net.minecraft.server.level.ServerLevel": "public class ServerLevel {}",
    "net.minecraftforge.server.ServerLifecycleHooks": """public class ServerLifecycleHooks {
        public static net.minecraft.server.MinecraftServer getCurrentServer() {return new net.minecraft.server.MinecraftServer();}
    }""",
    "com.yourname.radaraddon.arena.ArenaOps": """public class ArenaOps {
        public static net.minecraft.server.level.ServerLevel resolveArenaLevel(net.minecraft.server.MinecraftServer s){
            return new net.minecraft.server.level.ServerLevel();}
    }""",
    "com.yourname.radaraddon.arena.ArenaParticipant": "public class ArenaParticipant {}",
    "com.yourname.radaraddon.ai.distant.CombatRetention": """public class CombatRetention {
        public static boolean active(net.minecraft.server.level.ServerLevel level, long id){return id > 0;} }""",
    "com.yourname.radaraddon.ai.distant.CombatRoster": """public record CombatRoster(Object owner) {
        public static CombatRoster find(net.minecraft.server.level.ServerLevel level,long id){
            return new CombatRoster(id == 1 ? new com.yourname.radaraddon.arena.ArenaParticipant() : new Object());}
    }""",
    POOL: """public class AIPool {
        public static boolean discard(long id){return com.yourname.radaraddon.ai.distant.ArenaPoolGuard.protectFromSweep(id);}
        public static boolean resetAlive(long id){return discard(id);}
        public static boolean reset(long id){return discard(id);}
    }""",
    MANAGER: """public class AIManagerBlockEntity {
        public static boolean discard(long id){return com.verr1.taov.unstable.management.AIPool.discard(id);}
    }""",
    PACKAGE + "util.TaovBattleUtils": """public class TaovBattleUtils {
        public static boolean removeShipsInBattle(long id, boolean explicit) {
            if (explicit) return com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity.discard(id);
            return com.verr1.taov.unstable.management.AIPool.discard(id);}
    }""",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("taov_jar", type=Path)
    jar = parser.parse_args().taov_jar.resolve()
    if hashlib.sha256(jar.read_bytes()).hexdigest() != "a346d5701541e3a0ca4375a6c54529620f28cf42d66d526119b785715feb4271":
        parser.error("expected the production TAOV Forge 0.7.2 jar")
    check_sources(jar)
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        probe = work / "TaovExpiryProbe.java"
        probe.write_bytes(Path(__file__).with_name("TaovExpiryProbe.java.txt").read_bytes())
        files = [probe, SOURCE / "ai/distant/ArenaPoolGuard.java"]
        for name, body in STUBS.items():
            package, _, cls = name.rpartition(".")
            f = work / (cls + ".java")
            f.write_text(f"package {package};\n{body}", encoding="utf-8")
            files.append(f)
        test = work / "PoolProbe.java"
        test.write_text("""import com.verr1.taov.unstable.management.AIPool;
            import com.verr1.taov.util.TaovBattleUtils;
            public class PoolProbe { public static void main(String[] args) {
            assert AIPool.resetAlive(1);
            assert !AIPool.resetAlive(2) && !AIPool.resetAlive(0);
            assert !AIPool.reset(1) && !AIPool.discard(1);
            assert TaovBattleUtils.removeShipsInBattle(1,false);
            assert !TaovBattleUtils.removeShipsInBattle(1,true);
            System.out.println("PASS production arena pool guard: active seat, inactive, unrelated, bulk, targeted discard, nested death, restart");
            }}""", encoding="utf-8")
        subprocess.run([*JAVAC, *EXPORTS, "-d", work, *files, test], check=True)
        subprocess.run(["java", "-ea", *EXPORTS, "-cp", work, "TaovExpiryProbe", jar], check=True)
        subprocess.run(["java", "-ea", "-cp", work, "PoolProbe"], check=True)


if __name__ == "__main__":
    main()
