package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityFlakVerdict;
import com.yourname.radaraddon.campaign.front.FrontRole;
import com.yourname.radaraddon.campaign.front.FrontArmor;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontSector;
import com.yourname.radaraddon.campaign.soldier.SquadSmoke;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Dispatches the existing campaign NPC actions. No extra damage or synthetic impact on failure. */
final class FrontActions {
    private FrontActions() {}
    private static final DustParticleOptions GREEN=new DustParticleOptions(new org.joml.Vector3f(.19f,.93f,.28f),4);
    private static final DustParticleOptions SOOT=new DustParticleOptions(new org.joml.Vector3f(.13f,.13f,.14f),4);

    /** A few forced particle packets only to the observer. No entity, ticket or optical blockage.
     * The normal server particle broadcast cuts off before the 650 m high pass. */
    static void mark(ServerLevel l,ServerPlayer viewer,FrontSector area,FrontBattle battle,long time,boolean close){
        var e=area.edge();
        int k=(area.from()+area.to())/2;
        for(int side:new int[]{e.home(),-e.home()}){
            boolean ally=side==e.home();
            if(ally && !close)continue;
            int m=area.line(k,side),x=e.x(k,m),z=e.z(k,m);
            int y=CampaignVillages.surface(l,x,z);
            double height=y>l.getMinBuildHeight()?y:battle.elevation(area,x,z);
            if(!Double.isFinite(height))continue;
            int count=close?5:3;
            for(int i=0;i<count;i++){
                double dx=i*(.9+.24*Math.sin(time*.02+i*.6)),dy=2+i*(ally?3:6);
                ParticleOptions type=i%2==0?(ally?GREEN:SOOT)
                        :(ally?ParticleTypes.CAMPFIRE_SIGNAL_SMOKE:ParticleTypes.LARGE_SMOKE);
                viewer.connection.send(new ClientboundLevelParticlesPacket(type,true,x+.5+dx,height+dy,z+.5,
                        1+i*.32f,1.4f,1+i*.32f,.04f,close?9:4));
            }
        }
    }

    /** One front volley through the same checked trajectory and impact as a siege.
     * Smoke consumes the squad's existing single-use grenade order. */
    static void volley(ServerLevel l,CampaignSavedData d,FrontSector area,FrontParty[] pair,long time){
        int rounds=(int)d.config.get("siege_mortar_rounds");
        if(rounds<=0 || pair[0].troops.count()+pair[1].troops.count()==0)return;
        var e=area.edge();
        long seed=FrontEdge.mix(area.key()^time);
        int k=area.clamp((area.from()+area.to())/2+Math.floorMod(seed,45)-22);
        int m=e.at(k),x=e.x(k,m),z=e.z(k,m);
        int y=CampaignVillages.surface(l,x,z);
        if(y<=l.getMinBuildHeight() || y>=l.getMaxBuildHeight()-2)return;
        var aim=new Vec3(x+.5,y+.1,z+.5);
        int side=(seed&1)==0?e.home():-e.home();
        int rear=area.line(k,side)+side*16;
        var origin=new Vec3(e.x(k,rear)+.5,y+4,e.z(k,rear)+.5);
        if(MiluStrikeOps.siegeVolley(l,origin,aim,rounds,d.config.get("siege_mortar_power"))<=0)return;
        int attempts=0;
        var checked=new HashSet<Integer>();
        for(int j=0;j<2;j++){
            var party=pair[(j+(int)(seed&1))%2];
            for(int i=0;i<party.limit;i++){
                var actor=party.troops.at(Math.floorMod(i+(int)seed,party.limit));
                if(actor==null || !actor.isAlive() || actor.position().distanceToSqr(aim)>96*96
                        || !checked.add(actor.squad()))continue;
                if(++attempts>3 || !CampaignBudget.room())return;
                if(SquadSmoke.command(l,java.util.List.of(actor)).startsWith("§a"))return;
            }
        }
    }

    /** A moving hostile escort uses the real light-flak tracer, its path checks and shared cap.
     * No extra proxy hull or shot is created when the mount or the player's aircraft is missing. */
    static void mobile(ServerLevel l,CampaignSavedData d,FrontTanks row,long time){
        long now=l.getGameTime();
        if(row==null || !row.allocated() || !CampaignCityFlak.available(now))return;
        for(int i=0;i<FrontArmor.CAP;i++){
            var tank=row.member(i);
            if(tank==null || tank.home || !tank.service.canFire() || !tank.present(l)
                    || Math.floorMod(time+tank.id,CampaignCityFlak.BURST+CampaignCityFlak.REST)>=CampaignCityFlak.BURST)continue;
            var ship=VsPhysics.loadedShipById(l,tank.id);
            var box=ship==null?null:VsPhysics.worldBounds(ship);
            if(box==null)continue;
            var origin=box.getCenter().add(0,box.getYsize()*.5+1,0);
            if(!CampaignIntel.inWorld(origin) || !l.isPositionEntityTicking(BlockPos.containing(origin)))continue;
            Set<Long> targets=new HashSet<>();
            for(var viewer:l.players()){
                if(!d.encounters.cas(viewer.getUUID()) || !viewer.isAlive() || viewer.isSpectator()
                        || viewer instanceof FakePlayer || CampaignIntel.exempt(d,viewer))continue;
                long id=CampaignIntel.playerShip(viewer);
                if(id>0)targets.add(id);
            }
            if(targets.isEmpty())return;
            var aim=CampaignCityFlak.target(l,origin,0,FrontLayer.FLAK,null,targets::contains);
            if(aim!=null){
                if(CampaignCityFlak.dispatch(l,origin,aim,false,-1,tank.id,now)==CityFlakVerdict.SHOT)
                    d.encounters.flak(l,origin);
                return;
            }
        }
    }

