"""Offline VS tick/claim regression. Pass a main.compileClasspath file after compileJava."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
CP = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'build/director.cp'
MAIN = ROOT / 'build/classes/java/main'
VS = ROOT / 'src/main/java/com/yourname/radaraddon/vs2'
FIXTURES = {
    'net.minecraftforge.fml.loading.FMLEnvironment': '''
public class FMLEnvironment { public static final net.minecraftforge.api.distmarker.Dist dist =
    net.minecraftforge.api.distmarker.Dist.CLIENT; }''',
    'net.minecraft.world.level.Level': '''
public class Level {
    public long tick = 23;
    public int scans;
    public Object ship;
    public long getGameTime() { return tick; }
}''',
    'net.minecraft.server.level.ServerLevel': '''
public class ServerLevel extends net.minecraft.world.level.Level {
    public Object getShipObjectWorld() { return this; }
    public Object getAllShips() { scans++; return java.util.List.of("server"); }
}''',
    'net.minecraft.client.multiplayer.ClientLevel': '''
public class ClientLevel extends net.minecraft.world.level.Level implements org.valkyrienskies.mod.common.IShipObjectWorldProvider {
    public Object getShipObjectWorld() { return this; }
    public Object getAllShips() { scans++; return this; }
    public java.util.Iterator<?> iterator() { return java.util.List.of("client").iterator(); }
}''',
    'org.valkyrienskies.mod.common.IShipObjectWorldProvider': '''
public interface IShipObjectWorldProvider { Object getShipObjectWorld(); }''',
    'org.valkyrienskies.mod.common.VSGameUtilsKt': '''
public class VSGameUtilsKt {
    public static boolean fallback;
    public static java.util.List<?> getAllShips(net.minecraft.world.level.Level level) {
        if (fallback) throw new UnsupportedOperationException();
        level.scans++;
        return java.util.List.of(level.ship);
    }
}''',
    'org.valkyrienskies.mod.common.VS2ChunkAllocator': '''
public class VS2ChunkAllocator {
    public static final VS2ChunkAllocator INSTANCE = new VS2ChunkAllocator();
    public static int calls;
    public boolean isChunkInShipyardCompanion(int x, int z) {
        calls++;
        return x >= -1792000 && x < 1792256 && z >= 768000 && z < 1792256;
    }
}''',
    'probe.ClaimCheck': '''
import com.yourname.radaraddon.vs2.ShipyardBand;
import static com.yourname.radaraddon.vs2.VS2ReflectionHelper.*;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.*;
public class ClaimCheck {
    static Object ship() {
        return java.lang.reflect.Proxy.newProxyInstance(Ship.class.getClassLoader(), new Class<?>[]{Ship.class},
            (o,m,a) -> switch(m.getName()) {
                case "getShipAABB" -> new org.joml.primitives.AABBi(-32, 0, 12288000,-31,1,12288001);
                case "getWorldAABB" -> new org.joml.primitives.AABBd(1.,1.,1.,2.,2.,2.);
                default -> null;
            });
    }
    public static void main(String[] args) throws Exception {
        var client = new net.minecraft.client.multiplayer.ClientLevel();
        var server = new net.minecraft.server.level.ServerLevel();
        assert isVS2Present() && ShipyardBand.enabled();
        int before = VS2ChunkAllocator.calls;
        for (int i = -100000; i <= 100000; i++) {
            assert !isShipyardClaimChunk(client, i, -i);
        }
        assert VS2ChunkAllocator.calls == before;
        assert isShipyardClaimChunk(server, -1792000, 768000);
        assert !isShipyardClaimChunk(client, -1792001, 768000);
        assert isShipyardClaimChunk(client, 1792255, 1792255);
        assert !isShipyardClaimChunk(server, 1792256, 1792255);
        ShipyardBand.disable("simulate startup self-test failure");
        assert !isShipyardClaimChunk(client, 1234, -5678);
        assert isShipyardClaimChunk(server, 0, 768000);
        assert client.scans == 0 && server.scans == 0;

        client.ship = ship();
        server.ship = ship();
        var a = getAllShips(client);
        var b = getAllShips(server);
        assert a.get(0) == client.ship && b.get(0) == server.ship;
        assert getShipManagingChunk(client, -2, 768000) == client.ship;
        assert getShipManagingChunk(server, -2, 768000) == server.ship;
        assert prepareRayShips(server, Vec3.ZERO, new Vec3(4,4,4)) == 1;
        assert rayShip(0) == server.ship && rayBox(0).minX == 1.;
        assert prepareRayShips(client, Vec3.ZERO, new Vec3(4,4,4)) == 1;
        assert rayShip(0) == client.ship;
        try { a.clear(); throw new AssertionError(); } catch (UnsupportedOperationException expected) {}
        for (int i = 0; i < 1000; i++) {
            assert getAllShips(client) == a;
            assert getAllShips(server) == b;
        }
        assert client.scans == 1 && server.scans == 1;

        VSGameUtilsKt.fallback = true;
        for (int tick = 24; tick <= 123; tick++) {
            client.tick = server.tick = tick;
            assert getAllShips(client).equals(java.util.List.of("client"));
            assert getAllShips(server).equals(java.util.List.of("server"));
            assert getShipManagingChunk(client, 0, 0) == null;
        }
        assert client.scans == 101 && server.scans == 101;
        assert a.get(0) == client.ship && getShipManagingChunk(server, -2, 768000) == null;
        var missing = new net.minecraft.world.level.Level();
        assert getAllShips(missing).isEmpty() && missing.scans == 0;
        System.out.println("PASS VS claims, primary, interface, mixin, alternating levels, snapshot reuse");
    }
}''',
}

with tempfile.TemporaryDirectory() as temp:
    cp = os.pathsep.join((temp, str(MAIN), CP.read_text(encoding='utf-8-sig').strip()))
    javac = ['javac', '-J-Xmx320m', '-proc:none', '--release', '17', '-encoding', 'utf-8', '-cp', cp, '-d', temp]
    # Compile against the actual APIs first. Only the isolated test JVM gets the doubles.
    subprocess.run([*javac, VS / 'VS2ReflectionHelper.java'], check=True, cwd=ROOT)
    files = []
    for qualified, source in FIXTURES.items():
        package, _, name = qualified.rpartition('.')
        src = Path(temp) / (name + '.java')
        src.write_text(f'package {package};\n' + source, encoding='utf8')
        files.append(src)
    subprocess.run([*javac, *files], check=True, cwd=ROOT)
    subprocess.run(['java', '-ea', '-Xmx256m', '-cp', cp, 'probe.ClaimCheck'], check=True, cwd=temp)
