"""AR-ANT A: airborne console must only auto-use dishes/AESA on its own VS ship.

Compiles the REAL radar/AntennaIndex.java against explicit game-boundary fixtures (VS ship lookup, chunks,
block entities, IFF rule copied from AntennaBindOps). No VS runtime, Forge or renderer is claimed.

Runs three passes:
  1. current source: every check must pass;
  2. baseline source (--base REV, default b75e0cf4 = integrate before AR-ANT): the repro checks (R*) must FAIL there
     (proves the harness reproduces the bug, not just the fix);
  3. mutations of the current source: each one must make at least one check fail.
Plus source contracts for the parts not compiled here (bind registration, packet field, protocol, blueprint).

Run: python tools/ai/test_airborne_ant.py [--base b75e0cf4]
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
IDX_REL = "src/main/java/com/yourname/radaraddon/radar/AntennaIndex.java"

STUBS = {
    "org/jetbrains/annotations/Nullable.java": """package org.jetbrains.annotations;
public @interface Nullable {}""",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public final class BlockPos {
 private final int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public BlockPos immutable(){return this;}
 public long asLong(){return (((long)x&0x3FFFFFFL)<<38)|(((long)z&0x3FFFFFFL)<<12)|((long)y&0xFFFL);}
 public static BlockPos of(long v){return new BlockPos((int)(v>>38),(int)(v<<52>>52),(int)(v<<26>>38));}
 public double distSqr(BlockPos o){double dx=x-o.x,dy=y-o.y,dz=z-o.z;return dx*dx+dy*dy+dz*dz;}
 @Override public boolean equals(Object o){return o instanceof BlockPos p&&p.x==x&&p.y==y&&p.z==z;}
 @Override public int hashCode(){return (y+z*31)*31+x;}
 @Override public String toString(){return "("+x+","+y+","+z+")";}
}""",
    "net/minecraft/resources/ResourceKey.java": """package net.minecraft.resources;
public final class ResourceKey<T> { public final String id; public ResourceKey(String id){this.id=id;}
 @Override public boolean equals(Object o){return o instanceof ResourceKey<?> k&&k.id.equals(id);}
 @Override public int hashCode(){return id.hashCode();} }""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
 public double distanceToSqr(Vec3 o){double a=x-o.x,b=y-o.y,c=z-o.z;return a*a+b*b+c*c;}
 public double distanceTo(Vec3 o){return Math.sqrt(distanceToSqr(o));} }""",
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.entity.BlockEntity;
public class Level {
 public final boolean isClientSide; private final net.minecraft.resources.ResourceKey<Level> dim;
 public final java.util.Map<BlockPos,BlockEntity> bes=new java.util.HashMap<>();
 /** VS ships this side knows about (client may not have received a ship yet). */
 public final java.util.Set<Long> knownShips=new java.util.HashSet<>();
 public Level(boolean client,String dim){isClientSide=client;this.dim=new net.minecraft.resources.ResourceKey<>(dim);}
 public net.minecraft.resources.ResourceKey<Level> dimension(){return dim;}
 public boolean hasChunk(int cx,int cz){return true;}
 public BlockEntity getBlockEntity(BlockPos p){return bes.get(p);}
 public <T extends BlockEntity> T put(T be){bes.put(be.getBlockPos(),be);be.setLevel(this);return be;}
}""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
 public ServerLevel(String dim){super(false,dim);}
 public ServerLevel getChunkSource(){return this;}
 public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int cx,int cz){return new net.minecraft.world.level.chunk.LevelChunk(this);}
}""",
    "net/minecraft/server/level/ServerPlayer.java": """package net.minecraft.server.level;
public class ServerPlayer { public boolean hasPermissions(int l){return false;} }""",
    "net/minecraft/world/level/chunk/LevelChunk.java": """package net.minecraft.world.level.chunk;
public class LevelChunk { private final net.minecraft.world.level.Level l; public LevelChunk(net.minecraft.world.level.Level l){this.l=l;}
 public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos p){return l.getBlockEntity(p);} }""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": """package net.minecraft.world.level.block.entity;
