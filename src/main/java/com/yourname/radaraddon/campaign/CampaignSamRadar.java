package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.ew.EwJamEval;
import com.yourname.radaraddon.ew.EwBurnThrough;
import com.yourname.radaraddon.ew.EwPodIndex;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.radar.RadarContactResolve;
import com.yourname.radaraddon.radar.SensorPlatform;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.sensor.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;

/** Short-lived receiver-local history, owned by the campaign thread. Physical positions only feed sensors or fuzes. */
final class CampaignSamRadar {
    private CampaignSamRadar() {}

    static final class Channel {
        long checked = -1000, measured = -1000, crossingSince = -1, blindUntil;
        boolean accepted;
        Vec3 position = Vec3.ZERO, velocity = Vec3.ZERO;

        boolean sustainedCrossing(long now, double speed, double closing) {
            if (!CampaignSamRules.crossing(speed,closing)) { crossingSince = -1; return false; }
            if (crossingSince < 0) crossingSince = now;
            return now - crossingSince >= CampaignSamRules.HOLD;
        }

        void accept(long tick, Vec3 at, Vec3 motion) {
            measured = tick;
            position = at;
            velocity = motion;
            accepted = true;
        }

        boolean fresh(long now) {
            return accepted && CampaignSamRules.coast(now, measured, 20) && now >= blindUntil;
        }

        void remember(CampaignShot shot) {
            if (measured < 0 || measured < shot.trackAt) return;
            shot.track = position;
            shot.trackVelocity = velocity;
            shot.trackAt = measured;
        }
    }

    static Channel channel(CampaignUnit station, long ship) {
        var channels = station.samChannels;
        if (channels == null) station.samChannels = channels = new LinkedHashMap<>(8,.75f,true);
        Channel found = channels.get(ship);
        if (found != null) return found;
        if (channels.size() >= 32) channels.remove(channels.keySet().iterator().next());
        Channel next = new Channel();
        channels.put(ship,next);
        return next;
    }

    static boolean chaff(ServerLevel l, Vec3 receiver, Vec3 point) {
        Vec3 ray = point.subtract(receiver);
        double d2 = ray.lengthSqr();
        if (d2 < 1) return false;
        for (var puff : DecoyCloudIndex.query(l,point,96,CountermeasureCloud.TYPE_CHAFF)) {
            Vec3 offset = puff.pos.subtract(receiver);
            double dot = ray.dot(offset);
            if (puff.alive && dot > 0 && dot <= d2 + 24 * Math.sqrt(d2)
                    && offset.lengthSqr() - dot * dot / d2 <= 48 * 48) return true;
        }
        return false;
    }

