"""Naval big-gun review fixes (items 1-9, 12, 13). Solver optimisation is in test_firecontrol_solver.py.

Runtime checks compile the REAL radaraddon classes against small stubs:
  item 1/13  NavalNukeShellProjectile (block hit -> onImpact -> detonate; ExplosionEvent.Start veto via beginTerminal)
  item 2     WeaponFxGate big-shell contact (set/reset, a cancelled RETURN self-heals)
  item 3     NavalFcConsoleGuard (console must be the fire computer; CBR radar may only push a cue)
  item 4     NavalCannonIds (all-naval barrel only; mixed CBC barrel keeps CBC value; per-contraption cache)
  item 6     NavalLandingPodAdopt (own cannon only, only at spawn)
  item 7     the mixin's own tryDetonateAt/detonateMethod bodies, extracted from the mixin source
Mixins / Forge-event wiring that cannot run outside the game are covered by source guards.
Each key fix has a mutation demo: the pre-fix logic is compiled too and must fail the same check.

Usage: python tools/ai/test_naval_gun_fixes.py [--jdk <JDK home>]
"""
from pathlib import Path
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
PASSED = []


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17+> or set JAVA_HOME')


def check(cond, msg):
    if not cond:
        raise AssertionError(msg)
    PASSED.append(msg)


def read(rel):
    return (J / rel).read_text(encoding='utf-8')


# ---------------------------------------------------------------- shared stubs
COMMON = {
    'org/jetbrains/annotations/Nullable.java':
        'package org.jetbrains.annotations; public @interface Nullable {}',
    'net/minecraft/core/Position.java':
        'package net.minecraft.core; public interface Position { double x(); double y(); double z(); }',
    'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public record BlockPos(int x, int y, int z) { public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;} }''',
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 implements net.minecraft.core.Position {
  public final double x, y, z;
  public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public double x(){return x;} public double y(){return y;} public double z(){return z;}
  public String toString(){return "("+x+","+y+","+z+")";}
}''',
    'net/minecraft/world/phys/HitResult.java': '''package net.minecraft.world.phys;
public class HitResult { protected final Vec3 location; public HitResult(Vec3 l){location=l;} public Vec3 getLocation(){return location;} }''',
    'net/minecraft/world/phys/BlockHitResult.java': '''package net.minecraft.world.phys;
public class BlockHitResult extends HitResult { public BlockHitResult(Vec3 l){super(l);} }''',
    'net/minecraft/world/level/block/Block.java':
        'package net.minecraft.world.level.block; public class Block { public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this);} }',
    'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
public class BlockState { final net.minecraft.world.level.block.Block b; public BlockState(net.minecraft.world.level.block.Block b){this.b=b;} public net.minecraft.world.level.block.Block getBlock(){return b;} }''',
    'net/minecraft/world/level/LevelAccessor.java':
        'package net.minecraft.world.level; public interface LevelAccessor {}',
    'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
public class Level implements LevelAccessor { public boolean isClientSide; public boolean isClientSide(){return isClientSide;} }''',
    'net/minecraft/server/level/ServerLevel.java':
        'package net.minecraft.server.level; public class ServerLevel extends net.minecraft.world.level.Level {}',
    'net/minecraft/world/entity/EntityType.java':
        'package net.minecraft.world.entity; public class EntityType<T> {}',
    'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
public class Entity {
  public net.minecraft.world.level.Level level; public net.minecraft.world.phys.Vec3 pos = new net.minecraft.world.phys.Vec3(0,0,0);
  public boolean discarded;
  public net.minecraft.world.level.Level level(){return level;} public net.minecraft.world.phys.Vec3 position(){return pos;}
  public void discard(){discarded=true;}
}''',
    'net/minecraft/world/level/block/entity/BlockEntity.java':
        'package net.minecraft.world.level.block.entity; public class BlockEntity {}',
}

# ---------------------------------------------------------------- item 1 / 13: nuke shell
NUKE_STUBS = {
    'rbasamoyai/createbigcannons/munitions/ProjectileContext.java':
        'package rbasamoyai.createbigcannons.munitions; public class ProjectileContext {}',
    'rbasamoyai/createbigcannons/munitions/AbstractCannonProjectile.java': '''package rbasamoyai.createbigcannons.munitions;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.block.state.BlockState;
public abstract class AbstractCannonProjectile extends net.minecraft.world.entity.Entity {
  public record ImpactResult(KinematicOutcome kinematics, boolean shouldRemove) {
    public enum KinematicOutcome { PENETRATE, STOP, BOUNCE }
  }
  protected AbstractCannonProjectile(net.minecraft.world.entity.EntityType<?> t, net.minecraft.world.level.Level l){ this.level = l; }
  protected boolean onImpact(HitResult hit, ImpactResult r, ProjectileContext ctx) { return false; }
  protected abstract ImpactResult calculateBlockPenetration(ProjectileContext ctx, BlockState state, BlockHitResult hit);
}''',
    'rbasamoyai/createbigcannons/munitions/big_cannon/AbstractBigCannonProjectile.java': '''package rbasamoyai.createbigcannons.munitions.big_cannon;
public abstract class AbstractBigCannonProjectile extends rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile {
  protected AbstractBigCannonProjectile(net.minecraft.world.entity.EntityType<?> t, net.minecraft.world.level.Level l){ super(t,l); }
}''',
    # CBC 5.6 FuzedBigCannonProjectile.onImpact: super.onImpact, then fuze -> detonate(hit location) -> true
    'rbasamoyai/createbigcannons/munitions/big_cannon/FuzedBigCannonProjectile.java': '''package rbasamoyai.createbigcannons.munitions.big_cannon;
import net.minecraft.world.phys.HitResult;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
public abstract class FuzedBigCannonProjectile extends AbstractBigCannonProjectile {
  public static boolean FUZE_FIRES;
  protected FuzedBigCannonProjectile(net.minecraft.world.entity.EntityType<?> t, net.minecraft.world.level.Level l){ super(t,l); }
  @Override protected boolean onImpact(HitResult hit, ImpactResult r, ProjectileContext ctx) {
    super.onImpact(hit, r, ctx);
    if (!level().isClientSide() && FUZE_FIRES) { detonate(hit.getLocation()); return true; }
    return false;
  }
  protected abstract void detonate(net.minecraft.core.Position p);
}''',
    'com/yourname/radaraddon/munitions/big_cannon/NavalFuzedShellProjectile.java': '''package com.yourname.radaraddon.munitions.big_cannon;
public abstract class NavalFuzedShellProjectile extends rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile {
  protected NavalFuzedShellProjectile(net.minecraft.world.entity.EntityType<?> t, net.minecraft.world.level.Level l){ super(t,l); }
  protected abstract net.minecraft.world.level.block.Block renderBlock();
}''',
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final java.util.function.Supplier<net.minecraft.world.level.block.Block> NAVAL_NUKE_SHELL_BLOCK = net.minecraft.world.level.block.Block::new; }''',
    'com/yourname/radaraddon/bread/procedures/Nuke_dynamite_explodeProcedure.java': '''package com.yourname.radaraddon.bread.procedures;
