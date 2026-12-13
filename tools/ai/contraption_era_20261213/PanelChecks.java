package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.*;
import com.verr1.taov.blocks.cannon_companion.*;
import com.yourname.radaraddon.ai.ground.gun.*;
import com.yourname.radaraddon.bread.block.*;
import com.yourname.radaraddon.bread.rpg.*;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import org.joml.Matrix4d;

/** Executes the production entry points and storage mutation; engine/world/network are declared boundaries. */
public final class PanelChecks {
    static int assertions,id;
    static final BlockPos ZERO=BlockPos.ZERO;
    static final SingleUsePanel PLATE=new SingleUsePanel(new BreadStaticSpec(Shapes.box(.1,0,.75,.9,1,1)));
    static final Block ARMOUR=new Block("armour");
    static void check(boolean condition,String message){assertions++;if(!condition)throw new AssertionError(message);}
    static void near(Vec3 a,Vec3 b,String message){check(a.distanceToSqr(b)<1.0e-10,message+" "+a+" != "+b);}
    static Entity round(ServerLevel level){Entity r=new Entity();r.world=level;r.velocity=new Vec3(0,0,4);return r;}
    static AbstractArrow rocket(ServerLevel level,Vec3 a,Vec3 b){var r=new AbstractArrow(level);r.position=a;r.velocity=b.subtract(a);return r;}
    static void block(Contraption c,BlockPos p,BlockState state){c.blocks.put(p,new StructureBlockInfo(p,state,null));}
    static AbstractContraptionEntity part(ServerLevel level,BlockPos anchor){
        Contraption c=new Contraption();c.anchor=anchor;c.bounds=new AABB(-2,-2,-2,3,3,3);
        block(c,ZERO,PLATE.defaultBlockState());
        var e=new AbstractContraptionEntity(level,++id,c);e.position=Vec3.atLowerCornerOf(anchor);
        level.entities.put(e.getId(),e);ContraptionWeapons.admit(e);return e;
    }
    static void reset(){ContraptionWeapons.clear();GroundGunRegistry.all.clear();WorldShipRayClip.wall=null;MinecraftForge.EVENT_BUS.cancel=false;ProjectileImpactEvent.result=ProjectileImpactEvent.ImpactResult.DEFAULT;}
    static Vec3 point(AbstractContraptionEntity e,double x,double y,double z){return WeaponMount.localPoint(e,new Vec3(x,y,z));}
    static ContraptionPanelHit clip(Entity r,AbstractContraptionEntity e){return ContraptionPanels.clip(r,point(e,.5,.5,-2),point(e,.5,.5,2));}

    static void cbc(){
        reset();ServerLevel level=new ServerLevel();var e=part(level,new BlockPos(10,64,0));Entity r=round(level);
        check(e.c.presentBlockEntities.isEmpty(),"bare ERA has no BE or inventory");
        check(ContraptionWeapons.panelParts(level).size()==1,"bare ERA is admitted without a weapon device");
        check(GroundGunRegistry.entries().isEmpty(),"N90M/players need no legacy T72 registry entry");
        Vec3 a=point(e,.5,.5,-2),b=point(e,.5,.5,2);
        var hit=ContraptionPanels.clip(r,a,b);
        check(hit!=null,"native thin panel shape intersects");
        near(hit.getLocation(),new Vec3(10.5,64.5,.75),"actual plate face, not old build cell or bounding sphere");
        check(level.events==0&&!e.c.blocks.get(ZERO).state().isAir(),"query has no consumption side effect");
        check(GroundTurretArmor.tryHitClip(r,a,b),"CBC entry must absorb ERA even with an empty legacy registry");
        check(e.c.blocks.get(ZERO).state().isAir()&&e.c.blocks.get(ZERO).nbt()==null,"spent AIR is in native saved block map with no stale NBT");
        check(e.statePackets==1&&e.c.colliderInvalidations==1&&level.events==1,"one native state packet, collider invalidation and break effect");
        check(level.eventPos.equals(new BlockPos(10,64,0)),"plate break effect emitted at transformed world cell");
        check(!ContraptionPanels.consume(hit),"stale simultaneous contact cannot spend a second charge");
        check(!GroundTurretArmor.tryHitClip(r,a,b),"second CBC contact in the same tick cannot reuse spent ERA");
        check(level.worldReads==0&&level.worldWrites==0,"moving ERA never reads/writes its abandoned world cell");
        Contraption saved=new Contraption();saved.anchor=e.c.anchor;saved.blocks.putAll(e.c.blocks);
        ContraptionWeapons.forget(e);e.removed=true;
        var loaded=new AbstractContraptionEntity(level,++id,saved);loaded.position=e.position;ContraptionWeapons.admit(loaded);
        check(ContraptionWeapons.panelParts(level).isEmpty(),"restored native block map keeps the consumed hole");
    }