public class BlockEntity { protected net.minecraft.world.level.Level level; protected final net.minecraft.core.BlockPos worldPosition;
 public BlockEntity(net.minecraft.core.BlockPos p){worldPosition=p;}
 public net.minecraft.core.BlockPos getBlockPos(){return worldPosition;}
 public void setLevel(net.minecraft.world.level.Level l){level=l;} }""",
    # VS boundary: a ship owns a shipyard x-band and maps it to world by a fixed offset.
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level; import net.minecraft.world.phys.Vec3;
public final class VS2ReflectionHelper {
 public record Ship(long id,int yardMinX,int yardMaxX,double wx,double wy,double wz){}
 public static final java.util.List<Ship> SHIPS=new java.util.ArrayList<>();
 public static boolean isVS2Present(){return true;}
 public static Object getShipManagingPos(Level level,BlockPos p){
  for(Ship s:SHIPS) if(p.getX()>=s.yardMinX&&p.getX()<=s.yardMaxX) return level.knownShips.contains(s.id)?s:null;
  return null; }
 public static long getShipId(Object s){return ((Ship)s).id;}
 public static Vec3 shipyardPosToWorld(Object o,double x,double y,double z){Ship s=(Ship)o;return new Vec3(x-s.yardMinX+s.wx,y+s.wy,z+s.wz);}
}""",
    "com/yourname/radaraddon/radar/ScanContext.java": """package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public final class ScanContext {
 /** Same body as the real ScanContext.ownShipId. */
 public static long ownShipId(Level level, BlockPos pos) {
  if (level == null || !VS2ReflectionHelper.isVS2Present()) return 0L;
  Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
  return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship); } }""",
    # IFF rule copied from AntennaBindOps.iffAllows (same-ship ok; near ground-ground ok; else equal non-zero IFF).
    "com/yourname/radaraddon/radar/AntennaBindOps.java": """package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.block.entity.*; import net.minecraft.core.BlockPos; import net.minecraft.server.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
public final class AntennaBindOps {
 public enum Kind { SEARCH, FCR, AIRBORNE, ECS, CONSOLE }
 public static final java.util.Map<Long,Integer> SHIP_IFF=new java.util.HashMap<>(); public static int GROUND_IFF=0;
 public static Kind kindOf(BlockEntity be){ if(be instanceof TrackingRadarBlockEntity)return Kind.FCR; if(be instanceof AirborneRadarBlockEntity)return Kind.AIRBORNE; if(be instanceof SearchRadarBlockEntity)return Kind.SEARCH; return null; }
 public static String sanitizeCallsign(String s){return s==null?"":s.trim();}
 public static boolean iffAllows(ServerLevel sl,BlockPos console,BlockPos dish,ServerPlayer p){
  boolean remote=!AntennaIndex.inWorldRange(sl,console,dish);
  long a=ScanContext.ownShipId(sl,console), b=ScanContext.ownShipId(sl,dish);
  if(a==b&&a!=0L)return true; if(a==0L&&b==0L&&!remote)return true;
  int ia=a!=0?SHIP_IFF.getOrDefault(a,0):GROUND_IFF, ib=b!=0?SHIP_IFF.getOrDefault(b,0):GROUND_IFF;
  return ia!=0&&ib!=0&&ia==ib; } }""",
    "com/yourname/radaraddon/block/entity/RadarAntennaBlockEntity.java": """package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
public class RadarAntennaBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public BlockPos owner; public final java.util.Set<BlockPos> share=new java.util.HashSet<>(); public boolean feed=true;
 public RadarAntennaBlockEntity(BlockPos p){super(p);}
 public boolean isExclusive(){return owner!=null;} public boolean isOwner(BlockPos c){return c!=null&&c.equals(owner);}
 public boolean isShareUser(BlockPos c){return share.contains(c);} public boolean hasFeed(){return feed;}
 public java.util.List<BlockPos> linkConsoles(){java.util.List<BlockPos> l=new java.util.ArrayList<>(share);if(owner!=null)l.add(owner);return l;}
 public void unbindConsole(BlockPos c){share.remove(c);if(isOwner(c))owner=null;} }""",
    "com/yourname/radaraddon/block/entity/AesaArrayBlockEntity.java": """package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
public class AesaArrayBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public final java.util.Set<Long> users=new java.util.HashSet<>();
 public AesaArrayBlockEntity(BlockPos p){super(p);}
 public boolean isAntennaAvailable(){return true;}
 public boolean isConsoleUser(BlockPos c){return c!=null&&users.contains(c.asLong());}
 public void addConsoleUser(BlockPos c){users.add(c.asLong());}
 public void removeConsoleUser(BlockPos c){users.remove(c.asLong());} }""",
    "com/yourname/radaraddon/block/entity/AirborneRadarBlockEntity.java": """package com.yourname.radaraddon.block.entity;
public class AirborneRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public net.minecraft.core.BlockPos bound; public AirborneRadarBlockEntity(net.minecraft.core.BlockPos p){super(p);}
 public net.minecraft.core.BlockPos getBoundAntennaPos(){return bound;} }""",
    "com/yourname/radaraddon/block/entity/SearchRadarBlockEntity.java": """package com.yourname.radaraddon.block.entity;
public class SearchRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public net.minecraft.core.BlockPos bound; public SearchRadarBlockEntity(net.minecraft.core.BlockPos p){super(p);}
 public net.minecraft.core.BlockPos getBoundAntennaPos(){return bound;} }""",
    "com/yourname/radaraddon/block/entity/TrackingRadarBlockEntity.java": """package com.yourname.radaraddon.block.entity;
public class TrackingRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public net.minecraft.core.BlockPos bound; public TrackingRadarBlockEntity(net.minecraft.core.BlockPos p){super(p);}
 public net.minecraft.core.BlockPos getBoundAntennaPos(){return bound;} }""",
    "com/yourname/radaraddon/block/entity/MissileWarningBlockEntity.java": """package com.yourname.radaraddon.block.entity;
public class MissileWarningBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public net.minecraft.core.BlockPos bound; public MissileWarningBlockEntity(net.minecraft.core.BlockPos p){super(p);}
 public net.minecraft.core.BlockPos getBoundAntennaPos(){return bound;} }""",
    # PL-008 D1: the console core is the fifth console kind (AntennaIndex reads its bound dish)
    "com/yourname/radaraddon/console/ConsoleCoreBlockEntity.java": """package com.yourname.radaraddon.console;
public class ConsoleCoreBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public net.minecraft.core.BlockPos bound; public ConsoleCoreBlockEntity(net.minecraft.core.BlockPos p){super(p);}
 public net.minecraft.core.BlockPos getBoundAntennaPos(){return bound;} }""",
}