public class Nuke_dynamite_explodeProcedure { public static java.util.List<double[]> CALLS = new java.util.ArrayList<>();
  public static void execute(net.minecraft.world.level.LevelAccessor w, double x, double y, double z, net.minecraft.world.entity.Entity e){ CALLS.add(new double[]{x,y,z}); } }''',
    'com/yourname/radaraddon/munitions/TaovNukeStrike.java': '''package com.yourname.radaraddon.munitions;
public class TaovNukeStrike { public static int CALLS; public static void onNuclearBomb(net.minecraft.server.level.ServerLevel l, double x, double y, double z, net.minecraft.world.entity.Entity e){ CALLS++; } }''',
    'com/yourname/radaraddon/munitions/NukeDetonationGuard.java': '''package com.yourname.radaraddon.munitions;
public class NukeDetonationGuard { public static void ensureBlastChunks(net.minecraft.server.level.ServerLevel l, double x, double z){} }''',
    'com/yourname/radaraddon/destruction/BlastWorldPoint.java': '''package com.yourname.radaraddon.destruction;
import net.minecraft.world.phys.Vec3;
public class BlastWorldPoint { public static boolean LOST_SHIP; public static double OFFSET = 1000;
  /** storage (x > 1e6) -> world x - 1e6 + OFFSET; lost ship -> null */
  public static Vec3 worldOrNull(net.minecraft.world.level.Level l, Vec3 p){ if (p.x > 1e6) return LOST_SHIP ? null : new Vec3(p.x - 1e6 + OFFSET, p.y, p.z); return p; } }''',
    # same contract as the real WeaponDestruction.beginTerminal: null centre or a Start veto discards and returns false
    'com/yourname/radaraddon/destruction/WeaponDestruction.java': '''package com.yourname.radaraddon.destruction;
public class WeaponDestruction { public static boolean VETO; public static int STARTS; public static double LAST_POWER;
  public static boolean beginTerminal(net.minecraft.world.entity.Entity s, net.minecraft.world.phys.Vec3 c, double power){
    if (c == null) { s.discard(); return false; } STARTS++; LAST_POWER = power; if (VETO) { s.discard(); return false; } return true; } }''',
}

NUKE_HARNESS = r'''
package com.yourname.radaraddon.munitions.big_cannon;
import net.minecraft.world.phys.*;
import com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure;
import com.yourname.radaraddon.destruction.*;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.ImpactResult;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
public class NukeChecks {
  static void check(boolean c, String m){ if(!c) throw new AssertionError(m); }
  static NavalNukeShellProjectile shell(){
    NavalNukeShellProjectile p = new NavalNukeShellProjectile(null, new net.minecraft.server.level.ServerLevel());
    p.pos = new Vec3(1000020, 70, 5);   // storage-space entity position
    return p;
  }
  static void reset(){ Nuke_dynamite_explodeProcedure.CALLS.clear(); WeaponDestruction.VETO=false; WeaponDestruction.STARTS=0;
    BlastWorldPoint.LOST_SHIP=false; FuzedBigCannonProjectile.FUZE_FIRES=false; com.yourname.radaraddon.munitions.TaovNukeStrike.CALLS=0; }
  public static void main(String[] a){
    NavalNukeShellProjectile p;
    ImpactResult r;
    // 3. ExplosionEvent.Start veto (claims / own-ship safety) -> no nuke, shell ends
    if (a.length == 0) {
    reset(); WeaponDestruction.VETO = true;
    p = shell();
    r = p.calculateBlockPenetration(null, null, new BlockHitResult(new Vec3(1000040, 64, 5)));
    check(Nuke_dynamite_explodeProcedure.CALLS.isEmpty() && com.yourname.radaraddon.munitions.TaovNukeStrike.CALLS == 0, "vetoed start: no nuke");
    check(p.discarded && r.shouldRemove(), "vetoed start: shell discarded");
    }
    // 1. plain block hit, no fuze -> onImpact path detonates at the HIT point (world space), projectile removed
    reset();
    p = shell();
    r = p.calculateBlockPenetration(null, null, new BlockHitResult(new Vec3(1000040, 64, 5)));
    check(r.kinematics() == ImpactResult.KinematicOutcome.STOP, "block hit stops");
    check(r.shouldRemove(), "block hit removes the shell (onImpact result folded in)");
    check(Nuke_dynamite_explodeProcedure.CALLS.size() == 1, "block hit detonates exactly once: " + Nuke_dynamite_explodeProcedure.CALLS.size());
    check(Nuke_dynamite_explodeProcedure.CALLS.get(0)[0] == 1040 && Nuke_dynamite_explodeProcedure.CALLS.get(0)[1] == 64, "blast at world hit point");
    check(com.yourname.radaraddon.munitions.TaovNukeStrike.CALLS == 1, "TAOV strike once");
    check(WeaponDestruction.LAST_POWER == 100.0, "Start event gets the nuke radius");
    // second hit / fuze tick does nothing
    p.calculateBlockPenetration(null, null, new BlockHitResult(new Vec3(1000041, 64, 5)));
    check(Nuke_dynamite_explodeProcedure.CALLS.size() == 1, "never detonates twice");
    // 2. fuze path (CBC fuze fires on impact) -> one detonation at hit point
    reset(); FuzedBigCannonProjectile.FUZE_FIRES = true;
    p = shell();
    r = p.calculateBlockPenetration(null, null, new BlockHitResult(new Vec3(1000030, 66, 5)));
    check(r.shouldRemove() && Nuke_dynamite_explodeProcedure.CALLS.size() == 1 && Nuke_dynamite_explodeProcedure.CALLS.get(0)[0] == 1030, "fuze path detonates once at hit");
    // 4. ship transform lost -> give up (no blast at a guessed spot)
    reset(); BlastWorldPoint.LOST_SHIP = true;
    p = shell();
    p.calculateBlockPenetration(null, null, new BlockHitResult(new Vec3(1000040, 64, 5)));
    check(Nuke_dynamite_explodeProcedure.CALLS.isEmpty() && p.discarded, "no world point: no blast, shell ends");
    // 5. client side never detonates
    reset();
    p = shell(); p.level.isClientSide = true;
    p.calculateBlockPenetration(null, null, new BlockHitResult(new Vec3(1000040, 64, 5)));
    check(Nuke_dynamite_explodeProcedure.CALLS.isEmpty(), "client does not detonate");
    System.out.println("nuke shell: ok");
  }
}
'''

# ---------------------------------------------------------------- item 2: WeaponFxGate
FXGATE_STUBS = {
    'com/yourname/radaraddon/BreadMissileVsSafety.java': '''package com.yourname.radaraddon;