    static void shapesAndOrdering(){
        reset();ServerLevel level=new ServerLevel();var e=part(level,new BlockPos(10,64,0));Entity r=round(level);
        check(ContraptionPanels.clip(r,point(e,.05,.5,-2),point(e,.05,.5,2))==null,"panel visual envelope gap is not armour");
        block(e.c,new BlockPos(0,0,-1),ARMOUR.defaultBlockState());ContraptionWeapons.invalidate(e);
        check(clip(r,e)==null,"ordinary armour ahead of ERA wins, with no plate spent behind it");
        check(level.events==0,"occluded plate has no effect");
        e.c.blocks.remove(new BlockPos(0,0,-1));ContraptionWeapons.invalidate(e);
        var farther=part(level,new BlockPos(10,64,4));
        var hit=ContraptionPanels.clip(r,new Vec3(10.5,64.5,-3),new Vec3(10.5,64.5,8));
        check(hit!=null&&hit.part()==e,"nearest panel selected regardless of entity map order");
        check(ContraptionPanels.consume(hit)&&!farther.c.blocks.get(ZERO).state().isAir(),"one round spends only its nearest plate");
        var longRay=ContraptionPanels.clip(r,new Vec3(10.5,64.5,-1_000_000),new Vec3(10.5,64.5,1_000_000));
        check(longRay!=null&&longRay.part()==farther,"local bounds clamp avoids wasting ray budget in empty space");
        var stale=longRay;block(farther.c,ZERO,ARMOUR.defaultBlockState());
        check(!ContraptionPanels.consume(stale),"current cell identity is rechecked after hit query");
        block(farther.c,ZERO,PLATE.defaultBlockState());ContraptionWeapons.invalidate(farther);
        var source=farther.c;farther.c=new Contraption();farther.c.anchor=source.anchor;block(farther.c,ZERO,PLATE.defaultBlockState());
        check(!ContraptionPanels.consume(stale),"same entity with a replacement assembly rejects a stale hit");
        check(ContraptionPanels.clip(r,new Vec3(Double.NaN,0,0),Vec3.ZERO)==null,"invalid segment rejected");
    }

