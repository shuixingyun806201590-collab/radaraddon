package com.yourname.radaraddon.client;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;

/**
 * Smooth flight of this mod's fast weapons on the client (user 10-23: "极速很快的模型飞行时会因为 tps 出现模型抽搐或者卡顿").
 * Every server position update (move / teleport packet, MixinClientPacketListenerMunitionSmooth) feeds a {@link MunitionTrack};
 * the renderer samples the track in world space after the carrier transform is ready.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class MunitionSmoothing {
    private static final Map<Entity, MunitionTrack> TRACKS = new java.util.IdentityHashMap<>();
    private static final Map<Entity, ClientRackDeparture> DEPARTURES = new java.util.WeakHashMap<>();
    private static final Map<java.util.UUID, MunitionTrack> RECENT = new java.util.LinkedHashMap<>();
    /** Shipyard / far-out coordinates: VS moves these, leave them alone. */
    static final double FAR = 2_000_000;
    private static final double[] OUT = new double[3];
    private static final float[] ROT = new float[2];

    private MunitionSmoothing() {}

    /**
     * This mod's projectiles on vanilla entity sync, except flames and decoys (cosmetic, short-lived). Not the munition
     * runtime's kinds (MunitionDisplay already interpolates their snapshots on a server clock: user 10-23 "some falling
     * weapons are fine"). Air-dropped PBK and MK62 keep their own model rotation and terminal animation.
     */
    static boolean smoothed(Entity e) {
        if (!(e instanceof Projectile) || BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return false;
        if (MunitionDisplay.tracked(e.getUUID())) return false;
        if (ownAnimation(e)) return TRACKS.containsKey(e) && airborne(e);
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id != null && RadarAddonMod.MOD_ID.equals(id.getNamespace());
    }

    static boolean missile(net.minecraft.world.entity.EntityType<?> type) {
        var key = ForgeRegistries.ENTITY_TYPES.getKey(type);
        return key != null && RadarAddonMod.MOD_ID.equals(key.getNamespace()) && key.getPath().contains("missile");
    }

    private static MunitionTrack createTrack(Entity e) {
        MunitionTrack track = new MunitionTrack();
        track.missile = missile(e.getType());
        return track;
    }

    private static boolean ownAnimation(Entity e) {
        return e instanceof com.yourname.radaraddon.pbk.PbkBombEntity || e instanceof com.yourname.radaraddon.fleet.NavalMineEntity;
    }

    private static boolean airborne(Entity e) {
        if (e.onGround() || e.isInWater()) return false;
        if (e instanceof com.yourname.radaraddon.pbk.PbkBombEntity bomb) return bomb.opening(0) == 0;
        return e instanceof com.yourname.radaraddon.fleet.NavalMineEntity mine && !mine.contact() && !mine.armed();
    }

    static void pair(Entity entity, com.yourname.radaraddon.network.AamLaunchDirPacket packet) {
        if (packet.shipId != 0 && com.yourname.radaraddon.bread.BombFallAudio.isBombClass(entity))
            JdamFallLoopSound.release(entity.getUUID(), packet.shipId, packet.shipLocal,
                    com.yourname.radaraddon.bread.BombWhistleTier.of(entity));
        boolean positionOnly = ownAnimation(entity);
        if (positionOnly) {
            if (!airborne(entity) || packet.velocity.lengthSqr() < 1 || MunitionDisplay.tracked(entity.getUUID())) return;
        } else if (!smoothed(entity)) return;
        Vec3 p = packet.position, v = packet.velocity, drawn = p;
        Vec3 echo = WeaponEchoDisplay.lastDrawn(entity.getUUID());
        if (echo != null && packet.shipId == 0) drawn = echo;
        if (packet.shipId != 0) {
            Object ship = VS2ReflectionHelper.getShipById(entity.level(), packet.shipId);
            Vec3 local = packet.shipLocal;
            Vec3 at = VS2ReflectionHelper.shipyardPosToWorld(ship, local.x, local.y, local.z);
            if (at != null) {
                drawn = at;
                if (!positionOnly) DEPARTURES.put(entity, new ClientRackDeparture(packet));
            }
        }
        MunitionTrack track = TRACKS.computeIfAbsent(entity, MunitionSmoothing::createTrack);
        track.seed(p.x,p.y,p.z, v.x,v.y,v.z, drawn.x,drawn.y,drawn.z, MunitionFrameClock.receiptNanos());
    }

    /** Called with the original server tick; a delayed or bunched delivery cannot multiply the flight speed. */
    public static void snapshot(Entity e, long serverTick, Vec3 position, Vec3 velocity) {
        if (e == null || e.isRemoved() || e.level() != Minecraft.getInstance().level
                || Math.abs(position.x) > FAR || Math.abs(position.z) > FAR) return;
        if (!Double.isFinite(position.x + position.y + position.z + velocity.x + velocity.y + velocity.z)) return;
        if (ownAnimation(e)) {
            if (!airborne(e) || MunitionDisplay.tracked(e.getUUID()) || (!TRACKS.containsKey(e) && velocity.lengthSqr() < 1)) return;
        } else if (!smoothed(e)) return;
        MunitionTrack t = TRACKS.computeIfAbsent(e, MunitionSmoothing::createTrack);
        long now = MunitionFrameClock.receiptNanos();
        if (t.updates == 0) {
            Vec3 drawn = WeaponEchoDisplay.lastDrawn(e.getUUID());
            if (drawn == null) drawn = e.position();
            t.seed(position.x, position.y, position.z, velocity.x, velocity.y, velocity.z, drawn.x, drawn.y, drawn.z, now);
        }
        if (t.flight == null) {
            t.flight = new NativeFlightSamples();
            t.flight.missile = t.missile;
        }
        if (t.flight.add(serverTick, now, MunitionFrameClock.rate(), position.x, position.y, position.z, velocity.x, velocity.y, velocity.z))
            t.lastStampedPacket = now;
    }

    /** Called after the client applied a server position to e; pos is the position the server sent. */
    public static void server(Entity e, Vec3 pos) {
        if (e == null || pos == null || !smoothed(e)) return;
        if (Math.abs(pos.x) > FAR || Math.abs(pos.z) > FAR) { TRACKS.remove(e); return; }
        MunitionTrack t = TRACKS.computeIfAbsent(e, MunitionSmoothing::createTrack);
        if (t.updates == 0) {
            var echo = WeaponEchoDisplay.lastDrawn(e.getUUID());
            var v = e.getDeltaMovement();
            if (echo != null || t.missile && v.lengthSqr() > 1e-8) {
                // lerpTo has already applied the authoritative endpoint. Seed only the display track.
                Vec3 drawn = echo == null ? pos : echo;
                t.seed(pos.x,pos.y,pos.z,v.x,v.y,v.z,drawn.x,drawn.y,drawn.z,MunitionFrameClock.receiptNanos());
                return;
            }
        }
        var release = DEPARTURES.get(e);
        if (release != null && (pos.x != t.sx || pos.y != t.sy || pos.z != t.sz)) release.movementPackets++;
        t.server(pos.x, pos.y, pos.z, MunitionFrameClock.receiptNanos());
    }

    /** Sample once, after VS has committed this frame's transform. Rendering must never move the simulated entity. */
    @SubscribeEvent
    public static void frame(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || TRACKS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        float partial = event.getPartialTick();
        long now = MunitionFrameClock.frameNanos();
        double presentation = MunitionFrameClock.present(partial);
        for (var it = TRACKS.entrySet().iterator(); it.hasNext();) {
            var row = it.next();
            Entity e = row.getKey();
            if (level == null || e.level() != level || level.getEntity(e.getId()) != e || e.isRemoved()
                    || MunitionDisplay.tracked(e.getUUID()) || (ownAnimation(e) && !airborne(e))) {
                it.remove();
                DEPARTURES.remove(e);
                continue;
            }
            MunitionTrack t = row.getValue();
            var departure = DEPARTURES.get(e);
            boolean onRail = departure != null && departure.sample(level, now, t, OUT);
            if (!onRail && departure != null) DEPARTURES.remove(e);
            boolean stamped = !onRail && t.sample(now, presentation, OUT);
            t.drawX = OUT[0]; t.drawY = OUT[1]; t.drawZ = OUT[2]; t.drawable = true;
            if (!ownAnimation(e)) {
                if (stamped) t.attitude(now, t.flight.vx, t.flight.vy, t.flight.vz, ROT);
                else t.attitude(now, ROT);
            }
        }
    }

    public static float yaw(Entity e, float partial) {
        float managed = MunitionDisplay.modelAngle(e, partial, false);
        if (Float.isFinite(managed)) return managed;
        MunitionTrack t = TRACKS.get(e);
        return t != null && t.drawable && t.hasRot && !MunitionDisplay.tracked(e.getUUID())
                ? t.dyaw : net.minecraft.util.Mth.rotLerp(partial, e.yRotO, e.getYRot());
    }

    public static float pitch(Entity e, float partial) {
        float managed = MunitionDisplay.modelAngle(e, partial, true);
        if (Float.isFinite(managed)) return managed;
        MunitionTrack t = TRACKS.get(e);
        return t != null && t.drawable && t.hasRot && !MunitionDisplay.tracked(e.getUUID())
                ? t.dpitch : net.minecraft.util.Mth.lerp(partial, e.xRotO, e.getXRot());
    }

    public static boolean hasDrawPosition(Entity e) {
        var track = TRACKS.get(e);
        return (track != null && track.drawable) || RackDropVisual.has(e)
                || (e instanceof Projectile && MunitionDisplay.tracked(e.getUUID()));
    }

    /** Read the last presentation without advancing rack animation or querying any carrier. */
    public static Vec3 recordedPosition(Entity e) {
        var t = TRACKS.get(e);
        return t != null && t.drawable ? new Vec3(t.drawX, t.drawY, t.drawZ) : e.position();
    }

    /** Includes the carrier-frame departure and works for both the renderer and the moving sound source. */
    public static Vec3 drawPosition(Entity e, float partial) {
        Vec3 managed=MunitionDisplay.soundPosition(e.getUUID(),partial);
        if (managed!=null) return managed;
        var track = TRACKS.get(e);
        Vec3 raw = track != null && track.drawable
                ? new Vec3(track.drawX, track.drawY, track.drawZ) : e.getPosition(partial);
        Vec3 released = RackDropVisual.position(e.getUUID(), partial, raw.x, raw.y, raw.z);
        return released != null ? released : raw;
    }

    static Vec3 takeNativeDraw(com.yourname.radaraddon.weaponecho.WeaponEchoRow row, double tickRate) {
        return takeNativeDraw(row.id(),row.vx(),row.vy(),row.vz(),tickRate);
    }
    static Vec3 takeNativeDraw(java.util.UUID id, double vx, double vy, double vz, double tickRate) {
        var old = RECENT.remove(id);
        if (old == null || old.lastDrawTime == 0) return null;
        long elapsed = System.nanoTime() - old.lastDrawTime;
        if (elapsed > 400_000_000L) return null;
        double dt = WeaponEchoTrack.handoffTicks(elapsed, tickRate);
        return new Vec3(old.lastX + vx * dt, old.lastY + vy * dt, old.lastZ + vz * dt);
    }

    static Vec3 modelPosition(Entity e, float partial) {
        Vec3 displayed = MunitionDisplay.soundPosition(e.getUUID(), partial);
        if (displayed != null) return displayed;
        Vec3 p = drawPosition(e, partial);
        var release = RackReleaseVisualClient.pose(e, partial, e.getYRot(), e.getXRot());
        return release == null ? p : p.add(release.dx(), release.dy(), release.dz());
    }

    static Vec3 travelPerTick(Entity e) {
        var t = TRACKS.get(e);
        if (t != null && t.flight != null && t.flight.active) return new Vec3(t.flight.vx, t.flight.vy, t.flight.vz);
        if (t == null || !t.drawable || t.updates < 2) return e.position().subtract(e.xo,e.yo,e.zo);
        double scale = 50_000_000.0 / t.period;
        return new Vec3(t.vx*scale, t.vy*scale, t.vz*scale);
    }

    public static void noteDraw(Entity e, Vec3 offset, float partial) {
        if (!(e instanceof Projectile)) return;
        SkippedSectionEntityDraw.projectileDrawn(e);
        var t = TRACKS.get(e);
        if (t == null && !MissileFarTrail.hasTrack(e)) return;
        double x = e.xOld + (e.getX()-e.xOld)*partial;
        double y = e.yOld + (e.getY()-e.yOld)*partial;
        double z = e.zOld + (e.getZ()-e.zOld)*partial;
        if (offset != null) { x += offset.x; y += offset.y; z += offset.z; }
        // A cold-ejected AAM's renderer applies its rack pose after the dispatcher translation.
        var release = RackReleaseVisualClient.pose(e,partial,e.getYRot(),e.getXRot());
        if (release != null) { x += release.dx(); y += release.dy(); z += release.dz(); }
        if (t != null && !MunitionDisplay.tracked(e.getUUID())) {
            t.lastX = x; t.lastY = y; t.lastZ = z;
            t.lastDrawTime = System.nanoTime();
            if (RECENT.put(e.getUUID(), t) == null && RECENT.size() > 128)
                RECENT.remove(RECENT.keySet().iterator().next());
        }
        MissileFarTrail.noteModel(e,x,y,z);
    }

    public static Vec3 renderOffset(Entity e, float partial) {
        if (!hasDrawPosition(e)) return null;
        Vec3 drawn = drawPosition(e, partial);
        return drawn.subtract(e.xOld + (e.getX()-e.xOld)*partial, e.yOld + (e.getY()-e.yOld)*partial,
                e.zOld + (e.getZ()-e.zOld)*partial);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        TRACKS.clear();
        DEPARTURES.clear();
        RECENT.clear();
    }
}