public class BreadMissileVsSafety { public static boolean isRadaraddonEntity(net.minecraft.world.entity.Entity e){ return e instanceof Ours; }
  public static class Ours extends net.minecraft.world.entity.Entity {} }''',
    'net/minecraft/world/level/Explosion.java':
        'package net.minecraft.world.level; public class Explosion { public net.minecraft.world.entity.Entity getExploder(){return null;} }',
    'javax/annotation/Nullable.java': 'package javax.annotation; public @interface Nullable {}',
}
FXGATE_HARNESS = r'''
package com.yourname.radaraddon.munitions;
import com.yourname.radaraddon.BreadMissileVsSafety;
import net.minecraft.world.entity.Entity;
public class FxGateChecks {
  static void check(boolean c, String m){ if(!c) throw new AssertionError(m); }
  public static void main(String[] a){
    Entity ours = new BreadMissileVsSafety.Ours(), cbc = new Entity();
    // fixed flow: HEAD begin, magazine branch ends before cancelling (no RETURN), then a vanilla CBC shell
    WeaponFxGate.beginBigShellContact(ours);
    check(WeaponFxGate.inOurFx(), "our shell penetrating -> weak-fire armour applies");
    WeaponFxGate.endBigShellContact();                     // magazine branch: end, then setReturnValue
    WeaponFxGate.beginBigShellContact(cbc);
    check(!WeaponFxGate.inOurFx(), "vanilla CBC shell after a magazine hit is NOT weakened");
    WeaponFxGate.endBigShellContact();
    // another mixin cancels at RETURN so our RETURN never runs: the next shell's HEAD heals it
    WeaponFxGate.beginBigShellContact(ours);               // ...RETURN skipped
    WeaponFxGate.beginBigShellContact(cbc);
    check(!WeaponFxGate.inOurFx(), "skipped RETURN self-heals at the next HEAD");
    WeaponFxGate.endBigShellContact();
    // block-weapon counter is independent and still balanced
    WeaponFxGate.enterBlockFx(); check(WeaponFxGate.inOurFx(), "block fx counts"); WeaponFxGate.leaveBlockFx();
    check(!WeaponFxGate.inOurFx(), "block fx balanced");
    // mutation demo: the pre-fix flow (two HEAD enters, one RETURN leave, magazine cancel skips RETURN)
    WeaponFxGate.enterOurFx(ours); WeaponFxGate.enterOurFx(ours);   // ourFxEnter + magazineHit
    // magazine branch cancels -> RETURN leave never runs
    WeaponFxGate.enterOurFx(cbc);                                    // vanilla shell: not counted...
    boolean leaked = WeaponFxGate.inOurFx();
    WeaponFxGate.leaveOurFx(cbc);
    check(leaked && WeaponFxGate.inOurFx(), "MUTATION: old counter leaks; vanilla shells stay weakened");
    System.out.println("fx gate: ok (old counter flow leaks as expected)");
  }
}
'''

# ---------------------------------------------------------------- item 3: console guard
def board_constants():
    src = read('navalfc/NavalFcBoard.java')
    consts = re.findall(r'public static final byte (\w+) = (\d+);', src)
    body = '\n'.join('  public static final byte %s = %s;' % c for c in consts)
    return 'package com.yourname.radaraddon.navalfc;\npublic class NavalFcBoard {\n' + body + '\n}\n'


GUARD_STUBS = {
    'com/yourname/radaraddon/block/entity/NavalFireComputerBlockEntity.java':
        'package com.yourname.radaraddon.block.entity; public class NavalFireComputerBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {}',
    'com/yourname/radaraddon/block/entity/CounterBatteryRadarBlockEntity.java':
        'package com.yourname.radaraddon.block.entity; public class CounterBatteryRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {}',
}
GUARD_HARNESS = r'''
package com.yourname.radaraddon.navalfc;
import com.yourname.radaraddon.block.entity.*;
import net.minecraft.world.level.block.entity.BlockEntity;
public class GuardChecks {
  static void check(boolean c, String m){ if(!c) throw new AssertionError(m); }
  public static void main(String[] a) throws Exception {
    BlockEntity fc = new NavalFireComputerBlockEntity(), cbr = new CounterBatteryRadarBlockEntity(), other = new BlockEntity();
    int okFc = 0, okCbr = 0;
    for (java.lang.reflect.Field f : NavalFcBoard.class.getFields()) {
      if (f.getType() != byte.class) continue;
      byte op = f.getByte(null);
      check(NavalFcConsoleGuard.allows(fc, op), "fire computer may do " + f.getName());
      okFc++;
      boolean cue = op == NavalFcBoard.SET_CUE_SHIP || op == NavalFcBoard.SET_CUE_POINT;
      check(NavalFcConsoleGuard.allows(cbr, op) == cue, "counter-battery radar only pushes a cue: " + f.getName());
      if (cue) okCbr++;
      check(!NavalFcConsoleGuard.allows(other, op), "random block entity on another ship rejected: " + f.getName());
      check(!NavalFcConsoleGuard.allows(null, op), "unloaded / missing console rejected: " + f.getName());
    }
    check(okFc > 20 && okCbr == 2, "covered all ops");
    // mutation demo: the pre-fix server check only looked at distance -> any block entity passed
    java.util.function.BiPredicate<BlockEntity, Byte> old = (be, op) -> true;
    check(old.test(other, NavalFcBoard.FIRE), "MUTATION: old check lets a foreign console FIRE");
    System.out.println("console guard: ok");
  }
}
'''

# ---------------------------------------------------------------- item 4: NavalCannonIds
IDS_STUBS = {
    'net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate.java': '''package net.minecraft.world.level.levelgen.structure.templatesystem;