HARNESS = r"""
import com.yourname.radaraddon.block.entity.*; import com.yourname.radaraddon.radar.*; import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.level.Level;
public class AntHarness {
 static int fails; static java.util.List<String> failed=new java.util.ArrayList<>();
 static void check(String id,boolean ok,String msg){System.out.println((ok?"PASS ":"FAIL ")+id+" "+msg);if(!ok){fails++;failed.add(id);}}
 static final int A=1_000_000, B=2_000_000, C=3_000_000, D=4_000_000;   // shipyard x-bands (ships 101..104)
 static ServerLevel sl; static Level cl;
 static void reset(){
  VS2ReflectionHelper.SHIPS.clear(); AntennaBindOps.SHIP_IFF.clear(); AntennaBindOps.GROUND_IFF=7;
  AntennaIndex.clearDimension(new net.minecraft.resources.ResourceKey<>("ow"));
  sl=new ServerLevel("ow"); cl=new Level(true,"ow");
  // plane A flies at world (0,100,0); carrier C at world (30,64,0); plane B (copy) at world (-30,100,0)
  ship(101,A,0,36,0); ship(102,B,30,0,0); ship(103,C,-30,36,0); ship(104,D,5,36,40);
  for(long id:new long[]{101,102,103,104}) AntennaBindOps.SHIP_IFF.put(id,7);   // everyone on one team: worst case
 }
 static void ship(long id,int x,double wx,double wy,double wz){VS2ReflectionHelper.SHIPS.add(new VS2ReflectionHelper.Ship(id,x,x+4000,wx,wy,wz));sl.knownShips.add(id);cl.knownShips.add(id);}
 static BlockPos p(int x,int y,int z){return new BlockPos(x,y,z);}
 static RadarAntennaBlockEntity dish(Level l,BlockPos p){RadarAntennaBlockEntity d=l.put(new RadarAntennaBlockEntity(p));AntennaIndex.upsert(l,p,ScanContext.ownShipId(l,p),true);return d;}
 static AesaArrayBlockEntity aesa(Level l,BlockPos p){AesaArrayBlockEntity a=l.put(new AesaArrayBlockEntity(p));AntennaIndex.upsert(l,p,ScanContext.ownShipId(l,p),true);return a;}
 static AirborneRadarBlockEntity console(Level l,BlockPos p,BlockPos bound){AirborneRadarBlockEntity c=l.put(new AirborneRadarBlockEntity(p));c.bound=bound;return c;}
 /** activeDishOf is new in AR-ANT; the baseline lacks it (reflection keeps the harness source identical). */
 static BlockPos active(Level l,BlockPos c){try{return (BlockPos)AntennaIndex.class.getMethod("activeDishOf",Level.class,BlockPos.class).invoke(null,l,c);}catch(NoSuchMethodException e){return null;}catch(Exception e){throw new RuntimeException(e);}}
 static String who(Object o){return o==null?"null":((net.minecraft.world.level.block.entity.BlockEntity)o).getBlockPos().toString();}

 public static void main(String[] a){
  // R1 copied plane: console NBT still points at the original plane's AESA (absolute shipyard coords).
  reset();
  AesaArrayBlockEntity origAesa=aesa(sl,p(D+16,64,0));          // original plane (ship 104), 40 m away, same IFF
  AesaArrayBlockEntity copyAesa=aesa(sl,p(C+16,64,0));          // the copy's own AESA
  console(sl,p(C+10,64,0),origAesa.getBlockPos());               // copy's console, never bound by anyone
  AesaArrayBlockEntity got=AntennaIndex.findAesaForConsole(sl,p(C+10,64,0));
  check("R1",got!=origAesa,"copied plane console must not drive another plane's AESA via stale bind: got "+who(got));
  check("R1b",!origAesa.getBlockPos().equals(active(sl,p(C+10,64,0))),"ANT 'in use' never reports the foreign AESA");

  // R2 airborne console not on a ship (plane built on the ground): ground SAM dish 12 m away must not auto-bind.
  reset();
  RadarAntennaBlockEntity sam=dish(sl,p(112,64,0));
  console(sl,p(100,64,0),null);
  RadarAntennaBlockEntity g2=AntennaIndex.findForConsole(sl,p(100,64,0));
  check("R2",g2==null,"airborne console with ship id 0 auto-picked ground dish "+who(g2));
  AesaArrayBlockEntity gAesa=aesa(sl,p(106,64,0));
  check("R2b",AntennaIndex.findAesaForConsole(sl,p(100,64,0))==null,"airborne console with ship id 0 auto-picked ground AESA");

  // R3 integrated server: the client copy of the plane's dish ticks before the client knows the ship (id 0).
  reset();
  dish(sl,p(A+14,64,0));
  cl.knownShips.remove(101L);
  dish(cl,p(A+14,64,0));                                         // client upsert, sid 0, same static JVM
  console(sl,p(A+10,64,0),null);
  RadarAntennaBlockEntity own3=AntennaIndex.findForConsole(sl,p(A+10,64,0));
  check("R3",own3!=null&&own3.getBlockPos().equals(p(A+14,64,0)),"server lost own dish after client upsert: got "+who(own3));

  // C1 control: flying plane, carrier dishes + ground dishes within 96 m world, unbound -> own dish only.
  reset();
  dish(sl,p(B+2,64,0)); aesa(sl,p(B+4,64,0)); dish(sl,p(20,64,0)); aesa(sl,p(22,64,0));
  RadarAntennaBlockEntity ownMech=dish(sl,p(A+30,64,0));
  console(sl,p(A+10,64,0),null);
  check("C1",AntennaIndex.findForConsole(sl,p(A+10,64,0))==ownMech,"unbound plane uses its own dish");
  check("C1b",AntennaIndex.findAesaForConsole(sl,p(A+10,64,0))==null,"no own AESA -> no AESA (carrier/ground AESA ignored)");
  AesaArrayBlockEntity ownAesa=aesa(sl,p(A+16,64,0));
  check("C1c",AntennaIndex.findAesaForConsole(sl,p(A+10,64,0))==ownAesa,"own AESA preferred");
  check("C1d",ownAesa.getBlockPos().equals(active(sl,p(A+10,64,0))),"activeDishOf = own AESA");

  // C2 explicit cross-ship AESA bind: registered + IFF -> used; unregistered / IFF mismatch -> not.
  reset();
  AesaArrayBlockEntity carA=aesa(sl,p(B+4,64,0));
  AirborneRadarBlockEntity pc=console(sl,p(A+10,64,0),carA.getBlockPos());
  carA.addConsoleUser(pc.getBlockPos());
  check("C2",AntennaIndex.findAesaForConsole(sl,pc.getBlockPos())==carA,"explicit registered carrier AESA bind is used");
  AntennaBindOps.SHIP_IFF.put(102L,9);
  check("C2b",AntennaIndex.findAesaForConsole(sl,pc.getBlockPos())==null,"IFF mismatch -> not used");
  AntennaBindOps.SHIP_IFF.put(102L,7);
  AntennaIndex.releaseConsole(sl,carA.getBlockPos(),pc.getBlockPos());
  check("C2c",!carA.isConsoleUser(pc.getBlockPos()),"releaseConsole clears AESA registration");
  check("C2d",AntennaIndex.findAesaForConsole(sl,pc.getBlockPos())==null,"after release the stale bind is LOST, not used");

  // C3 same-ship AESA bound without registration (saves before AR-ANT) keeps working.
  reset();
  AesaArrayBlockEntity own3a=aesa(sl,p(A+40,64,0)); aesa(sl,p(A+16,64,0));
  console(sl,p(A+10,64,0),own3a.getBlockPos());
  check("C3",AntennaIndex.findAesaForConsole(sl,p(A+10,64,0))==own3a,"same-ship bound AESA without registration still used");

  // C4 bound foreign mechanical dish never registered -> LOST (10-20 rule stays).
  reset();
  RadarAntennaBlockEntity carDish=dish(sl,p(B+2,64,0)); dish(sl,p(A+14,64,0));
  console(sl,p(A+10,64,0),carDish.getBlockPos());
  check("C4",AntennaIndex.findForConsole(sl,p(A+10,64,0))==null,"unregistered foreign dish not driven");
  carDish.share.add(p(A+10,64,0));
  check("C4b",AntennaIndex.findForConsole(sl,p(A+10,64,0))==carDish,"registered + IFF foreign dish is used (explicit bind)");

  // C5 ground search console keeps ground auto rule (48 blocks).
  reset();
  RadarAntennaBlockEntity gd=dish(sl,p(130,64,0));
  sl.put(new SearchRadarBlockEntity(p(100,64,0)));
  check("C5",AntennaIndex.findForConsole(sl,p(100,64,0))==gd,"ground search console still auto-uses near ground dish");

  // D1 defensive: index entry claims ship 101 but the block is not on ship 101 any more -> skipped.
  reset();
  sl.put(new RadarAntennaBlockEntity(p(A+20,64,0)));
  AntennaIndex.upsert(sl,p(A+20,64,0),101L,true);
  VS2ReflectionHelper.SHIPS.add(0,new VS2ReflectionHelper.Ship(105,A+18,A+22,0,0,0)); sl.knownShips.add(105L);
  console(sl,p(A+10,64,0),null);
  check("D1",AntennaIndex.findForConsole(sl,p(A+10,64,0))==null,"stale index ship id is re-checked live");

  System.out.println("FAILED="+String.join(",",failed));
  System.exit(fails==0?0:1);
 }
}
"""