    static void framesAndResidency() throws Exception {
        reset();ServerLevel level=new ServerLevel();var e=part(level,new BlockPos(10,64,0));Entity r=round(level);
        e.turn=90;
        var hit=clip(r,e);check(hit!=null,"rotated Create panel hit");
        near(hit.getLocation(),point(e,.5,.5,.75),"native Create forward/inverse rotate together");
        level.sameThread=false;check(clip(r,e)==null&&!ContraptionPanels.consume(hit),"off-thread cannot query or consume");level.sameThread=true;
        level.fake=true;check(clip(r,e)==null,"virtual level rejected");level.fake=false;
        level.isClientSide=true;check(clip(r,e)==null&&!ContraptionPanels.consume(hit),"client cannot consume");level.isClientSide=false;
        r.own=true;check(clip(r,e)==null,"CBC own-hull rule preserved");r.own=false;
        e.c.disassembled=true;check(clip(r,e)==null,"disassembled structure unavailable");e.c.disassembled=false;
        ContraptionWeapons.forget(e);check(clip(r,e)==null,"forgotten structure leaves the weak index");

        reset();ServerLevel aboard=new ServerLevel();
        aboard.ship=new SimShip(91,new Matrix4d().translate(1000,30,0).rotateY(.4).translate(-1_000_000,-64,0));
        var carried=part(aboard,new BlockPos(1_000_000,64,0));carried.turn=35;Entity shot=round(aboard);
        var sh=clip(shot,carried);check(sh!=null,"translated/rotated ship and turret both applied");
        near(sh.getLocation(),point(carried,.5,.5,.75),"ship-space hit returns world coordinates");
        check(Math.abs(sh.getLocation().x)<2000,"no shipyard coordinates leak to effect or hit point");
        aboard.shipLoaded=false;check(clip(shot,carried)==null,"persisted ship without loaded physics cannot absorb");aboard.shipLoaded=true;
        var rp=rocket(aboard,Vec3.ZERO,Vec3.ZERO);rp.launchShip=91;
        check(clip(rp,carried)==null,"RPG own-launch ship immunity preserved");
        carried.position=new Vec3(50,70,80);carried.turn=0;
        var worldAlready=clip(shot,carried);check(worldAlready!=null,"already-world-positioned contraption remains hittable");
        near(worldAlready.getLocation(),new Vec3(50.5,70.5,80.75),"already-world pose is not transformed twice");

        reset();ServerLevel taov=new ServerLevel();Contraption c=new Contraption();c.anchor=new BlockPos(100,70,0);c.bounds=new AABB(-2,-2,-2,3,3,3);block(c,ZERO,PLATE.defaultBlockState());
        var companion=new CannonCompanionContraptionEntity(taov,++id,c);companion.position=Vec3.atLowerCornerOf(c.anchor);
        BlockPos ctrlPos=new BlockPos(100,68,0);companion.controller(ctrlPos);companion.configure(Direction.UP,Direction.NORTH,false,0,0);
        var ctrl=new CannonCompanionBlockEntity(ctrlPos,ARMOUR.defaultBlockState());ctrl.attached=companion;taov.bes.put(ctrlPos,ctrl);
        var mount=new SimCannonMount(ctrlPos.north(),ARMOUR.defaultBlockState());mount.cannon=new AbstractContraptionEntity(taov,++id,new Contraption());taov.bes.put(ctrlPos.north(),mount);
        ContraptionWeapons.admit(companion);Entity shell=round(taov);
        Vec3 oldA=point(companion,.5,.5,-2),oldB=point(companion,.5,.5,2);
        check(ContraptionPanels.clip(shell,oldA,oldB)!=null,"TAOV companion left-offset frame hit");
        mount.yaw=-90;
        check(ContraptionPanels.clip(shell,oldA,oldB)==null,"same-tick cannon yaw refresh rejects stale plate orientation");
        check(clip(shell,companion)!=null,"new TAOV orientation follows the native cannon");
        taov.bes.remove(ctrlPos);check(clip(shell,companion)==null,"missing TAOV controller suspends plate query without loading chunks");
    }