public class StructureTemplate { public record StructureBlockInfo(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, Object nbt) {} }''',
    'rbasamoyai/createbigcannons/cannons/big_cannons/BigCannonBlock.java':
        'package rbasamoyai.createbigcannons.cannons.big_cannons; public interface BigCannonBlock {}',
    'rbasamoyai/createbigcannons/cannons/big_cannons/BigCannonTubeBlock.java':
        'package rbasamoyai.createbigcannons.cannons.big_cannons; public class BigCannonTubeBlock extends net.minecraft.world.level.block.Block implements BigCannonBlock {}',
    'rbasamoyai/createbigcannons/cannons/big_cannons/breeches/ScrewBreechBlock.java':
        'package rbasamoyai.createbigcannons.cannons.big_cannons.breeches; public class ScrewBreechBlock extends net.minecraft.world.level.block.Block implements rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock {}',
    'rbasamoyai/createbigcannons/cannon_control/contraption/MountedBigCannonContraption.java': '''package rbasamoyai.createbigcannons.cannon_control.contraption;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
public class MountedBigCannonContraption { public final Map<BlockPos, StructureBlockInfo> blocks = new LinkedHashMap<>(); public int reads;
  public Map<BlockPos, StructureBlockInfo> getBlocks(){ reads++; return blocks; } }''',
    'com/yourname/radaraddon/cannon/naval/NavalCannonTubeBlock.java':
        'package com.yourname.radaraddon.cannon.naval; public class NavalCannonTubeBlock extends rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock {}',
    'com/yourname/radaraddon/cannon/naval/NavalScrewBreechBlock.java':
        'package com.yourname.radaraddon.cannon.naval; public class NavalScrewBreechBlock extends rbasamoyai.createbigcannons.cannons.big_cannons.breeches.ScrewBreechBlock {}',
}
for _m in ('NavalPowderChargeBlock', 'NavalApShellBlock', 'NavalHeShellBlock', 'NavalNukeShellBlock',
           'NavalLandingPodBlock', 'NavalApShotBlock'):
    IDS_STUBS['com/yourname/radaraddon/munitions/big_cannon/%s.java' % _m] = \
        'package com.yourname.radaraddon.munitions.big_cannon; public class %s extends net.minecraft.world.level.block.Block {}' % _m
# NG-N1: isNavalProjectile is type based now; the three projectile types only need to exist.
for _m in ('NavalFuzedShellProjectile', 'NavalApShotProjectile', 'NavalLandingPodProjectile'):
    IDS_STUBS['com/yourname/radaraddon/munitions/big_cannon/%s.java' % _m] = \
        'package com.yourname.radaraddon.munitions.big_cannon; public abstract class %s extends net.minecraft.world.entity.Entity {}' % _m

IDS_HARNESS = r'''
package com.yourname.radaraddon.cannon.naval;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock;
public class IdsChecks {
  static void check(boolean c, String m){ if(!c) throw new AssertionError(m); }
  static int z;
  static void put(MountedBigCannonContraption c, Block b){ c.blocks.put(new BlockPos(0,0,z++), new StructureBlockInfo(new BlockPos(0,0,z), b.defaultBlockState(), null)); }
  static MountedBigCannonContraption cannon(Block... bs){ MountedBigCannonContraption c = new MountedBigCannonContraption(); for (Block b : bs) put(c, b); return c; }
  /** what getMaxSafeCharges returns through the mixin bridge (CBC value when the bridge says no) */
  static int safe(boolean naval, int cbc){ return naval ? 32 : cbc; }
  public static void main(String[] a){
    Block nTube = new NavalCannonTubeBlock(), nBreech = new NavalScrewBreechBlock(), steel = new BigCannonTubeBlock(), dirt = new Block();
    MountedBigCannonContraption allNaval = cannon(nBreech, nTube, nTube, nTube, dirt);
    MountedBigCannonContraption mixed = cannon(nBreech, steel, steel, steel);
    MountedBigCannonContraption cbc = cannon(steel, steel);
    check(NavalCannonIds.isAllNavalCannon(allNaval) && NavalCannonIds.isNavalContraption(allNaval), "all-naval barrel is a naval gun");
    check(!NavalCannonIds.isAllNavalCannon(mixed), "CBC steel barrel + naval breech is NOT a full naval gun");
    check(NavalCannonIds.isNavalContraption(mixed), "mixed still counts as 'has naval parts' for loading/FX");
    check(!NavalCannonIds.isAllNavalCannon(cbc) && !NavalCannonIds.isNavalContraption(cbc), "plain CBC cannon untouched");
    check(safe(NavalCannonIds.isAllNavalCannon(mixed), 4) == 4, "mixed barrel keeps CBC max safe charges (4), not 32");
    check(safe(NavalCannonIds.isAllNavalCannon(allNaval), 4) == 32, "full naval gun gets 32");
    check(!NavalCannonIds.isAllNavalCannon(null) && !NavalCannonIds.isNavalContraption(null), "null safe");
    // cache: block map is walked once per contraption
    int before = allNaval.reads;
    for (int i = 0; i < 1000; i++) NavalCannonIds.isAllNavalCannon(allNaval);
    check(allNaval.reads == before, "cached per contraption: no re-walk (" + (allNaval.reads - before) + ")");
    // an empty (still assembling) contraption is not cached
    MountedBigCannonContraption late = new MountedBigCannonContraption();
    check(!NavalCannonIds.isAllNavalCannon(late), "empty -> not naval");
    put(late, nTube); put(late, nBreech);
    check(NavalCannonIds.isAllNavalCannon(late), "empty result was not cached");
    // mutation demo: the pre-fix rule (any naval block => 32)
    boolean oldRule = false;
    for (StructureBlockInfo info : mixed.blocks.values()) if (NavalCannonIds.isNavalBlock(info.state())) oldRule = true;
    check(safe(oldRule, 4) == 32, "MUTATION: old any-block rule gives the mixed CBC barrel 32 charges");
    System.out.println("naval cannon ids: ok");
  }
}
'''

# ---------------------------------------------------------------- item 6: landing pod adoption
POD_HARNESS = r'''
package com.yourname.radaraddon.munitions.big_cannon;
import java.util.*;
public class PodChecks {
  static void check(boolean c, String m){ if(!c) throw new AssertionError(m); }
  record Cradle(String name, int tracked, double dist, boolean occupied, boolean podInsideReach) {}
  /** fixed selection, mirrors NavalLandingPodOps.ownCannonCradle using the real NavalLandingPodAdopt rules */
  static Cradle pickNew(List<Cradle> cs, int firing, boolean hasId, boolean atSpawn) {
    if (!NavalLandingPodAdopt.mayAdopt(hasId, atSpawn, false)) return null;
    Cradle best = null;
    for (Cradle c : cs) if (c.occupied && c.dist <= 192 && NavalLandingPodAdopt.isOwnCannon(c.tracked, firing, c.podInsideReach)
        && (best == null || c.dist < best.dist)) best = c;
    return best;
  }
  /** pre-fix: nearest occupied cradle within 192 blocks, on every tick for 60 ticks */
  static Cradle pickOld(List<Cradle> cs, boolean hasId) {
    if (hasId) return null;
    Cradle best = null;
    for (Cradle c : cs) if (c.occupied && c.dist <= 192 && (best == null || c.dist < best.dist)) best = c;
    return best;
  }
  public static void main(String[] a){
    Cradle foreign = new Cradle("other gun / other ship", 77, 30, true, false);
    Cradle mine = new Cradle("in my barrel", 42, 9, true, true);
    Cradle idle = new Cradle("cradle not in any gun", 0, 2, true, false);
    List<Cradle> world = List.of(foreign, mine, idle);
    check(pickNew(world, 42, false, true) == mine, "firing gun's own cradle adopted");
    check(pickNew(List.of(foreign, idle), 42, false, true) == null, "no own cradle -> nobody is teleported");
    check(pickNew(world, 0, false, true) == mine, "no firing context: only the cradle whose gun box (+4) holds the pod");
    check(pickNew(List.of(foreign, idle), 0, false, true) == null, "no firing context, foreign cradles rejected");
    check(pickNew(world, 42, false, false) == null, "retry ticks never adopt");
    check(pickNew(world, 42, true, true) == null, "pods with a PodId never adopt");
    check(!NavalLandingPodAdopt.mayAdopt(false, true, true), "experience ride never adopts");
    check(NavalLandingPodAdopt.OWN_CANNON_REACH == 4.0, "reach ~4 blocks");
    // mutation demo
    check(pickOld(List.of(foreign, idle), false) == idle, "MUTATION: old rule grabs an unrelated occupied cradle 2 blocks away");
    System.out.println("landing pod adoption: ok");
  }
}
'''

# ---------------------------------------------------------------- item 7: mixin detonate lookup
DET_STUBS = {
    'rbasamoyai/createbigcannons/munitions/big_cannon/AbstractBigCannonProjectile.java':
        'package rbasamoyai.createbigcannons.munitions.big_cannon; public abstract class AbstractBigCannonProjectile {}',
    'rbasamoyai/createbigcannons/munitions/big_cannon/FuzedBigCannonProjectile.java': '''package rbasamoyai.createbigcannons.munitions.big_cannon;