    static int act(ServerLevel l, CampaignSavedData d, FrontSite site, long now) {
        BlockPos origin = site.top().above();
        if (!CampaignCityFlak.available(l.getGameTime()) || !l.isPositionEntityTicking(origin)
                || !l.getBlockState(origin).isAir()) return CampaignCityFlak.HOLD;
        boolean ground = site.role == FrontRole.GROUND;
        boolean light = site.role == FrontRole.LIGHT;
        if (light && Math.floorMod(now + site.id, CampaignCityFlak.BURST + CampaignCityFlak.REST)
                >= CampaignCityFlak.BURST) return CampaignCityFlak.STEP;
        Vec3 m = Vec3.atCenterOf(origin);
        Set<Long> riders = new HashSet<>();
        net.minecraft.world.entity.LivingEntity foot = null;
        double reach = Math.min(CampaignCiws.RANGE, d.config.get(light ? "gepard_range" : "t72_range"));
        double nearest = reach * reach;
        if(!site.friendly) for (ServerPlayer player : l.players()) {
            if (player instanceof FakePlayer || !player.isAlive() || CampaignIntel.exempt(d, player)) continue;
            if(d.encounters.agl(player.getUUID())>400 && !d.encounters.cas(player.getUUID()))continue;
            long ship = CampaignIntel.playerShip(player);
            if (ship > 0) {
                riders.add(ship);
            } else if (!ground && ship == 0) {
                double distance = m.distanceToSqr(player.position());
                if (distance < nearest) {
                    nearest = distance;
                    foot = player;
                }
            }
        }
        if(light){
            var opponent=com.yourname.radaraddon.campaign.soldier.FrontPlatoon.nearestOpponent(l,m,site.friendly,Math.min(nearest,192*192));
            if(opponent!=null)foot=opponent;
        }
        long source = site.id | Long.MIN_VALUE;
        if (!ground && !riders.isEmpty()) {
            var air = CampaignCityFlak.target(l, m, 0, FrontLayer.FLAK,
                    null, riders::contains);
            if (air != null) {
                int result = CampaignCityFlak.dispatch(l, m, air, !light, -1, source, l.getGameTime());
                if(result==CityFlakVerdict.SHOT)d.encounters.flak(l,m);
                return result != CityFlakVerdict.SHOT ? CampaignCityFlak.HOLD
                        : light ? CampaignCityFlak.LIGHT_GAP : CampaignCityFlak.HEAVY_GAP;
            }
        }
        Vec3 at, velocity;
        long target;
        if (ground) {
            var hull = FriendlyArmor.opposing(l,m,site.friendly,false,reach);
            if(hull==null && !riders.isEmpty())hull=CampaignCiws.pickGround(l, m, 0, d.config.get("t72_range"), riders::contains);
            if (hull == null) return CampaignCityFlak.STEP;
            at = hull.pos();
            velocity = hull.velTick();
            target = hull.shipId();
        } else {
            if (foot == null) return CampaignCityFlak.STEP;
            at = foot.position().add(0, Math.min(1, foot.getBbHeight() * .6), 0);
            velocity = foot.getDeltaMovement();
            target = 0;
        }
        if (!clear(l, m, at, target, site.friendly)) return CampaignCityFlak.HOLD;
        boolean made = light ? CampaignGepardGun.fire(l, m, at, false, reach, source)
                : CampaignTankGun.fire(l, m, at, velocity.scale(20), source);
        if (!made) return CampaignCityFlak.HOLD;
        CampaignCityFlak.account(l.getGameTime(), !light);
        CampaignGepardGun.effects(l, m, at.subtract(m).normalize());
        return light ? CampaignCityFlak.LIGHT_GAP : CampaignVehicleBlockEntity.T72_RELOAD;
    }

    private static boolean clear(ServerLevel l, Vec3 m, Vec3 at, long target, boolean allied) {
        if (!Double.isFinite(at.lengthSqr()) || at.distanceToSqr(m) < 1 || !l.isPositionEntityTicking(BlockPos.containing(at)))
            return false;
        int steps = (int) Math.ceil(m.distanceTo(at) / 4);
        for (int i = 1; i < steps; i++)
            if (!l.isPositionEntityTicking(BlockPos.containing(m.lerp(at, (double) i / steps)))) return false;
        var hit = WorldShipRayClip.clip(l, m, at, 0);
        return hit!=null && (hit.miss() || target != 0 && hit.shipId() == target)
                && !CampaignGepardGun.friendlyInLine(l, m, at, target, allied);
    }
}
