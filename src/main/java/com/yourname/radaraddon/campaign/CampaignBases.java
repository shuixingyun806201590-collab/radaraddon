package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One tactical controller regardless of chunk residency. Loaded launchers provide animation only. */
public final class CampaignBases {
    private CampaignBases(){}
    public static CampaignUnit at(Level world,BlockPos p){if(!(world instanceof ServerLevel l)||l.dimension()!=Level.OVERWORLD)return null;var d=CampaignSavedData.get(l);for(CampaignNode n:d.nodes.values()){UUID id=n.blocks.get(p);if(id!=null)return d.units.get(id);}return null;}
    public static CampaignUnit emitter(ServerLevel l,BlockPos p){if(l.dimension()!=Level.OVERWORLD)return null;for(CampaignUnit u:CampaignSavedData.get(l).units.values())if(u.kind==CampaignKind.RADAR&&!u.retired&&BlockPos.containing(u.pos).equals(p))return u;return null;}
    public static void tick(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(n.placing){n.diagnostic="placement_interrupted";for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.alive()&&l.hasChunkAt(BlockPos.containing(u.pos))&&l.getBlockState(BlockPos.containing(u.pos)).isAir())CampaignCombat.damage(l,u,u.hp,null);n.placing=false;n.placed=true;d.setDirty();}
        if(!n.placed&&!n.disabled&&CampaignRuntime.near(l,n.pos)<=d.config.get("base_distance"))place(l,d,n);
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&!u.retired){
            BlockPos root=BlockPos.containing(u.pos);
            if(n.placed&&l.hasChunkAt(root)&&u.alive()&&n.blocks.containsKey(root)&&state(u)!=null&&!l.getBlockState(root).is(state(u).getBlock()))CampaignCombat.damage(l,u,u.hp,null);
            if(!u.alive()){destroy(l,d,u);continue;}
            if(u.kind==CampaignKind.PAC2||u.kind==CampaignKind.PAC3){if(l.hasChunkAt(root)&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be)be.campaignAmmo(u.ammo);}
        }
        CampaignUnit radar=CampaignRuntime.component(d,n,CampaignKind.RADAR);if(radar==null||!radar.alive()||n.disabled){for(CampaignUnit u:d.units.values())if(u.node==n.id)u.pending=new CompoundTag();return;}
        // Emission control only reacts to an anti-radiation missile this radar has actually detected.
        boolean threat=radar.radiating&&radar.skill>.5&&radar.restartAfter<=d.clock&&CampaignCombat.shots(l).stream().anyMatch(s->s.source==0&&!s.ended&&s.pos.distanceToSqr(radar.pos)<3000*3000&&com.yourname.radaraddon.AntiRadiationHelper.isArm(s.shell)&&CampaignCombat.canDetectMissile(l,radar,s.shell));
        if(threat&&radar.skill>.5&&radar.restartAfter<=d.clock){radar.radiating=false;radar.restartAfter=d.clock+160;}
        if(!radar.radiating&&d.clock>=radar.restartAfter){radar.radiating=true;radar.restartAfter=d.clock+400;}
        RadiatingEmitterIndex.upsert(l,BlockPos.containing(radar.pos),radar.contact,CampaignCombat.shots(l).stream().anyMatch(s->s.source!=0&&CampaignRuntime.unit(l,s.source)!=null&&CampaignRuntime.unit(l,s.source).node==n.id&&!s.ended)?RadiatingEmitterKind.TRACKING:RadiatingEmitterKind.SEARCH,radar.radiating);
        EmitterWatch.invalidate(l,BlockPos.containing(radar.pos));
        BlockPos radarRoot=BlockPos.containing(radar.pos);if(l.hasChunkAt(radarRoot)&&l.getBlockEntity(radarRoot) instanceof com.yourname.radaraddon.array.ArrayCoreEntity be){var a=be.pose();float yaw=net.minecraft.util.Mth.wrapDegrees((float)(-90-(l.getGameTime()*1.8)%360));be.configure(new com.yourname.radaraddon.array.ArrayPose(a.yaw(),a.pitch(),a.roll(),a.x(),a.y(),a.z(),a.width(),a.height(),yaw,15),true);}
        if(radar.radiating)for(ServerPlayer p:l.players()){
            if(p.isSpectator()||p.isCreative()||CampaignIntel.playerShip(p)==0)continue;
            boolean hostile=d.units.values().stream().anyMatch(u->u.node==n.id&&p.getUUID().equals(u.hostile));
            Vec3 pp=CampaignIntel.playerPos(p);CampaignRegion zone=CampaignRuntime.region(d,n);if(!hostile&&(zone==null||!zone.contains(pp.x,pp.z)))continue;
            if(CampaignIntel.enemySees(l,radar,p,FleetRound.PAC2.range)){
                CampaignRuntime.engage(l,d,radar,p,true);
                for(CampaignUnit u:d.units.values())if(u.node==n.id&&u.alive())CampaignRuntime.engage(l,d,u,p,true);
            }
        }
        for(CampaignKind kind:new CampaignKind[]{CampaignKind.PAC3,CampaignKind.PAC2}){
            CampaignUnit launcher=CampaignRuntime.component(d,n,kind);if(launcher==null||!launcher.alive())continue;
            if(!launcher.pending.isEmpty()){advance(l,d,launcher);continue;}
            if(launcher.ammo<=0||d.clock<launcher.restartAfter||!radar.radiating)continue;
            long active=CampaignCombat.shots(l).stream().filter(s->s.source==launcher.contact&&!s.ended).count();if(active>=2)continue;
            UUID incoming=null;long ship=0;
            if(kind==CampaignKind.PAC3)for(var contact:ActiveMissileIndex.query(l,radar.pos,3000)){
                Entity e=ActiveMissileIndex.resolve(l,contact.id());if(e==null||e.getPersistentData().getLong("CampaignSource")!=0)continue;
                Vec3 pos=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e),velocity=com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(e);
                double speed=velocity.lengthSqr();if(speed<1e-6)continue;double eta=radar.pos.subtract(pos).dot(velocity)/speed;if(eta<=0||eta>600||pos.add(velocity.scale(eta)).distanceToSqr(radar.pos)>600*600)continue;if(!CampaignCombat.canDetectMissile(l,radar,e))continue;incoming=e.getUUID();break;
            }
            ServerPlayer p=radar.hostile==null?null:l.getServer().getPlayerList().getPlayer(radar.hostile);
            if(incoming==null&&p!=null&&p.serverLevel()==l&&d.clock-radar.lastSeen<80&&CampaignIntel.armed(l,p)){Vec3 pos=CampaignIntel.playerPos(p);if(pos.y>l.getSeaLevel()+12)ship=CampaignIntel.playerShip(p);}
            if(ship==0&&incoming==null)continue;
            Projectile arrow=FleetLaunch.create(l,kind==CampaignKind.PAC3?FleetRound.PAC3_MSE:FleetRound.PAC2);if(arrow==null)continue;
            arrow.getPersistentData().putLong("CampaignSource",launcher.contact);arrow.getPersistentData().putLong("target_ship",ship);if(incoming!=null)arrow.getPersistentData().putUUID("CampaignIntercept",incoming);
            launcher.pending=new CompoundTag();arrow.save(launcher.pending);launcher.restartAfter=d.clock+(kind==CampaignKind.PAC3?FleetLauncherKind.PATRIOT_PAC3_MSE:FleetLauncherKind.PATRIOT_PAC2).openTicks;
            BlockPos root=BlockPos.containing(launcher.pos);
            if(n.placed&&l.hasChunkAt(root)&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be){if(!be.requestCampaign(arrow)){launcher.pending=new CompoundTag();launcher.restartAfter=d.clock+40;}}
        }
    }
    private static void advance(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        BlockPos root=BlockPos.containing(u.pos);
        if(l.hasChunkAt(root)&&l.getBlockEntity(root) instanceof FleetLauncherBlockEntity be&&be.busy())return;
        if(d.clock<u.restartAfter)return;
        Entity entity=EntityType.loadEntityRecursive(u.pending,l,e->e);if(!(entity instanceof Projectile p)){u.pending=new CompoundTag();u.diagnostic="invalid_pending_shot";return;}
        CampaignUnit radar=CampaignRuntime.component(d,d.nodes.get(u.node),CampaignKind.RADAR);
        if(radar==null||!radar.alive()||!radar.radiating){u.pending=new CompoundTag();return;}
        var kind=u.kind==CampaignKind.PAC3?FleetLauncherKind.PATRIOT_PAC3_MSE:FleetLauncherKind.PATRIOT_PAC2;var spec=SamCatalog.get(kind);int cell=Math.floorMod(kind.cells-u.ammo,kind.cells);
        Vec3 dir=FleetLaunchGeometry.rotate(spec.direction(cell),Direction.SOUTH);p.setPos(u.pos.add(.5,0,.5).add(FleetLaunchGeometry.rotate(spec.center(cell),Direction.SOUTH)));p.setDeltaMovement(dir.scale(spec.speed(cell)));FleetFlight.initialize((net.minecraft.world.entity.projectile.AbstractArrow)p,dir);
        p.getPersistentData().putDouble("fadongji",com.yourname.radaraddon.BombDropSafe.CRUISE_MOTOR_TICKS);
        if(authorized(l,p)&&CampaignCombat.adopt(l,p))confirmed(l,p);
    }
    public static boolean authorized(ServerLevel l, CompoundTag arrow){
        var pd=arrow.getCompound("ForgeData");CampaignUnit u=CampaignRuntime.unit(l,pd.getLong("CampaignSource"));
        if(u==null||!u.alive()||u.ammo<=0||u.pending.isEmpty()||!arrow.hasUUID("UUID")||!u.pending.hasUUID("UUID"))return false;
        CampaignSavedData d=CampaignSavedData.get(l);CampaignUnit radar=CampaignRuntime.component(d,d.nodes.get(u.node),CampaignKind.RADAR);
        return !d.paused && radar!=null && radar.alive() && radar.radiating && arrow.getUUID("UUID").equals(u.pending.getUUID("UUID"));
    }
    public static boolean authorized(ServerLevel l,Entity missile){CompoundTag t=new CompoundTag();missile.save(t);return authorized(l,t);}
    public static void confirmed(ServerLevel l,Entity missile){var d=CampaignSavedData.get(l);CampaignUnit u=CampaignRuntime.unit(l,missile.getPersistentData().getLong("CampaignSource"));if(u==null||u.pending.isEmpty()||!u.pending.hasUUID("UUID")||!u.pending.getUUID("UUID").equals(missile.getUUID()))return;
        u.ammo=Math.max(0,u.ammo-1);u.pending=new CompoundTag();u.restartAfter=d.clock+100;d.setDirty();}
    private static void place(ServerLevel l,CampaignSavedData d,CampaignNode n){
        if(CampaignTerrain.protectedArea(l,n.pos.x,n.pos.z)){n.diagnostic="player_site_conflict";return;}
        LinkedHashMap<BlockPos,BlockState> writes=new LinkedHashMap<>();LinkedHashMap<BlockPos,UUID> ownership=new LinkedHashMap<>();
        for(CampaignUnit u:d.units.values())if(u.node==n.id&&!u.kind.mobile()&&u.alive()){
            BlockPos root=BlockPos.containing(u.pos);BlockState state=state(u);if(state==null){n.diagnostic="missing_registered_component";return;}
            // Validate the full model envelope before placing any component, including the radar trailer.
            int radius=u.kind==CampaignKind.RADAR?8:6;
            for(BlockPos p:BlockPos.betweenClosed(root.offset(-radius,0,-radius),root.offset(radius,9,radius))){
                if(!l.hasChunkAt(p)){com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,new net.minecraft.world.level.ChunkPos(p),com.yourname.radaraddon.munition.terrain.LeasePurpose.PREPARATION,3);n.diagnostic="site_chunks_not_ready";return;}
                if(!l.getBlockState(p).canBeReplaced()){n.diagnostic="site_obstructed";return;}
            }
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)if(!l.getBlockState(root.offset(x,-1,z)).isSolidRender(l,root.offset(x,-1,z))){n.diagnostic="site_ground_uneven";return;}
            writes.put(root,state);ownership.put(root,u.id);
            if(state.getBlock() instanceof FleetLauncherBlock)for(BlockPos off:FleetStructure.cells(state))ownership.put(root.offset(off),u.id);
        }
        // Root ownership is installed before setBlock callbacks, so no normal radar controller takes over.
        n.blocks.putAll(ownership);n.placing=true;d.setDirty(); // the placing marker is reconciled by tick(); no forced save
        List<BlockPos> made=new ArrayList<>();
        for(var entry:writes.entrySet()){
            if(!l.setBlock(entry.getKey(),entry.getValue(),3)){n.diagnostic="placement_failed";rollback(l,n,made);return;}made.add(entry.getKey());
            if(entry.getValue().getBlock() instanceof FleetLauncherBlock&&!FleetStructure.fill(l,entry.getKey(),entry.getValue(),null)){n.diagnostic="structure_failed";rollback(l,n,made);return;}
        }
        n.placing=false;n.placed=true;n.diagnostic="";d.setDirty();
    }
    private static void rollback(ServerLevel l,CampaignNode n,List<BlockPos> made){for(BlockPos p:made)l.removeBlock(p,false);n.blocks.clear();n.placing=false;}
    private static BlockState state(CampaignUnit u){return switch(u.kind){
        case RADAR->com.yourname.radaraddon.array.ArrayContent.PATRIOT.defaultBlockState();
        case PAC2->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.PATRIOT_PAC2).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,u.ammo);
        case PAC3->FleetRegistry.LAUNCHERS.get(FleetLauncherKind.PATRIOT_PAC3_MSE).get().defaultBlockState().setValue(FleetLauncherBlock.FACING,Direction.SOUTH).setValue(FleetLauncherBlock.AMMO,u.ammo);
        case COMMAND->Blocks.LODESTONE.defaultBlockState();case SUPPLY->Blocks.IRON_BLOCK.defaultBlockState();default->null;};}
    public static void destroy(ServerLevel l,CampaignSavedData d,CampaignUnit u){CampaignNode n=d.nodes.get(u.node);if(n==null)return;
        if(n.blocks.containsValue(u.id))com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l,u.id,new net.minecraft.world.level.ChunkPos(BlockPos.containing(u.pos)),com.yourname.radaraddon.munition.terrain.LeasePurpose.EVENT,2);
        for(var row:new ArrayList<>(n.blocks.entrySet()))if(row.getValue().equals(u.id)&&l.hasChunkAt(row.getKey())){BlockPos root=BlockPos.containing(u.pos);BlockState expected=state(u);if((row.getKey().equals(root)&&expected!=null&&l.getBlockState(root).is(expected.getBlock()))||FleetStructure.owns(l,row.getKey(),root))l.removeBlock(row.getKey(),false);n.blocks.remove(row.getKey());}
        if(u.kind==CampaignKind.RADAR)RadiatingEmitterIndex.remove(l,BlockPos.containing(u.pos));
    }
}