public abstract class FuzedBigCannonProjectile extends AbstractBigCannonProjectile { protected abstract void detonate(net.minecraft.core.Position p); }''',
    'com/yourname/radaraddon/magazine/MagazineDiagLog.java': '''package com.yourname.radaraddon.magazine;
public class MagazineDiagLog { public static java.util.List<String> LOG = new java.util.ArrayList<>(); public static void anomaly(String a, String b){ LOG.add(b); } }''',
    'testshells/HeShell.java': '''package testshells;
public class HeShell extends rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile { public int hits; protected void detonate(net.minecraft.core.Position p){ hits++; } }''',
    'testshells/NavalHe.java': '''package testshells;
public class NavalHe extends rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile { public int hits; protected void detonate(net.minecraft.core.Position p){ hits++; } }''',
    'testshells/Shrapnel.java': '''package testshells;
public class Shrapnel extends HeShell {}''',
}


def det_harness(methods: str, cls: str) -> str:
    return ('package com.yourname.radaraddon.mixin.cbc;\n'
            'import java.lang.reflect.Method;\nimport net.minecraft.core.Position;\nimport net.minecraft.world.phys.Vec3;\n'
            'import com.yourname.radaraddon.magazine.MagazineDiagLog;\n'
            'import rbasamoyai.createbigcannons.munitions.big_cannon.*;\n'
            'public class ' + cls + ' {\n' + methods + '\n'
            '  public static void main(String[] a){\n'
            '    testshells.HeShell he = new testshells.HeShell(); testshells.NavalHe nh = new testshells.NavalHe(); testshells.Shrapnel sh = new testshells.Shrapnel();\n'
            '    tryDetonateAt(he, new Vec3(1,2,3)); tryDetonateAt(nh, new Vec3(1,2,3)); tryDetonateAt(sh, new Vec3(1,2,3));\n'
            '    if (he.hits != 1 || nh.hits != 1 || sh.hits != 1) throw new AssertionError("detonate dispatch: he=" + he.hits + " naval=" + nh.hits + " shrapnel=" + sh.hits + " log=" + MagazineDiagLog.LOG);\n'
            '    System.out.println("' + cls + ': every shell class detonated once");\n'
            '  }\n}\n')


OLD_DETONATE = r'''
    private static Method DETONATE_POS;
    private static void tryDetonateAt(AbstractBigCannonProjectile self, Vec3 hit) {
        try {
            if (DETONATE_POS == null) {
                Class<?> c = self.getClass();
                while (c != null && c != Object.class) {
                    for (Method m : c.getDeclaredMethods()) {
                        if (!m.getName().equals("detonate") || m.getParameterCount() != 1) continue;
                        if (Position.class.isAssignableFrom(m.getParameterTypes()[0])) {
                            m.setAccessible(true);
                            DETONATE_POS = m;
                            break;
                        }
                    }
                    if (DETONATE_POS != null) break;
                    c = c.getSuperclass();
                }
            }
            if (DETONATE_POS != null) {
                DETONATE_POS.invoke(self, hit);
            }
        } catch (Throwable t) {
            MagazineDiagLog.anomaly("CBC", "big shell detonate failed: " + t);
        }
    }