MUTATIONS = [
    ("M1 drop AESA registration check", "&& (!(level instanceof ServerLevel) || aesa.isConsoleUser(console))", ""),
    ("M2 drop airborne ship-id-0 guard", "if (shipId == 0L && self instanceof AirborneRadarBlockEntity) return null;", ""),
    ("M3 shared client/server index", "return level.isClientSide ? BY_DIM_CLIENT : BY_DIM;", "return BY_DIM;"),
    ("M4 trust index ship id", "            if (!liveOnShip(level, e.pos(), shipId)) continue;\n            RadarAntennaBlockEntity", "            RadarAntennaBlockEntity"),
    ("M5 AESA auto on ground", "if (level == null || radarPos == null || shipId == 0L) return null;", "if (level == null || radarPos == null) return null;"),
    ("M6 release ignores AESA", "            aesa.removeConsoleUser(console);\n            return;", "            return;"),
]


def tool(name):
    t = shutil.which(name)
    if not t:
        sys.exit(f"{name} not found")
    return t


def run(index_src):
    with tempfile.TemporaryDirectory() as td:
        src = Path(td) / "src"
        out = Path(td) / "out"
        files = []
        for rel, body in STUBS.items():
            f = src / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(body, encoding="utf-8")
            files.append(str(f))
        f = src / "com/yourname/radaraddon/radar/AntennaIndex.java"
        f.write_text(index_src, encoding="utf-8")
        files.append(str(f))
        h = src / "AntHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        out.mkdir()
        c = subprocess.run([tool("javac"), "-encoding", "UTF-8", "-nowarn", "-d", str(out)] + files,
                           capture_output=True, text=True)
        if c.returncode != 0:
            return None, c.stderr
        r = subprocess.run([tool("java"), "-cp", str(out), "AntHarness"], capture_output=True, text=True)
        failed = re.search(r"FAILED=(.*)", r.stdout)
        ids = [x for x in (failed.group(1).split(",") if failed else []) if x]
        return ids, r.stdout