    /** A single measurement, no second SNR penalty. Binary registry hits cannot defeat burn-through. */
    static boolean receive(ServerLevel l, CampaignSavedData d, Channel ch, long receiver, long ownShip, long id, long jammerId,
                           Vec3 origin, RadarFrame frame, double range, double noiseFraction, boolean tor, boolean active) {
        long now = d.clock;
        if (ch.checked == now) return ch.fresh(now);
        if (now - ch.checked > 20) ch.crossingSince = -1;
        ch.checked = now;
        ch.accepted = false;
        if (now < ch.blindUntil) return false;
        RadarSpan span = frame.spanOf(id);
        if (span == null || span.friend || !(span.pdPass || span.pd >= .28)
                || !Double.isFinite(span.cx + span.cy + span.cz + span.vx + span.vy + span.vz)) return false;
        long age = span.measurementTick == Long.MIN_VALUE ? 0 : l.getGameTime() - span.measurementTick;
        if (age < 0 || age >= CampaignSamRules.SAMPLE) return false;
        Vec3 point = new Vec3(span.cx,span.cy,span.cz);
        Vec3 ray = point.subtract(origin);
        double distance = ray.length();
        if (!(distance > 0 && distance <= range)) return false;
        var snap = SensorCore.snapshot(SensorPlatform.dimKey(l));
        // IrLos is the snapshot terrain obstruction test only, never a second sensor.
        if (snap == null || !IrLos.clear(snap,origin.x,origin.y,origin.z,point.x,point.y,point.z)) return false;
        Vec3 v = new Vec3(span.vx,span.vy,span.vz);
        double closing = EwBurnThrough.closing(origin,point,Vec3.ZERO,v);
        boolean notch = ch.sustainedCrossing(now,v.length(),closing);
        int ground = snap.heightAt(point.x,point.z);
        boolean low = span.clutterMasked || point.y <= Math.max(ground,l.getSeaLevel()) + 60;
        // EwJamEval resolves covering/HDN. GroundEwIndex includes AiGroundEwIndex and the dome's
        // own burn radius. EP/GST follows the live pod, including its EwEffectiveness offset.

        EwJamEval beam = noiseFraction > 0 ? EwJamEval.at(l,origin,Vec3.ZERO) : EwJamEval.NONE;
        boolean jam = noiseFraction > 0 && (GroundEwIndex.isAirJammed(l,origin,ownShip)
                || (!beam.hdn && (beam.inBeam || JammingRegistry.isJamming(l,jammerId,origin,range)
                || RadarJamRules.anyJam(frame.jam) || span.jamNoise > 0)));
        Vec3 spoof = noiseFraction > 0 && jammerId > 0
                ? EwPodIndex.decoyAim(l,jammerId,origin,point,v) : null;
        if (spoof != null) jam = true;
        double effect = jam ? noiseFraction : 0;
        boolean foil = chaff(l,origin,point);
        double probability = CampaignSamRules.interruption(d.config,tor,active,notch,foil,low,effect);
        double roll = CampaignSamRules.roll(l.getSeed(),receiver,jammerId == 0 ? id : jammerId,now);
        // Legacy suppression is binary. Use the same draw, never a second jam roll.
        if (jam && !span.burnRecovered && (RadarJamRules.suppressed(frame.jam) || !span.pdPass))
            probability = Math.max(probability,effect * (tor ? .85 : .56));
        if (roll < probability) {
            ch.blindUntil = now + (notch && foil || low && jam ? 30 : 10);
            return false;
        }
        if (spoof != null && !span.burnRecovered) {
            Vec3 error = spoof.subtract(point);
            double weight = Math.min(1,EwBurnThrough.decoyOffsetM(1)/Math.max(1,error.length()));
            point = point.add(error.scale(weight * effect * (active ? .20 : tor ? .48 : .30)));
        }
        ch.accept(now-age,point,v);
        return true;
    }

    static boolean lift(ServerLevel l, CampaignSavedData d, CampaignUnit radar, LiftFlight flight) {
        Channel ch=channel(radar,flight.contact);
        if (d.clock-ch.checked < CampaignSamRules.SAMPLE) return ch.fresh(d.clock);
        Vec3 o = radar.pos.add(0,6,0), at = flight.position, v = flight.velocity;
        RadarQuery q = new RadarQuery();
        q.dimKey = SensorPlatform.dimKey(l);
        q.ox=o.x; q.oy=o.y; q.oz=o.z;
        q.worldTick=l.getGameTime(); q.worldSeed=l.getSeed(); q.seaLevel=l.getSeaLevel();
        q.headingDeg=Math.toDegrees(Math.atan2(at.z-o.z,at.x-o.x));
        q.halfAzDeg=65; q.halfElDeg=70; q.elBelowDeg=25;
        q.peakPower=com.yourname.radaraddon.radar.RadarAperture.peakPower(60);
        q.gain=com.yourname.radaraddon.radar.RadarAperture.gainDb(60);
        q.maxRange = d.config.get("threat_pac");
        q.receiverJamScale = EwBurnThrough.radarNoise(o,at,v,CampaignSamRules.burn(d.config,false));
        q.overlay = new SensorBody[]{new SensorBody(flight.contact,at.x,at.y,at.z,v.x,v.y,v.z,
                12,5,15,q.worldTick,null,false,false,true,"AIRCRAFT")};
        SensorPlatform.ingest(l,o,q.maxRange);
        return receive(l,d,ch,radar.contact,radar.shipId,flight.contact,
                flight.plane == null ? flight.contact : flight.plane.id(),o,SensorCore.query(q),
                q.maxRange,q.receiverJamScale,false,false);
    }

