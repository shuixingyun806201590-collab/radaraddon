package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.FcrStrikeTracker;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/** Exact projectile handoff after a delayed launch; never locate a nearby missile. */
public final class SamRadarLink {
 private SamRadarLink(){}
 public static void spawned(ServerLevel level,Entity arrow,BlockPos rack){
  var n=arrow.getPersistentData();
  if(!n.hasUUID("SamFcrPlayer")||!n.contains("SamFcrPos"))return;
  if(!(level.getPlayerByUUID(n.getUUID("SamFcrPlayer")) instanceof ServerPlayer player))return;
  BlockPos fcr=BlockPos.of(n.getLong("SamFcrPos"));long target=n.getLong("target_ship");
  FleetRound round=FleetRound.of(arrow);if(round==null)return;
  com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(arrow);
  if(target!=0)com.yourname.radaraddon.vs2.ShipAimSelector.stampAim(level,arrow,target,null);
  Vec3 radar=VsShipCache.getBlockWorldPos(level,fcr);
  Vec3 aim=VsShipCache.get(level,target).map(c->c.pos()).orElse(arrow.position());
  double range=radar.distanceTo(aim);float speed=(float)(round.speed*20),eta=FleetRackKinds.etaSec(round.speed,range);
  String label=FleetRegistry.AMMO.get(round).get().getDescription().getString();
  Vec3 rel=arrow.position().subtract(radar),v=arrow.getDeltaMovement().scale(20);
  RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(()->player),new FcrStrikeStatusPacket(fcr,target,label,eta,true,(byte)-1,-1,-1,-1,0,arrow.getId(),(float)rel.x,(float)rel.y,(float)rel.z,(float)v.x,(float)v.z));
  if(target!=0)FcrStrikeTracker.schedule(level,player,fcr,target,label,Math.max(80,(int)(eta*44)),arrow.getId(),range,(float)round.range,FleetRackKinds.minRange(round.rackKind()),speed,rack,arrow.getUUID());
  // Context is one-shot. The missile's frozen target and regular guidance remain.
  n.remove("SamFcrPlayer");n.remove("SamFcrPos");
 }
}
