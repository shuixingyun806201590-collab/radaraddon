#!/usr/bin/env python3
"""Compile all changed Java units together against real MC/Forge; unchanged project services are signature boundaries.

This is deliberately not ForgeGradle nor a game simulation. Every changed unit is
compiled unchanged; unchanged outer systems are explicitly listed declarations.
"""
from pathlib import Path
import hashlib,json,os,shutil,subprocess
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[3];BASE=ROOT/'src/main/java/com/yourname/radaraddon'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    subprocess.run(['python',str(HERE/'compile_projectile_api.py')],check=True)
    previous=json.loads((HERE/'evidence/projectile-api-command.json').read_text());javac=Path(previous[0])
    cp=previous[previous.index('-cp')+1]
    build=HERE/'build-joint-api'
    if build.exists():shutil.rmtree(build)
    build.mkdir();(build/'empty').mkdir();(build/'classes').mkdir()
    basic='import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.level.Level;import net.minecraft.world.phys.*;import java.util.*;'
    decl={
        'RadarAddonMod':'public final class RadarAddonMod { public static org.slf4j.Logger LOGGER; }',
        'world.FlightFramePressure':'public final class FlightFramePressure { public static native int local(); }',
        'fleet.FleetLauncherKind':'public final class FleetLauncherKind { public String id; }',
        'fleet.FleetRound':'public final class FleetRound { public native double halfLength(); }',
        'fleet.SamCatalog':'public final class SamCatalog { public static native String model(FleetRound r); }',
        'fleet.client.FleetIconCache':'public final class FleetIconCache { public static native boolean baking(); }',
        'campaign.siege.SiegeInfantrySource':'public interface SiegeInfantrySource {}',
        'campaign.CampaignCitySiege':'public final class CampaignCitySiege { public static volatile com.yourname.radaraddon.campaign.siege.SiegeInfantrySource infantry; }',
        'campaign.soldier.SoldierSource':'public final class SoldierSource implements com.yourname.radaraddon.campaign.siege.SiegeInfantrySource {}',
        'campaign.CampaignSavedData':basic+'public final class CampaignSavedData { public static native CampaignSavedData get(ServerLevel l); }',
        'campaign.CampaignIntel':basic+'public final class CampaignIntel { public static native long playerShip(ServerPlayer p); public static native Vec3 playerPos(ServerPlayer p); public static native boolean exempt(CampaignSavedData d,ServerPlayer p); }',
        'campaign.CampaignGepardGun':basic+'public final class CampaignGepardGun { public static native boolean friendlyInLine(ServerLevel l,Vec3 a,Vec3 b,long ship); }',
        'aps.CiwsVsTargeting':basic+'public final class CiwsVsTargeting { public record Aim(long shipId,Vec3 pos,Vec3 velTick,boolean aircraft,double dist){} }',
        'campaign.CampaignCiws':basic+'public final class CampaignCiws { public static native com.yourname.radaraddon.aps.CiwsVsTargeting.Aim pickAir(ServerLevel l,Vec3 a,long ship,double range); public static native com.yourname.radaraddon.aps.CiwsVsTargeting.Aim pickGround(ServerLevel l,Vec3 a,long ship,double range); }',
        'eo.OpticalObscurants':basic+'public final class OpticalObscurants { public static native double transmission(ServerLevel l,Vec3 a,Vec3 b,OpticalChannel c); }',
        'guidance.ir.IrCue':'public final class IrCue {}',
        'vs2.VsShipCache':basic+'public final class VsShipCache { public static native Optional<CachedShip> get(ServerLevel l,long ship); public record CachedShip(long id,Vec3 pos,Vec3 vel,double dx,double dy,double dz,long updateTick){} }',
        'vs2.VS2ReflectionHelper':basic+'public final class VS2ReflectionHelper { public static native boolean isLiveMinecraftLevel(Level l); }',
        'vs2.FarCoordEntityGuard':basic+'public final class FarCoordEntityGuard { public static native boolean isForgeFakePlayer(Entity e); }',
        'vs2.WorldShipRayClip':basic+'''public final class WorldShipRayClip {
          public static native WorldShipRayHit clip(Level l,Vec3 a,Vec3 b,long skip);
          public static native WorldShipRayHit clipShips(Level l,Vec3 a,Vec3 b,long skip);
          public static native net.minecraft.world.phys.BlockHitResult clipFluid(Level l,Vec3 a,Vec3 b);
        }''',
        'campaign.soldier.SoldierBodies':basic+'''public final class SoldierBodies {
          public static native int count(ServerLevel l,SoldierBody b,int max);
          public static native List<SoldierMob> hostiles(ServerLevel l,SoldierBody b,double range,int max);
        }''',
        'campaign.soldier.SoldierFire':basic+'''import com.yourname.radaraddon.guidance.ir.IrCue;
        public final class SoldierFire {
          static native boolean settle(ServerLevel l,SoldierMob s,boolean over);
          static native IrCue seek(ServerLevel l,SoldierBody s,Vec3 at,long ship);
          static native boolean launch(ServerLevel l,SoldierBody s,Vec3 at,IrCue cue);
          static native boolean rocket(ServerLevel l,SoldierBody s,Vec3 at,Vec3 v,Random rng);
          static native int shoot(ServerLevel l,SoldierBody s,Vec3 at,boolean walking,int onTarget,Random rng);
        }''',
        'campaign.soldier.SoldierSmokeThrow':basic+'public final class SoldierSmokeThrow { public static native boolean toss(ServerLevel l,PathfinderMob s,double x,double y,double z); }',
    }
    for name in ['SiegeSoldier','FriendlySoldier']:
        decl['campaign.soldier.'+name]=basic+'''public final class NAME extends SoldierMob {
          public NAME(EntityType<? extends NAME> t,Level l){super(t,l);}
          public native PathfinderMob mob();public native int side();public native int squad();public native int member();
          public native boolean hasGoal();public native double goalX();public native double goalZ();public native long stamp();public native SoldierGroup group();
          protected native boolean immuneTo(net.minecraft.world.damagesource.DamageSource s);
        }'''.replace('NAME',name)
    for name in ['CampaignSnapshotPacket','CampaignThreatPacket','CampaignKillPacket','OperationRequest','OperationSnapshot']:
        decl['campaign.'+name]='''public final class NAME {
          public static native void encode(NAME p,net.minecraft.network.FriendlyByteBuf b);
          public static native NAME decode(net.minecraft.network.FriendlyByteBuf b);
          public static native void handle(NAME p,java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> c);
        }'''.replace('NAME',name)
    generated=[]
    for name,body in decl.items():
        package,simple=('com.yourname.radaraddon.'+name).rsplit('.',1)
        p=build/'boundaries'/Path(package.replace('.','/'))/(simple+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text('package '+package+';\n'+body+'\n');generated.append(p)
    annotation=build/'boundaries/javax/annotation/Nullable.java';annotation.parent.mkdir(parents=True,exist_ok=True)
    annotation.write_text('package javax.annotation;public @interface Nullable {}\n');generated.append(annotation)
    omit={'FriendGroup','FriendlySoldier','SiegeGroup','SiegeInfantry','SiegeSoldier','SoldierCommands','SoldierSource','SoldierFire','SoldierBodies','SoldierDamage','SoldierThreatEvents','SoldierFx','SoldierHearing','SoldierSmokeThrow','SoldierMusket','SoldierRoster','MotorArtillery','MotorArtilleryData','MotorArtilleryMission','MotorArtilleryRound'}
    sources=[p for p in (BASE/'campaign/soldier').glob('*.java') if p.stem not in omit]
    sources+=list((BASE/'campaign/soldier/client').glob('*.java'))
    sources += [BASE/'fleet/client'/(n+'.java') for n in ['SamNode','SamTrack','SamMeshVertices','SamModels']]
    sources += [BASE/'campaign/CampaignNetwork.java']
    references=[]
    for name in ['WorldShipRayHit.java','WorldShipRayKind.java','eo_OpticalChannel.java']:
        data=json.loads((HERE/'reference'/(name+'.json')).read_text());raw=data['content'].encode()
        if hashlib.sha1(('blob '+str(len(raw))+'\0').encode()+raw).hexdigest()!=data['sha']:raise ValueError('Reference changed '+name)
        p=build/'reference'/name.split('_')[-1];p.parent.mkdir(exist_ok=True);p.write_bytes(raw);references.append(p)
    before={str(p.relative_to(ROOT)):sha(p) for p in sources}
    cmd=[str(javac),'--release','17','-proc:none','-implicit:none','-encoding','UTF-8','-Xmaxerrs','200','-sourcepath',str(build/'empty'),'-cp',cp,'-d',str(build/'classes')]+list(map(str,sources+references+generated))
    result=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    record={'scope':'All modified and new production Java units together with full unchanged soldier rules and selected adapters against actual MC 1.20.1/Forge 47.2 signatures. Unchanged outer project services use explicit native declarations; never executed.','exitCode':result.returncode,'productionUnits':len(sources),'sources':before,'sourceUnchanged':all(sha(ROOT/p)==h for p,h in before.items()),'declarationBoundaries':sorted(decl),'engineAugmentation':'See projectile-api-result.json: actual Forge Entity native signature declarations only, zero engine method bodies fabricated.','notValidated':['Full ForgeGradle build','Actual classloading with installed mod dependencies','Live Level simulation','Full VS projectile integration','Multiplayer and actual game visuals','reobfJar and sealCores']}
    (HERE/'evidence/joint-api.log').write_text(result.stdout)
    (HERE/'evidence/joint-api-command.json').write_text(json.dumps(cmd,indent=2)+'\n')
    (HERE/'evidence/joint-api-result.json').write_text(json.dumps(record,indent=2)+'\n')
    print(json.dumps({k:record[k] for k in ['exitCode','productionUnits','sourceUnchanged']}))
    if result.returncode:print(result.stdout)
    return result.returncode
if __name__=='__main__':raise SystemExit(main())