    static void rpg(){
        reset();ServerLevel level=new ServerLevel();var e=part(level,new BlockPos(10,64,0));
        Vec3 a=new Vec3(10.5,64.5,-2),b=new Vec3(10.5,64.5,2);
        var rocket=rocket(level,a,b);
        var hit=BreadRpgCollision.sweep(rocket,target->!(target instanceof AbstractContraptionEntity));
        check(hit instanceof ContraptionPanelHit,"RPG sees plate even though Create is not a pickable entity");
        check(!e.c.blocks.get(ZERO).state().isAir(),"RPG sweep/event phase never spends plate");
        check(BreadRpgTerminal.begin(level,rocket,(BlockHitResult)hit)==null,"RPG terminal must be absorbed by moving ERA");
        check(!rocket.isAlive()&&rocket.getPersistentData().getBoolean(BreadRpgTerminal.NBT_TERMINAL),"RPG terminal stopped once");
        check(e.c.blocks.get(ZERO).state().isAir()&&e.statePackets==1,"RPG spends exact moving cell with one state update");
        check(level.particles==3&&level.sounds==2,"RPG impact visuals and audio survive absorption");
        int fx=level.particles;check(BreadRpgTerminal.begin(level,rocket,(BlockHitResult)hit)==null&&level.particles==fx,"RPG repeated terminal is inert");

        block(e.c,ZERO,PLATE.defaultBlockState());ContraptionWeapons.invalidate(e);
        var next=rocket(level,a,b);WorldShipRayClip.wall=new BlockHitResult(new Vec3(10.5,64.5,-.5),Direction.NORTH,new BlockPos(10,64,-1),false);
        check(BreadRpgCollision.sweep(next,target->false)==WorldShipRayClip.wall,"nearer world/hull block precedes ERA");WorldShipRayClip.wall=null;
        LivingEntity person=new LivingEntity();person.world=level;person.position=new Vec3(10.5,64.5,-.4);person.id=++id;level.entities.put(person.id,person);
        check(BreadRpgCollision.sweep(next,target->target==person) instanceof EntityHitResult,"nearer eligible entity precedes ERA");level.entities.remove(person.id);
        MinecraftForge.EVENT_BUS.cancel=true;
        check(BreadRpgCollision.sweepWithEvents(next,target->false)==null&&!e.c.blocks.get(ZERO).state().isAir(),"cancelled Forge impact leaves ERA intact");MinecraftForge.EVENT_BUS.cancel=false;
        ProjectileImpactEvent.result=ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE;
        check(BreadRpgCollision.sweepWithEvents(next,target->false)==null&&!next.isAlive()&&!e.c.blocks.get(ZERO).state().isAir(),"no-damage event stops rocket without spending plate");
        ProjectileImpactEvent.result=ProjectileImpactEvent.ImpactResult.DEFAULT;
        var accepted=rocket(level,a,b);var acceptedHit=BreadRpgCollision.sweepWithEvents(accepted,target->false);
        check(acceptedHit instanceof ContraptionPanelHit&&BreadRpgTerminal.begin(level,accepted,(BlockHitResult)acceptedHit)==null,"accepted event reaches single plate terminal");

        BlockPos worldPos=new BlockPos(20,64,0);level.states.put(worldPos,PLATE.defaultBlockState());var worldRocket=rocket(level,a,b);
        check(BreadRpgTerminal.begin(level,worldRocket,new BlockHitResult(Vec3.atCenterOf(worldPos),Direction.NORTH,worldPos,false))==null,"original world ERA path still absorbs");
        check(!level.states.containsKey(worldPos)&&level.worldWrites==1,"only world ERA invokes world removeBlock");
    }

    static void legacyArmor(){
        reset();ServerLevel level=new ServerLevel();var part=part(level,new BlockPos(10,64,0));
        BlockPos armour=new BlockPos(1,0,0);block(part.c,armour,ARMOUR.defaultBlockState());ContraptionWeapons.invalidate(part);
        GroundTurretMount mount=new GroundTurretMount();mount.carrier=new SimShip(500,new Matrix4d());mount.parts.add(part);
        GroundGunRegistry.all.add(new GroundGunEntry(level,500,mount,new GroundGunnery()));GroundTurretArmor.forget(500);
        Entity r=round(level);Vec3 a=new Vec3(11.5,64.5,-2),b=new Vec3(11.5,64.5,2);
        int damage=com.yourname.radaraddon.munitions.AiCombatMass.hits;
        check(GroundTurretArmor.tryHitClip(r,a,b)&&com.yourname.radaraddon.munitions.AiCombatMass.hits==damage+1,"ordinary legacy turret armour keeps damage behavior");
        check(GroundTurretArmor.tryHitClip(r,point(part,.5,.5,-2),point(part,.5,.5,2)),"ERA still works after legacy shape cached this tick");
        check(!GroundTurretArmor.tryHitClip(r,point(part,.5,.5,-2),point(part,.5,.5,2)),"same-tick spent ERA is not phantom spherical armour");
        var air=new BlockPos(0,0,-1);block(part.c,air,Blocks.AIR.defaultBlockState());
        check(!GroundTurretArmor.tryHitClip(r,point(part,.5,.5,-2),point(part,.5,.5,2)),"AIR entries in native map do not become proxy armour");
    }

    public static void main(String[] args) throws Exception {
        cbc();shapesAndOrdering();framesAndResidency();rpg();legacyArmor();
        System.out.println("PASS production ERA/CBC/RPG assertions="+assertions+"; native MC voxel shapes + exact Create transforms; engine boundaries declared");
    }
}
