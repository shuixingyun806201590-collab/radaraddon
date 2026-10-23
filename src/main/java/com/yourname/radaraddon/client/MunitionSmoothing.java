package com.yourname.radaraddon.client;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Iterator;
import java.util.Map;

/**
 * Smooth flight of this mod's fast weapons on the client (user 10-23: "极速很快的模型飞行时会因为 tps 出现模型抽搐或者卡顿").
 * Every server position update (move / teleport packet, MixinClientPacketListenerMunitionSmooth) feeds a {@link MunitionTrack};
 * at the start of each frame the entity is placed so the renderer draws exactly the track point, with one tick of travel
 * between its old and current position (client-side trails and the weapon camera follow the model). Server logic is untouched.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class MunitionSmoothing {
    private static final Map<Integer, MunitionTrack> TRACKS = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    /** Shipyard / far-out coordinates: VS moves these, leave them alone. */
    static final double FAR = 2_000_000;
    private static final double[] OUT = new double[3], RATE = new double[3];
    private static final float[] ROT = new float[2];

    private MunitionSmoothing() {}

    /**
     * This mod's projectiles on vanilla entity sync, except flames and decoys (cosmetic, short-lived). Not the munition
     * runtime's kinds (MunitionDisplay already interpolates their snapshots on a server clock: user 10-23 "some falling
     * weapons are fine"), and not the ones with their own lerp (PBK bomb, naval mine: tumbling / floating).
     */
    static boolean smoothed(Entity e) {
        if (!(e instanceof Projectile) || BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return false;
        if (com.yourname.radaraddon.munition.runtime.MunitionTypes.CATALOG.byEntity(e) != null) return false;
        if (e instanceof com.yourname.radaraddon.pbk.PbkBombEntity || e instanceof com.yourname.radaraddon.fleet.NavalMineEntity) return false;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id != null && RadarAddonMod.MOD_ID.equals(id.getNamespace());
    }

    /** Called after the client applied a server position to e; pos is the position the server sent. */
    public static void server(Entity e, Vec3 pos) {
        if (e == null || pos == null || !smoothed(e)) return;
        if (Math.abs(pos.x) > FAR || Math.abs(pos.z) > FAR) { TRACKS.remove(e.getId()); return; }
        MunitionTrack t = TRACKS.computeIfAbsent(e.getId(), k -> new MunitionTrack());
        t.server(pos.x, pos.y, pos.z, System.nanoTime());
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || TRACKS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) { TRACKS.clear(); return; }
        long now = System.nanoTime();
        for (Iterator<Map.Entry<Integer, MunitionTrack>> it = TRACKS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, MunitionTrack> row = it.next();
            Entity e = level.getEntity(row.getKey());
            if (e == null || e.isRemoved()) { it.remove(); continue; }
            MunitionTrack t = row.getValue();
            t.display(now, OUT);
            t.rate(RATE);
            // lerp(pt, old, current) must land on the track point, and current - old must stay one tick of travel
            // (the weapon camera and trails read the round's motion from it): straddle the point by the tick step.
            double pt = event.renderTickTime, kx = RATE[0] / 20, ky = RATE[1] / 20, kz = RATE[2] / 20;
            e.setPos(OUT[0] + kx * (1 - pt), OUT[1] + ky * (1 - pt), OUT[2] + kz * (1 - pt));
            e.xo = e.xOld = OUT[0] - kx * pt;
            e.yo = e.yOld = OUT[1] - ky * pt;
            e.zo = e.zOld = OUT[2] - kz * pt;
            // Nose along the smoothed track (the arrow tick aims it along its own clamped, gravity-bent velocity instead).
            if (t.attitude(now, ROT)) {
                e.setYRot(ROT[0]); e.yRotO = ROT[0];
                e.setXRot(ROT[1]); e.xRotO = ROT[1];
            }
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        TRACKS.clear();
    }
}