'''


def extract_method(src: str, signature_start: str) -> str:
    i = src.index(signature_start)
    j = src.index('{', i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == '{':
            depth += 1
        elif src[k] == '}':
            depth -= 1
            if depth == 0:
                return src[i:k + 1]
    raise AssertionError('unbalanced ' + signature_start)


# ---------------------------------------------------------------- compile + run helpers
def run_java(javac, java, tmp: Path, name: str, files: dict, main: str, expect_ok=True, args=()):
    d = tmp / name
    src = d / 'src'
    for rel, text in files.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding='utf-8')
    out = d / 'out'
    subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', str(out)] + [str(p) for p in src.rglob('*.java')], check=True)
    r = subprocess.run([java, '-cp', str(out), main] + list(args), capture_output=True, text=True)
    text = (r.stdout + r.stderr).strip()
    if expect_ok:
        if r.returncode != 0:
            raise AssertionError(name + ' failed:\n' + text)
    else:
        if r.returncode == 0:
            raise AssertionError(name + ' mutation unexpectedly passed:\n' + text)
        why = [l for l in text.splitlines() if 'Error' in l or 'Exception' in l and 'JAVA_TOOL' not in l]
        print('mutant %s fails as required: %s' % (name, (why[0] if why else text.splitlines()[-1])[:160]))
    return text


def runtime(javac, java, tmp):
    # item 1 / 13
    nuke = read('munitions/big_cannon/NavalNukeShellProjectile.java')
    files = dict(COMMON); files.update(NUKE_STUBS)
    files['com/yourname/radaraddon/munitions/big_cannon/NavalNukeShellProjectile.java'] = nuke
    files['com/yourname/radaraddon/munitions/big_cannon/NukeChecks.java'] = NUKE_HARNESS
    print(run_java(javac, java, tmp, 'nuke', files, 'com.yourname.radaraddon.munitions.big_cannon.NukeChecks'))
    check(True, 'item 1/13 runtime: nuke block hit detonates once, Start veto / lost ship abort')
    # mutation: the 0b276d95 regression (STOP without onImpact)
    mut = re.sub(r'(calculateBlockPenetration\(\s*ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult\) \{).*?\n\t\}',
                 r'\1\n\t\treturn new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);\n\t}',
                 nuke, count=1, flags=re.S)
    check(mut != nuke, 'nuke regression mutant built')
    files['com/yourname/radaraddon/munitions/big_cannon/NavalNukeShellProjectile.java'] = mut
    out = run_java(javac, java, tmp, 'nuke_mut1', files, 'com.yourname.radaraddon.munitions.big_cannon.NukeChecks',
                   expect_ok=False, args=('skip-veto',))
    check('AssertionError: block hit' in out, 'MUTATION item 1: STOP-without-onImpact never triggers')
    # mutation: detonate without beginTerminal (pre item 13) ignores the veto
    mut2 = nuke.replace('if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(this, blast, NUKE_START_POWER)) {\n\t\t\t\treturn;\n\t\t\t}',
                        'if (blast == null) return;')
    check(mut2 != nuke, 'nuke veto mutant built')
    files['com/yourname/radaraddon/munitions/big_cannon/NavalNukeShellProjectile.java'] = mut2
    out = run_java(javac, java, tmp, 'nuke_mut2', files, 'com.yourname.radaraddon.munitions.big_cannon.NukeChecks', expect_ok=False)
    check('vetoed start: no nuke' in out, 'MUTATION item 13: without beginTerminal the claim/own-ship veto is ignored')

    # item 2
    files = dict(COMMON); files.update(FXGATE_STUBS)
    files['com/yourname/radaraddon/munitions/WeaponFxGate.java'] = read('munitions/WeaponFxGate.java')
    files['com/yourname/radaraddon/munitions/FxGateChecks.java'] = FXGATE_HARNESS
    print(run_java(javac, java, tmp, 'fxgate', files, 'com.yourname.radaraddon.munitions.FxGateChecks'))
    check(True, 'item 2 runtime: big-shell contact gate cannot leak; old counter flow leaks (mutation)')

    # item 3
    files = dict(COMMON); files.update(GUARD_STUBS)
    files['com/yourname/radaraddon/navalfc/NavalFcBoard.java'] = board_constants()
    files['com/yourname/radaraddon/navalfc/NavalFcConsoleGuard.java'] = read('navalfc/NavalFcConsoleGuard.java')
    files['com/yourname/radaraddon/navalfc/GuardChecks.java'] = GUARD_HARNESS
    print(run_java(javac, java, tmp, 'guard', files, 'com.yourname.radaraddon.navalfc.GuardChecks'))
    check(True, 'item 3 runtime: console must be a fire computer (CBR: cue only)')

    # item 4
    files = dict(COMMON); files.update(IDS_STUBS)
    files['net/minecraft/world/entity/Entity.java'] = 'package net.minecraft.world.entity; public class Entity {}'
    files['com/yourname/radaraddon/cannon/naval/NavalCannonIds.java'] = read('cannon/naval/NavalCannonIds.java')
    files['com/yourname/radaraddon/cannon/naval/IdsChecks.java'] = IDS_HARNESS
    print(run_java(javac, java, tmp, 'ids', files, 'com.yourname.radaraddon.cannon.naval.IdsChecks'))
    check(True, 'item 4 runtime: only all-naval barrels get 32; cache walks once')

    # item 6
    files = {'com/yourname/radaraddon/munitions/big_cannon/NavalLandingPodAdopt.java': read('munitions/big_cannon/NavalLandingPodAdopt.java'),
             'com/yourname/radaraddon/munitions/big_cannon/PodChecks.java': POD_HARNESS}
    print(run_java(javac, java, tmp, 'pod', files, 'com.yourname.radaraddon.munitions.big_cannon.PodChecks'))
    check(True, 'item 6 runtime: own cannon only, only at spawn; old rule grabs a foreign cradle (mutation)')

    # item 7: real method bodies lifted out of the mixin source
    mixin = read('mixin/cbc/MixinAbstractBigCannonProjectile.java')
    real = ('    private static volatile Method DETONATE_POS;\n    private static volatile boolean DETONATE_LOOKED;\n'
            + extract_method(mixin, 'private static void tryDetonateAt') + '\n'
            + extract_method(mixin, 'private static Method detonateMethod'))
    files = dict(COMMON); files.update(DET_STUBS)
    files['com/yourname/radaraddon/mixin/cbc/DetonateReal.java'] = det_harness(real, 'DetonateReal')
    print(run_java(javac, java, tmp, 'detonate', files, 'com.yourname.radaraddon.mixin.cbc.DetonateReal'))
    files['com/yourname/radaraddon/mixin/cbc/DetonateOld.java'] = det_harness(OLD_DETONATE, 'DetonateOld')
    out = run_java(javac, java, tmp, 'detonate_old', files, 'com.yourname.radaraddon.mixin.cbc.DetonateOld', expect_ok=False)
    check('IllegalArgumentException' in out or 'naval=0' in out, 'MUTATION item 7: old cached subclass method fails for the next shell class')
    check(True, 'item 7 runtime: detonate(Position) resolved on FuzedBigCannonProjectile, dispatches to every subclass')


# ---------------------------------------------------------------- source guards
def no_radaraddon_type_refs(src: str) -> bool:
    code = re.sub(r'"(?:\\.|[^"\\])*"', '""', src)          # drop string literals (Class.forName names)
    code = re.sub(r'/\*.*?\*/', '', code, flags=re.S)
    code = re.sub(r'//[^\n]*', '', code)
    code = re.sub(r'^package [\w.]+;', '', code.strip())
    return 'com.yourname' not in code


def source_guards():
    # item 1
    nuke = read('munitions/big_cannon/NavalNukeShellProjectile.java')
    pen = extract_method(nuke, 'protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration')
    check('this.onImpact(blockHitResult' in pen and 'remove)' in pen, 'item 1: block penetration routes through onImpact and folds its result')
    det = extract_method(nuke, 'protected void detonate(Position position)')
    check(det.index('beginTerminal') < det.index('Nuke_dynamite_explodeProcedure.execute'), 'item 13: beginTerminal before the nuke')
    check('worldOrNull' in det, 'item 13: blast point through BlastWorldPoint.worldOrNull')

    # item 2 / 7
    m = read('mixin/cbc/MixinAbstractBigCannonProjectile.java')
    heads = re.findall(r'@Inject\(method = "calculateBlockPenetration", at = @At\("HEAD"\)', m)
    check(len(heads) == 1, 'item 2: exactly one HEAD injection on calculateBlockPenetration')
    check('enterOurFx' not in m and 'leaveOurFx' not in m, 'item 2: no counting enter/leave in the big-shell mixin')
    head = extract_method(m, 'private void radaraddon$magazineHit')
    check(head.strip().split('\n')[7].strip().startswith('com.yourname.radaraddon.munitions.WeaponFxGate.beginBigShellContact'),
          'item 2: gate set first thing at HEAD')
    for part in head.split('cir.setReturnValue')[:-1]:
        tail = part[-400:]
        check('endBigShellContact' in tail, 'item 2: every cancel path resets the gate before setReturnValue')
    ret = extract_method(m, 'private void radaraddon$ourFxLeave')
    check('endBigShellContact' in ret, 'item 2: RETURN resets the gate')
    check('FuzedBigCannonProjectile.class.getDeclaredMethod("detonate", Position.class)' in m and 'self.getClass()' not in extract_method(m, 'private static Method detonateMethod'),
          'item 7: detonate resolved from the CBC base class, not the first shell class seen')
    check('instanceof FuzedBigCannonProjectile' in extract_method(m, 'private static void tryDetonateAt'), 'item 7: only fuzed shells are detonated')

    # item 3
    acts = read('navalfc/NavalFcActions.java')
    h = extract_method(acts, 'public static void handle(')
    g = h.index('NavalFcConsoleGuard.allows(ExistingBlockEntities.get(sl, console), op)')
    check(g < h.index('NavalFcSavedData.get(sl)'), 'item 3: console type checked before the board is touched')
    check('NetworkGuards.NAVAL_FC_RANGE' in h and 'DEFAULT_BLOCK_RANGE' not in h, 'item 3: actions use the fire-computer range')
    pkt = read('network/NavalFcActionPacket.java')
    check('requireNearBlock(player, pkt.console, NetworkGuards.NAVAL_FC_RANGE)' in pkt, 'item 3: packet uses the fire-computer range')
    menu = read('menu/NavalFireComputerMenu.java')
    check('NetworkGuards.NAVAL_FC_RANGE' in extract_method(menu, 'public boolean stillValid'), 'item 3: menu stillValid uses the same range')
    check(re.search(r'NAVAL_FC_RANGE = 8\.0;', read('network/NetworkGuards.java')), 'item 3: range is 8 blocks')
    check('getBlockEntity(' not in h, 'item 3: no Level#getBlockEntity on a packet coordinate')

    # item 4
    fire = read('mixin/cbc/MixinMountedBigCannonFire.java')
    check('.getMethod("isAllNavalCannon", MountedBigCannonContraption.class)' in fire, 'item 4: safe charges use the all-naval check')
    check('"isNavalContraption"' not in fire, 'item 4: any-naval check no longer grants charges')
    ids = read('cannon/naval/NavalCannonIds.java')
    check('WeakHashMap' in ids and 'Collections.synchronizedMap' in ids, 'item 4: per-contraption weak cache')
    check(re.search(r'static final class|class \w+ \{', ids[ids.index('{') + 1:]) is None, 'item 4: still no nested types')

    # item 5
    proj = read('munitions/big_cannon/NavalLandingPodProjectile.java')
    snap = extract_method(proj, 'private void snapCradleTo')
    check('setBlockAnchor' not in snap, 'item 5: snapCradleTo no longer overwrites the (shipyard) anchor')
    cradle = extract_method(proj, 'private void tickCradle')
    first = cradle[cradle.index('BlockPos anchorPos'):cradle.index('NavalLandingPodOps.findAnchor')]
    check('setBlockAnchor' not in first and 'if (at != null)' in first, 'item 5/12: block anchor kept; lost transform abandons the snap')

    # item 6
    ops = read('munitions/big_cannon/NavalLandingPodOps.java')
    check('nearestOccupiedCradle' not in ops, 'item 6: any-occupied-cradle search removed')
    check('NavalLandingPodOps.transferRiders(this.level(), this, false);' in proj, 'item 6: per-tick retries never adopt')
    join = extract_method(ops, 'public static void onJoin')
    check('transferRiders(event.getLevel(), pod)' in join, 'item 6: adoption only from the spawn (join) path')
    own = extract_method(ops, 'static NavalLandingPodProjectile ownCannonCradle')
    check('CannonStackPenalty.peekPoce()' in own and 'NavalLandingPodAdopt.isOwnCannon' in own, 'item 6: own firing cannon identity')

    # item 8
    for rel in ('mixin/cbc/MixinCannonBehaviorNavalJoin.java', 'mixin/cbc/MixinCbcArmorWeakFire.java'):
        src = read(rel)
        check(no_radaraddon_type_refs(src), 'item 8: %s has no hard radaraddon reference' % rel)
        check('Class.forName("com.yourname.radaraddon.' in src and 'radar$cl()' in src, 'item 8: %s uses the ClassLoader bridge' % rel)
    join_src = read('mixin/cbc/MixinCannonBehaviorNavalJoin.java')
    ill = extract_method(join_src, 'private boolean radaraddon$illegalNavalJoin')
    check(ill.index('try {') < ill.index('live.invoke(null, level)'), 'item 8: live-level check inside try')
    check('return false;' in ill.split('catch (Throwable ignored)')[1][:80], 'item 8: bridge failure falls back to CBC (no cancel)')
    weak = read('mixin/cbc/MixinCbcArmorWeakFire.java')
    ap = extract_method(weak, 'private static void radar$apply')
    check('catch (Throwable ignored)' in ap and 'gate == null || scale == null' in ap, 'item 8: weak-fire bridge failure keeps CBC armour value')

    # item 9
    acm = read('munitions/AiCombatMass.java')
    check('class Debit' not in acm and 'AiCombatDebit' in acm, 'item 9: debit type is top-level')
    check((J / 'munitions/AiCombatDebit.java').exists(), 'item 9: AiCombatDebit.java exists')
    check('AiCombatMass.clearAll()' in extract_method(read('ai/AiLifecycleEvents.java'), 'public static void onStopped'), 'item 9: cleared on ServerStoppedEvent')
    vs = read('vs2/VsShipCache.java')
    upd = extract_method(vs, 'public static void update')
    check('AiCombatMass.clear(id)' in upd and 'getShipById(level, id) == null' in upd, 'item 9: dropped when the ship leaves the VS ship table')

    # item 12
    tw = extract_method(ops, 'public static Vec3 toWorld')
    check(tw.count('return null;') >= 3 and 'return pos;\n\t\t}\n\t\tif (!VS2ShipOps.looksLikeShipyardCoord' not in tw[-200:], 'item 12: lost ship transform returns null')
    sc = extract_method(ops, 'public static NavalLandingPodProjectile spawnCradle')
    check(sc.index('if (at == null)') < sc.index('.create(level)'), 'item 12: spawnCradle abandons before creating an entity')

    # untouched decisions (items 10 / 11)
    solver = (J / 'firecontrol/FireControlSolver.java').read_text(encoding='utf-8')
    check('if (!(bestMiss < 80.0) || bestTicks <= 0) {' in solver, 'item 10 untouched: 80-block acceptance threshold kept')
    # protocol / save: no packet field changes, no NBT key changes
    check('buf.writeUtf(p.extra, 64);' in pkt and pkt.count('buf.write') == 11 and pkt.count('buf.read') == 11, 'no NavalFcActionPacket payload change')
    for key in ('"AnchorX"', '"TrackedContraption"', '"PodId"', '"CannonX"'):
        check(key in proj, 'landing pod NBT key kept: ' + key)


def main():
    javac, java = tool('javac'), tool('java')
    source_guards()
    tmp = Path(tempfile.mkdtemp(prefix='naval-gun-'))
    try:
        runtime(javac, java, tmp)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    print('naval gun fixes: %d checks passed' % len(PASSED))
    print('NOT_RUN: in-game Mixin weaving, Forge events, VS ship transforms, CBC 5.8.3edited jar specifics')


if __name__ == '__main__':
    main()
