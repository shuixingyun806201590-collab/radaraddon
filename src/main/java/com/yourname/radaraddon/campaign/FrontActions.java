package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityFlakVerdict;
import com.yourname.radaraddon.campaign.front.FrontRole;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Dispatches the existing campaign NPC actions. No extra damage or synthetic impact on failure. */
final class FrontActions {
    private FrontActions() {}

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
            var air = CampaignCityFlak.target(l, m, 0, light ? CampaignCityFlak.LIGHT_RANGE : CampaignCityFlak.HEAVY_RANGE,
                    null, riders::contains);
            if (air != null) {
                int result = CampaignCityFlak.dispatch(l, m, air, !light, -1, source, l.getGameTime());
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
        if (!clear(l, m, at, target)) return CampaignCityFlak.HOLD;
        boolean made = light ? CampaignGepardGun.fire(l, m, at, false, reach, source)
                : CampaignTankGun.fire(l, m, at, velocity.scale(20), source);
        if (!made) return CampaignCityFlak.HOLD;
        CampaignCityFlak.account(l.getGameTime(), !light);
        CampaignGepardGun.effects(l, m, at.subtract(m).normalize());
        return light ? CampaignCityFlak.LIGHT_GAP : CampaignVehicleBlockEntity.T72_RELOAD;
    }

    private static boolean clear(ServerLevel l, Vec3 m, Vec3 at, long target) {
        if (!Double.isFinite(at.lengthSqr()) || at.distanceToSqr(m) < 1 || !l.isPositionEntityTicking(BlockPos.containing(at)))
            return false;
        if(com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(l)
                && com.yourname.radaraddon.weather.WeatherPath.depth(l,m,at,false)<.22)return false;
        int steps = (int) Math.ceil(m.distanceTo(at) / 4);
        for (int i = 1; i < steps; i++)
            if (!l.isPositionEntityTicking(BlockPos.containing(m.lerp(at, (double) i / steps)))) return false;
        var hit = WorldShipRayClip.clip(l, m, at, 0);
        return (hit.miss() || target != 0 && hit.shipId() == target)
                && !CampaignGepardGun.friendlyInLine(l, m, at, target);
    }
}
