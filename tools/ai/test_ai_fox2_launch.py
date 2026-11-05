"""Real TacWeapons missile entry + real scene/seeker, with registry/spawn boundaries observed."""
from pathlib import Path
import subprocess
from test_ir_vehicle_capture import run, S, P, ROOT
from test_kg_bay_runtime import method

def sources(body):
    extra = {
        P+'ai/tac/TacWeapons.java': '''package com.yourname.radaraddon.ai.tac;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;import net.minecraft.world.entity.*;import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;import net.minecraftforge.registries.ForgeRegistries;
import com.yourname.radaraddon.ai.*;import com.yourname.radaraddon.*;
import com.yourname.radaraddon.guidance.aam.AamKind;import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.munitions.TaovHeBlast;public class TacWeapons {'''+body+'}',
        'net/minecraft/resources/ResourceLocation.java':'package net.minecraft.resources;public record ResourceLocation(String id){}',
        'net/minecraft/world/entity/EntityType.java':'''package net.minecraft.world.entity;public class EntityType<T extends Entity>{public static int created;public Entity create(net.minecraft.server.level.ServerLevel l){created++;return new Entity(l);}}''',
        'net/minecraftforge/registries/ForgeRegistries.java':'''package net.minecraftforge.registries;public class ForgeRegistries {public static Registry ENTITY_TYPES=new Registry();public static class Registry {public net.minecraft.world.entity.EntityType<?> getValue(Object id){return new net.minecraft.world.entity.EntityType<>();}}}''',
        P+'ai/AiMissilePath.java':'''package com.yourname.radaraddon.ai;public class AiMissilePath{public static boolean clear(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return true;}}''',
        P+'ai/BvrAirShot.java':'''package com.yourname.radaraddon.ai;import net.minecraft.resources.ResourceLocation;public class BvrAirShot{public static ResourceLocation CLOSE=new ResourceLocation("close"),FAR=new ResourceLocation("far");public static float he(Object o){return 10;}}''',
        P+'ai/BvrShotWindow.java':'''package com.yourname.radaraddon.ai;import net.minecraft.world.phys.Vec3;public class BvrShotWindow{public static Vec3 launchDir(Vec3 a,Vec3 b){return b.subtract(a).normalize();}public static void lookAlong(net.minecraft.world.entity.Entity e,Vec3 d){}}''',
        P+'ai/BvrBioBurst.java':'package com.yourname.radaraddon.ai;public class BvrBioBurst{public static String TAG="bio";}',
        P+'ai/AiMissileKind.java':'package com.yourname.radaraddon.ai;public enum AiMissileKind{FAR2;public int id(){return 2;}}',
        P+'ai/tac/TacSense.java':'''package com.yourname.radaraddon.ai.tac;public class TacSense{public static net.minecraft.core.BlockPos brainPos(Object ship){return new net.minecraft.core.BlockPos(0,100,0);}}''',
        P+'bread/procedures/RackVsLaunch.java':'''package com.yourname.radaraddon.bread.procedures;public class RackVsLaunch{public static void stampShipVelocityBeforeSpawn(net.minecraft.world.entity.Entity e,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){e.getPersistentData().putBoolean("stamped",true);}}''',
        P+'munitions/TaovHeBlast.java':'package com.yourname.radaraddon.munitions;public class TaovHeBlast{public static String NBT_AI_HE="he";}',
        P+'MissileGuidanceSystem.java':'''package com.yourname.radaraddon;public class MissileGuidanceSystem{public static int radar;public static void register(net.minecraft.world.entity.Entity e,long id){radar++;}}''',
        P+'guidance/ir/IrSeekerFlight.java':'''package com.yourname.radaraddon.guidance.ir;public class IrSeekerFlight{public static void cue(net.minecraft.world.entity.Entity e,IrCue c){e.getPersistentData().putLong("capture",c.shipId);}}''',
        P+'guidance/aam/IrLaunchCueService.java':'package com.yourname.radaraddon.guidance.aam;public class IrLaunchCueService{public static String NBT_SHOT="shot";public static long nextShot(){return 1;}}',
    }
    extra[P+'BreadMissileVsSafety.java']=S[P+'BreadMissileVsSafety.java'].replace('public class BreadMissileVsSafety {','public class BreadMissileVsSafety {public static String NBT_ARM_TICKS="arm";')
    extra[P+'guidance/aam/AamKind.java']=S[P+'guidance/aam/AamKind.java'].replace('ARH_FOX3_FAR }','ARH_FOX3_FAR;public void tag(net.minecraft.world.entity.Entity e){e.getPersistentData().putBoolean("ir",this==IR_FOX2);} }')
    extra['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('private final Map', 'public void putBoolean(String k,boolean v){m.put(k,v);}public void putFloat(String k,float v){m.put(k,v);}public void putString(String k,String v){m.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));} private final Map')
    extra['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('public class Entity {','public class Entity {public net.minecraft.nbt.CompoundTag nbt=new net.minecraft.nbt.CompoundTag();public net.minecraft.nbt.CompoundTag getPersistentData(){return nbt;}public void setPos(Vec3 v){pos=v;}public void setDeltaMovement(Vec3 v){}')
    extra['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public long time=100;', '''public Entity last;public boolean addFreshEntity(Entity e){if(e.getPersistentData().getBoolean("ir")&&e.getPersistentData().getLong("capture")!=7)throw new AssertionError("IR cue must precede spawn");last=e;return true;}public long time=100;''')
    return extra

HARNESS='''import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.ai.tac.TacWeapons;import com.yourname.radaraddon.MissileGuidanceSystem;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.EntityType;
public class CaptureChecks{static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
public static void main(String[]args){var l=new ServerLevel();var p=new Vec3(0,100,0);var nose=new Vec3(0,0,1);var t=new Vec3(0,100,500);
IrSceneShips.snap.ships=new VsShipCache.CachedShip[]{new VsShipCache.CachedShip(7,t,Vec3.ZERO,5,5)};
ok(!TacWeapons.missile(l,8L,8,7,p,nose,t,true)&&EntityType.created==0,"cold target must not spawn a FOX2");
IrSceneShips.engine=IrSignature.JET*2;l.time+=2;
ok(!TacWeapons.missile(l,8L,8,7,p,nose,t,true)&&EntityType.created==0,"warming must not create ammo");l.time+=2;
ok(TacWeapons.missile(l,8L,8,7,p,nose,t,true),"hot captured AI may fire");
ok(l.last.nbt.getLong("capture")==7&&l.last.nbt.getLong("shot")>0,"actual captured target and shot handed off");
ok(l.last.nbt.getBoolean("stamped"),"carrier velocity stamped");ok(MissileGuidanceSystem.radar==0,"FOX2 never re-enters radar registration");
IrSceneShips.engine=0;IrRackSeeker.clear();l.time+=20;ok(TacWeapons.missile(l,8L,8,7,p,nose,t,false),"FOX3 retains radar path without IR gate");
ok(MissileGuidanceSystem.radar==1,"FOX3 radar registration retained");System.out.println("PASS "+n+" tactical launch assertions");}}
'''

if __name__=='__main__':
    body=method('ai/tac/TacWeapons.java','public static boolean missile(')
    print(run(extra=sources(body),harness=HARNESS),flush=True)
    old=subprocess.check_output(['git','show','647e346c9ed4:src/main/java/com/yourname/radaraddon/ai/tac/TacWeapons.java'],cwd=ROOT,text=True,encoding='utf-8')
    a=old.index('public static boolean missile(');b=old.index('\n\t/** One gun tick',a)
    try:run(extra=sources(old[a:b]),harness=HARNESS)
    except AssertionError as e:
        assert 'cold target must not spawn a FOX2' in str(e) or 'IR cue must precede spawn' in str(e),e
        print('PASS deployed 647e346c9ed4 compiled but fails launch behavior contract')
    else:raise AssertionError('deployed code unexpectedly passes')