def contracts():
    bad = []
    rd = lambda rel: (J / rel).read_text(encoding="utf-8")
    ops = rd("radar/AntennaBindOps.java")
    i = ops.index("private static Result bindDish(")
    bd = ops[i:ops.index("public static Result setCallsign(")]
    if "aesa.addConsoleUser(console);" not in bd:
        bad.append("bindDish registers the airborne console on the AESA")
    if "AntennaIndex.releaseConsole(sl, current, console)" not in bd.split("RadarAntennaBlockEntity ant =")[0]:
        bad.append("AESA bind releases the previous dish/array via releaseConsole")
    if "AntennaIndex.findAesaForConsole(sl, console) != aesaBound" not in ops:
        bad.append("directory LOST for AESA uses the same rule as the real pick")
    if "AntennaIndex.activeDishOf(sl, console)" not in ops:
        bad.append("directory carries the dish actually in use")
    aesa = rd("block/entity/AesaArrayBlockEntity.java")
    for k in ('tag.putLongArray("AbUsers"', 'tag.getLongArray("AbUsers")', "AntennaIndex.drainPendingUnbinds(level, be);"):
        if k not in aesa:
            bad.append("AESA " + k)
    if '"DishCs"' not in aesa or 'tag.putString("DishCs"' not in aesa:
        bad.append("existing AESA NBT keys untouched")
    pkt = rd("network/AntennaDirectoryPacket.java")
    if "buf.writeBoolean(pkt.active != null);" not in pkt or "BlockPos active = buf.readBoolean() ? buf.readBlockPos() : null;" not in pkt:
        bad.append("packet encodes/decodes active pos")
    if pkt.index("buf.writeBoolean(pkt.active != null)") < pkt.index("buf.writeBoolean(pkt.remoteRf)"):
        bad.append("active written after remoteRf")
    net = rd("network/RadarAddonNetwork.java")
    m = re.search(r'PROTOCOL_VERSION = "(\d+)"', net)
    if not m or int(m.group(1)) < 372:
        bad.append("main channel protocol bumped (>=372)")
    bp = rd("blueprint/BlueprintBlockNbt.java")
    if 'tag.remove("AbUsers");' not in bp:
        bad.append("blueprint copies do not inherit AESA registrations")
    ab = rd("block/entity/AirborneRadarBlockEntity.java")
    if 'AntennaIndex.releaseConsole(sl, boundAnt, worldPosition)' not in ab:
        bad.append("airborne console removal releases its dish/array")
    return bad


