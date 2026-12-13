#!/usr/bin/env python3
"""Run production grenade adapters with a controlled world, not a Minecraft game.

Vec3/AABB/HitResult and their math dependencies are the actual Minecraft 1.20.1
classes. Level, entities, project services and the spawn endpoint are explicitly
generated facades. Production Attack/Throw/World and the state/ballistics classes
are compiled unchanged. This validates decisions and side effects at those
boundaries, not Forge events, VS geometry, real AI scheduling or client visuals.
"""
from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SOLDIER = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/soldier'

FACADES = {
    'net.minecraft.world.level.Level': '''public class Level {
        public boolean live = true;
        public int getMinBuildHeight() { return -64; }
        public int getMaxBuildHeight() { return 320; }
        public boolean hasChunk(int x, int z) { return true; }
    }''',
    'net.minecraft.server.level.ServerChunkCache': '''public final class ServerChunkCache {
        public final java.util.Set<String> missing = new java.util.HashSet<>();
        public int requests;
        public Object getChunkNow(int x, int z) {
            requests++;
            return missing.contains(x+","+z) ? null : this;
        }
    }''',
    'net.minecraft.server.level.ServerLevel': '''public final class ServerLevel extends net.minecraft.world.level.Level {
        public final java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> entities = new java.util.LinkedHashMap<>();
        public final java.util.List<net.minecraft.world.phys.AABB> solids = new java.util.ArrayList<>();
        public final java.util.List<net.minecraft.world.phys.AABB> fluids = new java.util.ArrayList<>();
        public final java.util.List<net.minecraft.world.entity.Entity> spawned = new java.util.ArrayList<>();
        private final ServerChunkCache chunks = new ServerChunkCache();
        public boolean spawnAllowed = true;
        public int spawnAttempts, sounds, solidRays, fluidRays;
        public ServerChunkCache getChunkSource() { return chunks; }
        public net.minecraft.world.entity.Entity getEntity(java.util.UUID uuid) { return entities.get(uuid); }
        public void add(net.minecraft.world.entity.Entity e) { entities.put(e.getUUID(), e); }
        public boolean noCollision(net.minecraft.world.phys.AABB box) {
            for (var solid : solids) if (solid.intersects(box)) return false;
            return true;
        }
        public <T extends net.minecraft.world.entity.Entity> java.util.List<T> getEntitiesOfClass(
                Class<T> type, net.minecraft.world.phys.AABB area, java.util.function.Predicate<? super T> predicate) {
            java.util.List<T> result = new java.util.ArrayList<>();
            for (var entity : entities.values()) if (type.isInstance(entity) && area.intersects(entity.getBoundingBox())) {
                T value = type.cast(entity);
                if (predicate.test(value)) result.add(value);
            }
            return result;
        }
        public boolean addFreshEntity(net.minecraft.world.entity.Entity entity) {
            spawnAttempts++;
            if (!spawnAllowed) return false;
            spawned.add(entity);
            return true;
        }
        public void playSound(Object player, double x, double y, double z, Object sound,
                net.minecraft.sounds.SoundSource source, float volume, float pitch) { sounds++; }
        public net.minecraft.world.phys.Vec3 contact(net.minecraft.world.phys.Vec3 from,
                net.minecraft.world.phys.Vec3 to, java.util.List<net.minecraft.world.phys.AABB> boxes) {
            net.minecraft.world.phys.Vec3 best = null;
            double distance = Double.POSITIVE_INFINITY;
            for (var box : boxes) {
                var hit = box.clip(from, to);
                if (hit.isPresent() && from.distanceToSqr(hit.get()) < distance) {
                    best = hit.get(); distance = from.distanceToSqr(best);
                }
            }
            return best;
        }
    }''',
    'net.minecraft.world.entity.Entity': '''public class Entity {
        protected net.minecraft.world.level.Level world;
        private final java.util.UUID uuid = java.util.UUID.randomUUID();
        public int id = 20;
        public boolean alive = true, spectator, passenger, allied;
        public float height = 1.95F, width = 0.6F;
        private net.minecraft.world.phys.Vec3 position = net.minecraft.world.phys.Vec3.ZERO;
        private net.minecraft.world.phys.Vec3 velocity = net.minecraft.world.phys.Vec3.ZERO;
        public Entity(net.minecraft.world.level.Level level) { world = level; }
        public net.minecraft.world.level.Level level() { return world; }
        public void changeWorld(net.minecraft.world.level.Level other) { world = other; }
        public java.util.UUID getUUID() { return uuid; }
        public int getId() { return id; }
        public boolean isAlive() { return alive; }
        public boolean isSpectator() { return spectator; }
        public boolean isPassenger() { return passenger; }
        public boolean isAlliedTo(Entity other) { return allied; }
        public net.minecraft.world.phys.Vec3 position() { return position; }
        public double getX() { return position.x; }
        public double getY() { return position.y; }
        public double getZ() { return position.z; }
        public float getBbHeight() { return height; }
        public void setPos(double x, double y, double z) { position = new net.minecraft.world.phys.Vec3(x,y,z); }
        public void setDeltaMovement(net.minecraft.world.phys.Vec3 value) { velocity = value; }
        public net.minecraft.world.phys.Vec3 getDeltaMovement() { return velocity; }
        public net.minecraft.world.phys.Vec3 getEyePosition() { return position.add(0,height*0.85,0); }
        public net.minecraft.world.phys.AABB getBoundingBox() {
            return new net.minecraft.world.phys.AABB(getX()-width/2.0,getY(),getZ()-width/2.0,
                getX()+width/2.0,getY()+height,getZ()+width/2.0);
        }
    }''',
    'net.minecraft.world.entity.LivingEntity': '''public class LivingEntity extends Entity {
        public LivingEntity(net.minecraft.world.level.Level level) { super(level); }
    }''',
    'net.minecraft.world.entity.player.Player': '''public class Player extends net.minecraft.world.entity.LivingEntity {
        public boolean creative;
        public Player(net.minecraft.world.level.Level level) { super(level); }
        public boolean isCreative() { return creative; }
    }''',
    'net.minecraft.server.level.ServerPlayer': '''public class ServerPlayer extends net.minecraft.world.entity.player.Player {
        public long ship;
        public boolean exempt;
        public ServerPlayer(net.minecraft.world.level.Level level) { super(level); }
    }''',
    'net.minecraftforge.common.util.FakePlayer': '''public class FakePlayer extends net.minecraft.server.level.ServerPlayer {
        public FakePlayer(net.minecraft.world.level.Level level) { super(level); }
    }''',
    'net.minecraft.sounds.SoundEvents': '''public final class SoundEvents { public static final Object SNOWBALL_THROW = new Object(); }''',
    'net.minecraft.sounds.SoundSource': '''public enum SoundSource { HOSTILE, NEUTRAL }''',
    'com.yourname.radaraddon.campaign.CampaignSavedData': '''public final class CampaignSavedData {
        public static CampaignSavedData get(net.minecraft.server.level.ServerLevel level) { return new CampaignSavedData(); }
    }''',
    'com.yourname.radaraddon.campaign.CampaignIntel': '''public final class CampaignIntel {
        public static long playerShip(net.minecraft.server.level.ServerPlayer player) { return player.ship; }
        public static boolean exempt(CampaignSavedData data, net.minecraft.server.level.ServerPlayer player) { return player.exempt; }
    }''',
    'com.yourname.radaraddon.vs2.VS2ReflectionHelper': '''public final class VS2ReflectionHelper {
        public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level level) { return level.live; }
    }''',
    'com.yourname.radaraddon.vs2.WorldShipRayHit': '''public record WorldShipRayHit(net.minecraft.world.phys.Vec3 location, boolean miss) {}''',
    'com.yourname.radaraddon.vs2.WorldShipRayClip': '''public final class WorldShipRayClip {
        public static WorldShipRayHit clip(net.minecraft.world.level.Level world,
                net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to, long ignored) {
            var level = (net.minecraft.server.level.ServerLevel) world;
            level.solidRays++;
            var point = level.contact(from, to, level.solids);
            return new WorldShipRayHit(point == null ? to : point, point == null);
        }
        public static net.minecraft.world.phys.HitResult clipFluid(net.minecraft.world.level.Level world,
                net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to) {
            var level = (net.minecraft.server.level.ServerLevel) world;
            level.fluidRays++;
            var point = level.contact(from, to, level.fluids);
            if (point == null) return null;
            return new net.minecraft.world.phys.HitResult(point) {
                @Override public Type getType() { return Type.BLOCK; }
            };
        }
    }''',
    'com.yourname.radaraddon.campaign.soldier.SoldierBody': '''public interface SoldierBody { int side(); }''',
    'com.yourname.radaraddon.campaign.soldier.SoldierMob': '''public class SoldierMob extends net.minecraft.world.entity.LivingEntity implements SoldierBody {
        public float yBodyRot;
        public int side = SoldierSide.ENEMY, kind = SoldierKind.RIFLE;
        public boolean kit = true, isGrenadier;
        public int syncs;
        private final SoldierGrenadeState state = new SoldierGrenadeState();
        public SoldierMob(net.minecraft.server.level.ServerLevel level) { super(level); state.provision(true); }
        public int side() { return side; }
        public int kind() { return kind; }
        public boolean grenadier() { return isGrenadier; }
        public boolean hasGrenadeKit() { return kit; }
        public SoldierGrenadeState grenadeState() { return state; }
        public void syncGrenadeState() { syncs++; }
    }''',
    'com.yourname.radaraddon.campaign.soldier.SoldierSquad': '''public final class SoldierSquad {
        public final SoldierGrenadeGate grenades = new SoldierGrenadeGate();
    }''',
    'com.yourname.radaraddon.campaign.soldier.SoldierPathBudget': '''public final class SoldierPathBudget {
        public static boolean allowed = true;
        public static int calls;
        public static boolean cover(long now) { calls++; return allowed; }
    }''',
    'com.yourname.radaraddon.campaign.soldier.SoldierContent': '''public final class SoldierContent {
        public static Object GRENADE = new Object();
    }''',
    'com.yourname.radaraddon.campaign.soldier.SoldierGrenadeEntity': '''public final class SoldierGrenadeEntity extends net.minecraft.world.entity.Entity {
        public final SoldierMob owner;
        public SoldierGrenadeEntity(net.minecraft.server.level.ServerLevel level, SoldierMob thrower) {
            super(level); owner = thrower;
        }
    }''',
}


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    build = HERE / 'build'
    if build.exists():
        shutil.rmtree(build)
    (build / 'classes').mkdir(parents=True)
    (build / 'empty').mkdir()
    reference = ROOT / 'tools/ai/motor_artillery_20261213/api-evidence/api-command.json'
    prior = json.loads(reference.read_text())
    javac = Path(os.environ.get('GRENADE_JAVAC', prior[0]))
    java = javac.with_name('java')
    dependencies = [Path(p) for p in prior[prior.index('-cp') + 1].split(os.pathsep)
                    if 'forge-' not in Path(p).name and Path(p).is_file()]
    minecraft = next(p for p in dependencies if p.name == 'client-mojmap-1.20.1.jar')
    generated = []
    for name, body in FACADES.items():
        package, simple = name.rsplit('.', 1)
        path = build / 'facades' / Path(name.replace('.', '/') + '.java')
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text('package ' + package + ';\n' + body + '\n')
        generated.append(path)
    names = ['SoldierGrenadeAttack', 'SoldierGrenadeThrow', 'SoldierGrenadeState',
             'SoldierGrenadeGate', 'SoldierGrenadeRules', 'SoldierGrenadePlan',
             'SoldierGrenadeBallistics', 'SoldierGrenadeWorld', 'SoldierGrenadePose',
             'SoldierBlend', 'SoldierPose', 'SoldierKind', 'SoldierSide', 'SoldierWhere']
    sources = [SOLDIER / (name + '.java') for name in names]
    hashes = {str(path.relative_to(ROOT)): digest(path) for path in sources}
    cp = os.pathsep.join(str(path) for path in dependencies)
    command = [str(javac), '--release', '17', '-encoding', 'UTF-8', '-proc:none', '-implicit:none',
               '-sourcepath', str(build / 'empty'), '-cp', cp, '-d', str(build / 'classes')]
    command += [str(p) for p in sources + generated + [HERE / 'GrenadeAdapterChecks.java']]
    evidence = HERE / 'evidence'
    evidence.mkdir(exist_ok=True)
    (evidence / 'compile-command.json').write_text(json.dumps(command, indent=2) + '\n')
    compiled = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (evidence / 'compile.log').write_text(compiled.stdout)
    if compiled.returncode:
        print(compiled.stdout)
        return compiled.returncode
    run_command = [str(java), '-cp', str(build / 'classes') + os.pathsep + cp,
                   'com.yourname.radaraddon.campaign.soldier.GrenadeAdapterChecks']
    run = subprocess.run(run_command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (evidence / 'adapter.log').write_text(run.stdout)
    record = {
        'scope': 'Unmodified production Attack/Throw/World plus state, rules and ballistics, executed against a controlled world facade; not a live Minecraft test.',
        'exitCode': run.returncode,
        'sources': hashes,
        'sourceUnchanged': all(digest(ROOT / path) == value for path, value in hashes.items()),
        'runnerSha256': digest(Path(__file__)),
        'testSha256': digest(HERE / 'GrenadeAdapterChecks.java'),
        'actualGeometry': {'jar': str(minecraft), 'sha256': digest(minecraft), 'classes': ['Vec3', 'AABB', 'HitResult', 'Mth']},
        'facades': list(FACADES),
        'runtimeCommand': run_command,
        'output': run.stdout,
        'notValidated': ['Real Minecraft/Forge level, entity, spawn and explosions', 'VS voxel clip implementation',
                         'BrainGoal scheduling in a live server', 'Multiplayer packets, actual animation rendering and performance'],
    }
    (evidence / 'adapter-result.json').write_text(json.dumps(record, ensure_ascii=False, indent=2) + '\n')
    print(run.stdout, end='')
    return run.returncode or (0 if record['sourceUnchanged'] else 1)


if __name__ == '__main__':
    raise SystemExit(main())