    static boolean sam(CampaignShot s, CampaignUnit launcher) {
        if (s.source == 0) return false;
        return s.torShot || s.pacNode >= 0 || launcher != null &&
                (launcher.kind == CampaignKind.TOR || CampaignPacCycle.launcher(launcher.kind))
                || FleetRound.of(s.shell) == FleetRound.PAC2 || FleetRound.of(s.shell) == FleetRound.PAC3_MSE;
    }

    static Vec3 extrapolate(CampaignShot s, long now, long window) {
        return extrapolate(s.trackAt,s.track,s.trackVelocity,now,window);
    }

    static Vec3 extrapolate(long measured, Vec3 point, Vec3 velocity, long now, long window) {
        if (!CampaignSamRules.coast(now,measured,window)) return null;
        return point.add(velocity.scale((now-measured)/20d));
    }

    private static boolean terminal(ServerLevel l, CampaignSavedData d, CampaignShot s, long id, Vec3 at) {
        if (at == null || !CampaignSamRules.canGoActive(s.torShot,FleetRound.of(s.shell)==FleetRound.PAC3_MSE,
                at.distanceToSqr(s.pos))) return false;
        double range = CampaignSamRules.TERMINAL;
        double burn = range * d.config.get("tor_burn_ratio");
        double fraction = EwBurnThrough.radarNoise(s.pos,at,RadarContactResolve.vel(l,id),burn);
        if (s.seeker == null) s.seeker = new Channel();
        SensorPlatform.ingest(l,s.pos,range);
        boolean hit = SensorScanOps.pitbullSees(l,s.pos,s.body,60,range,id,s.shell,fraction,
                frame -> receive(l,d,s.seeker,s.id.getLeastSignificantBits(),0,id,id,s.pos,frame,range,fraction,false,true));
        if (hit) {
            s.samActive = true;
            s.seeker.remember(s);
            s.decoyUntil = 0;
        } else if (s.samActive) s.decoyUntil = Math.max(s.decoyUntil,s.seeker.blindUntil);
        return hit;
    }

    static Vec3 guide(ServerLevel l, CampaignSavedData d, CampaignShot s, CampaignUnit launcher,
                      CampaignNode node, CampaignUnit radar, LiftFlight lift) {
        if (s.pacReleased || s.torReleased || s.target == 0) return null;
        boolean tor = s.torShot || launcher != null && launcher.kind==CampaignKind.TOR;
        if (d.clock >= s.nextSamCheck) {
            s.nextSamCheck = d.clock + CampaignSamRules.SAMPLE;
            if (!tor && FleetRound.of(s.shell)==FleetRound.PAC3_MSE) {
                long id = lift != null && lift.plane != null ? lift.plane.id() : s.target;
                terminal(l,d,s,id,RadarContactResolve.pos(l,id));
            }
            if (!s.samActive) {
                CampaignUnit station = tor ? launcher : radar;
                if (CampaignIff.armed(node) && station != null && station.alive() && station.radiating
                        && (tor || node.lockShip == s.target && CampaignSamRules.coast(d.clock,node.lockSeen,20))) {
                    Channel ch = channel(station,s.target);
                    if (tor && d.clock - ch.checked >= CampaignSamRules.SAMPLE) {
                        for (var player : l.players()) {
                            if (CampaignIntel.playerShip(player) != s.target) continue;
                            if (CampaignIff.hostile(l,d,node,CampaignIff.station(l,station),player)
                                    && CampaignIntel.airborne(l,player))
                                CampaignIntel.enemySees(l,station,player,d.config.get("tor_range")*1.2);
                            break;
                        }
                    }
                    if (ch.fresh(d.clock) && d.clock >= s.decoyUntil
                            && (!tor || CampaignVehicles.torGuides(d,station,ch.position))) ch.remember(s);
                    if (ch.blindUntil > d.clock) s.decoyUntil = ch.blindUntil;
                }
            }
        }
        return extrapolate(s,d.clock,d.config.ticks("sam_coast_seconds"));
    }
}