def main():
    base = "b75e0cf4"  # integrate just before the AR-ANT merge (4bd42448); origin/integrate already carries the fix
    if "--base" in sys.argv:
        base = sys.argv[sys.argv.index("--base") + 1]
    cur = (ROOT / IDX_REL).read_text(encoding="utf-8")
    total_fail = 0

    ids, log = run(cur)
    print(log)
    if ids is None or ids:
        print("CURRENT SOURCE FAILED:", ids)
        total_fail += 1

    old = subprocess.run(["git", "-C", str(ROOT), "show", f"{base}:{IDX_REL}"], capture_output=True, text=True)
    if old.returncode == 0 and old.stdout != cur:
        # baseline has no AESA registration API calls; the stub tolerates that.
        bids, blog = run(old.stdout)
        print(f"--- baseline {base} ---")
        if bids is None:
            print("baseline did not compile against fixtures:", blog[-600:])
            total_fail += 1
        else:
            print("baseline failures:", bids)
            for rid in ("R1", "R2", "R2b", "R3"):
                if rid not in bids:
                    print(f"FAIL repro {rid} does not fail on baseline")
                    total_fail += 1
    else:
        print(f"--- baseline {base}: same as current or unavailable; repro pass skipped ---")

    for name, a, b in MUTATIONS:
        if cur.count(a) != 1:
            print("FAIL mutation anchor missing:", name)
            total_fail += 1
            continue
        mids, mlog = run(cur.replace(a, b))
        if mids is None:
            print("FAIL mutation did not compile:", name, mlog[:300])
            total_fail += 1
        elif not mids:
            print("FAIL mutation survived:", name)
            total_fail += 1
        else:
            print(f"mutation killed: {name} -> {','.join(mids)}")

    bad = contracts()
    for b in bad:
        print("FAIL contract", b)
    total_fail += len(bad)
    print("RESULT", "PASS" if total_fail == 0 else f"FAIL ({total_fail})")
    sys.exit(0 if total_fail == 0 else 1)


if __name__ == "__main__":
    main()
