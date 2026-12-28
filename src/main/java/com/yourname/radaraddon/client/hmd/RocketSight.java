package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.FarRocketPylonBlock;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.bread.procedures.Rocket_trailProcedure;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The one selected rocket rack. Only read loaded terrain, never move the camera or issue a shot. */
final class RocketSight {
    private static final GroundSightMath path = new GroundSightMath();
    private static final int INK = 0xfff5f8fa;
    private static WeakReference<Level> world = new WeakReference<>(null);
    private static long tick;
    private static LaserPodRackEntry selected;
    private static Vec3 impact;
    private static double spread;

    private RocketSight() {}

    static void draw(GuiGraphics g, Minecraft mc, LaserPodRackEntry rack) {
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        if (world.get() != mc.level || now != tick || !rack.equals(selected)) {
            if (world.get() != mc.level) world = new WeakReference<>(mc.level);
            selected = rack;
            tick = now;
            impact = solve(mc.level, rack);
        }
        int w = g.guiWidth(), h = g.guiHeight(), cx = w/2, cy = h/2;
        if (impact == null) {
            HmdSymbology.textCentered(g, mc.font, "RKT OUT", cx, cy+28, INK);
            return;
        }
        int[] p = HudWorldProjector.project(mc, impact, cx, cy, w, h);
        if (p[2] == 0) {
            HmdSymbology.drawCaret(g, p[0], p[1], Integer.compare(p[0],cx), Integer.compare(p[1],cy), INK);
            HmdSymbology.textCentered(g, mc.font, "RKT", p[0], p[1]+(p[1]>cy ? -16 : 8), INK);
            return;
        }
        double range = impact.distanceTo(mc.gameRenderer.getMainCamera().getPosition());
        double focal = h / (2 * Math.tan(Math.toRadians(HudWorldProjector.worldFovDeg() * .5)));
        int radius = (int) Math.min(h/3, Math.max(12, Math.round(focal * spread / Math.max(1,range))));
        HmdSymbology.drawCircle(g,p[0],p[1],8,INK,12);
        g.fill(p[0]-1,p[1]-1,p[0]+1,p[1]+1,INK);
        if (rack.count() > 1 || spread > 0) CcipHud.dashedRing(g,p[0],p[1],radius,0xbbe0e4e5);
        HmdSymbology.textCentered(g,mc.font,"RKT  R"+Math.round(range),p[0],p[1]+13,INK);
    }

    private static Vec3 solve(Level level, LaserPodRackEntry rack) {
        BlockPos pos = rack.rackPos();
        if (!level.hasChunkAt(pos)) return null;
        var state = level.getBlockState(pos);
        if (state.isAir()) return null;
        byte kind = FleetRackKinds.base(rack.kind());
        boolean heavy = kind == LaserPodRackScan.KIND_S25O;
        boolean pod = RocketpodOps.isRocketKind(kind);
        Object ship = VsPhysics.shipAt(level, pos);
        var face = RackVsLaunch.facing(state);
        Vec3 axis = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 local;
        double speed, range, cap, fall;
        int limit;
        if (heavy) {
            local = Vec3.atCenterOf(pos).add(FleetLaunchGeometry.rotate(
                    FleetLaunchGeometry.offset(FleetLauncherKind.O25, 0), face))
                    .subtract(axis.scale(FleetRound.S25O.halfLength()));
            speed = S25OPhysics.MUZZLE_SPEED;
            range = S25OPhysics.RANGE; cap = S25OPhysics.MAX_SPEED;
            fall = S25OPhysics.GRAVITY; limit = S25OPhysics.MAX_AGE;
        } else {
            local = Vec3.atCenterOf(pos).add(axis.scale(2.6)).add(0,pod ? -1.5 : 0,0);
            axis = axis.add(0, RackVsLaunch.pitchBiasAt(level,pos.getX(),pos.getY(),pos.getZ()),0).normalize();
            if (pod) {
                speed = RocketpodOps.muzzleSpeed(kind); cap = RocketpodOps.motorCap(kind);
                range = 1400; fall = Rocket_trailProcedure.CRUISE_GRAVITY;
                limit = Rocket_trailProcedure.LIFE_TICKS;
            } else if (state.getBlock() instanceof FarRocketPylonBlock pylon) {
                speed = pylon.kind().speed; cap = Double.POSITIVE_INFINITY;
                range = FarRocketOps.ENVELOPE_M; fall = -FarRocketOps.GRAVITY;
                limit = FarRocketOps.LIFE_TICKS;
            } else return null;
        }
        Vec3 from = ship == null ? local : VsPhysics.pointToWorld(ship,local,false);
        Vec3 dir = ship == null ? axis : VsPhysics.directionToWorld(ship,axis,false);
        if (from == null || dir == null || !Double.isFinite(from.lengthSqr()) || !(dir.lengthSqr() > .01)) return null;
        dir = dir.normalize();
        Vec3 velocity = VsPhysics.pointVelocity(ship,from);
        if (velocity == null || !Double.isFinite(velocity.lengthSqr())) return null;
        Vec3 carry = velocity.scale(.05);
        if (pod) speed += .32 + Math.min(1.8,carry.length()*.55);
        Vec3 v = dir.scale(speed).add(carry);
        from = from.add(dir.scale(.55));
        path.reset(from.x,from.y,from.z,v.x,v.y,v.z);
        Vec3 origin = from;
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        int last = 0;
        try (ShipRayQuery ignored = ShipRayQuery.open()) {
            while (path.age < limit && path.distance < range) {
                path.advance(heavy,cap,pod ? Rocket_trailProcedure.MOTOR_TICKS : 0,
                        Rocket_trailProcedure.MOTOR_BOOST,pod ? Rocket_trailProcedure.CRUISE_DRAG : 1,fall);
                if (!Double.isFinite(path.distance)) return null;
                boolean stop = path.y < level.getMinBuildHeight() || path.distance >= range || path.age >= limit
                        || !level.hasChunkAt(cell.set(path.x,path.y,path.z));
                // Group the near-linear ticks. Sub-block sag, one world-only clip per segment.
                if (!stop && path.age-last < (pod ? 8 : 4)) continue;
                Vec3 end = new Vec3(path.x,path.y,path.z);
                var hit = WorldShipRayClip.clipWorld(level,from,end);
                if (!hit.miss() && origin.distanceTo(hit.location()) <= range) {
                    spread = heavy ? 0 : pod ? (rack.count()>1 ? .5 : 0)
                            : origin.distanceTo(hit.location()) * Math.tan(Math.toRadians(FarRocketOps.SPREAD_SIGMA_DEG));
                    return hit.location();
                }
                if (stop) return null;
                from=end;
                last=path.age;
            }
        }
        return null;
    }
}
