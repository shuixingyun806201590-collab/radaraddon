"""Execute production ghost-pilot ownership cleanup with small world/pilot boundary doubles."""
import subprocess
import tempfile
from pathlib import Path
from test_ds_learning_weapon import STUBS, SRC, JAVA

EXTRA = {
'net/minecraft/core/BlockPos.java': 'package net.minecraft.core; public class BlockPos {}',
'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity;
import net.minecraft.server.level.ServerLevel; import net.minecraft.core.BlockPos;
public class BlockEntity {public final ServerLevel world; public BlockEntity(ServerLevel w){world=w;}
 public Object getLevel(){return world;} public BlockPos getBlockPos(){return new BlockPos();}}''',
'test/ai_air/TestBlock.java': '''package test.ai_air; public class TestBlock extends net.minecraft.world.level.block.entity.BlockEntity {
public TestBlock(net.minecraft.server.level.ServerLevel l){super(l);}}''',
'com/yourname/radaraddon/deadlystrike/DsAirPilotClaim.java': '''package com.yourname.radaraddon.deadlystrike;
public class DsAirPilotClaim {public static boolean tryOnce(long id,long tick){return true;}}''',
'com/yourname/radaraddon/deadlystrike/DsNoxesSpar.java': '''package com.yourname.radaraddon.deadlystrike;
public class DsNoxesSpar {public static boolean ace(String s){return false;}public static String label(net.minecraft.server.level.ServerLevel l,long id){return "";}public static boolean rivals(String a,String b){return false;}}''',
'com/yourname/radaraddon/campaign/AcePilot.java': '''package com.yourname.radaraddon.campaign;
public class AcePilot {public static final String BLUEPRINT_NAME="FV-80";public static void note(Object l,long id,String n){}public static void drop(Object l,long id,Object s,String n){}public static boolean aceNear(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){return false;}}''',
'com/yourname/radaraddon/ai/AiContraptions.java': '''package com.yourname.radaraddon.ai;
public class AiContraptions {public static void ensure(Object l,long id,String n){}public static void strip(Object l,long id,String n){}}''',
'com/yourname/radaraddon/ai/AiInfoName.java': '''package com.yourname.radaraddon.ai;
public class AiInfoName {public static String of(Object ship){return "";}}''',
'com/yourname/radaraddon/ai/AiGunWhy.java': '''package com.yourname.radaraddon.ai;
public class AiGunWhy {public static void note(net.minecraft.server.level.ServerLevel l,long id,Object s,String b,String p){}}''',
'com/yourname/radaraddon/deadlystrike/DsRtbWhy.java': '''package com.yourname.radaraddon.deadlystrike;
public class DsRtbWhy {public static void seen(net.minecraft.server.level.ServerLevel l,long id){}}''',
'com/yourname/radaraddon/ai/BvrAirFitScan.java': '''package com.yourname.radaraddon.ai;
public class BvrAirFitScan {public static boolean brain,gear=true;
public static BvrAirFitScan scan(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return new BvrAirFitScan();}}''',
'com/yourname/radaraddon/ai/FighterAirPilot.java': '''package com.yourname.radaraddon.ai;
import com.yourname.radaraddon.deadlystrike.learn.*; import net.minecraft.server.level.ServerLevel; import net.minecraft.core.BlockPos;
public class FighterAirPilot {public static int removed; private DsLearnLease lease;
public void tick(ServerLevel l,BlockPos p,Object ship,long id){if(lease==null)lease=DsLearnPilot.attach(l,id,l.getGameTime());}
public void onRemoved(ServerLevel l,BlockPos p){removed++;DsLearnPilot.retire(lease,l.getGameTime());}}''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.core.BlockPos;
public class VS2ReflectionHelper {public static boolean loaded=true, known=true; public static boolean isLiveMinecraftLevel(ServerLevel l){return true;}
public static Object getShipManagingPos(ServerLevel l,BlockPos p){return new Object();} public static long getShipId(Object s){return 7;}
public static Object getShipById(ServerLevel l,long id){return known?new Object():null;}
public static Object getLoadedShipById(ServerLevel l,long id){return loaded?new Object():null;}
public static net.minecraft.world.phys.Vec3 getShipPos(Object s){return null;}}''',
}
HARNESS = r'''
import com.yourname.radaraddon.ai.*;
import com.yourname.radaraddon.deadlystrike.learn.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import test.ai_air.TestBlock;
public class GhostHarness {
 static int n;
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);n++;}
 public static void main(String[] args){
  ServerLevel a=new ServerLevel(); a.tick=1; DsLearnPilot.open(a);
  TestBlock block=new TestBlock(a); BvrAirGhost.tickFromAiBase(block);
  check(BvrAirGhost.isPiloted(7) && DsLearnPilot.attach(a,7,1)==null,"ghost owns one active lease");
  a.tick=42; BvrAirFitScan.brain=true; BvrAirGhost.tickFromAiBase(block);
  check(!BvrAirGhost.isPiloted(7) && FighterAirPilot.removed==1,"real brain replacement retires ghost");
  check(DsLearnPilot.attach(a,7,42)==null,"replacement cannot refire retirement tick");
  check(DsLearnPilot.attach(a,7,43)!=null,"ghost removal frees lease next tick");
  DsLearnPilot.close(a); BvrAirGhost.closeAll(); BvrAirFitScan.brain=false;
  ServerLevel b=new ServerLevel(); b.tick=1; DsLearnPilot.open(b); BvrAirGhost.tickFromAiBase(new TestBlock(b));
  b.tick=2; VS2ReflectionHelper.loaded=false; BvrAirGhost.prune(b);
  check(BvrAirGhost.isPiloted(7) && FighterAirPilot.removed==1,"known unloaded ship keeps its ghost");
  VS2ReflectionHelper.known=false; BvrAirGhost.prune(b);
  check(!BvrAirGhost.isPiloted(7) && FighterAirPilot.removed==2,"removed ship pruning retires lease");
  check(DsLearnPilot.attach(b,7,3)!=null,"removed ghost does not leak capacity");
  DsLearnPilot.close(b); VS2ReflectionHelper.loaded=true; VS2ReflectionHelper.known=true;
  ServerLevel c=new ServerLevel(); c.tick=1; DsLearnPilot.open(c); BvrAirGhost.tickFromAiBase(new TestBlock(c));
  c.tick=60; BvrAirGhost.prune(c);
  check(!BvrAirGhost.isPiloted(7) && FighterAirPilot.removed==3,"inactive controller pruning retires lease");
  c.tick=61; BvrAirGhost.tickFromAiBase(new TestBlock(c)); BvrAirGhost.closeWorld(c);
  check(!BvrAirGhost.isPiloted(7) && FighterAirPilot.removed==4,"world unload removes pilot and caches");
  DsLearnPilot.closeAll();
  System.out.println("PASS "+n+" ghost learning lifecycle");
 }
}
'''


def main():
    stubs = dict(STUBS)
    stubs.update(EXTRA)
    with tempfile.TemporaryDirectory(prefix='ds-ghost-') as directory:
        work = Path(directory)
        files = []
        for name, content in stubs.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding='utf-8')
            files.append(path)
        harness = work / 'GhostHarness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        files.extend([harness, SRC / 'ai/BvrAirGhost.java'])
        files.extend(sorted((SRC / 'deadlystrike/learn').glob('*.java')))
        subprocess.run([str(JAVA / 'javac.exe'), '-encoding', 'UTF-8', '-d', str(work), *map(str, files)], check=True)
        subprocess.run([str(JAVA / 'java.exe'), '-cp', str(work), 'GhostHarness'], check=True)


if __name__ == '__main__':
    main()
