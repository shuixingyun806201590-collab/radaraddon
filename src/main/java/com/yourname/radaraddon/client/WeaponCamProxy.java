package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munition.runtime.MunitionDefinition;
import com.yourname.radaraddon.munition.runtime.MunitionTypes;
import com.yourname.radaraddon.munition.runtime.MunitionVisualStyle;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * WCAM-1（用户 11-04）：武器跟随视角里弹飞出客户端实体追踪范围后，在服务端位姿上画一个同类型的替身模型。
 * 替身用 EntityType.create 本地建、从不加入世界；同步数据从本机最后一次见到的活实体抄来；自有 BufferSource。
 * 实体回到追踪范围、爆炸停留、退出、MITL 时一律不画。只读客户端数据。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WeaponCamProxy {
    private static final int MEMORY = 64;
    private static final LinkedHashMap<UUID, WeaponCamProxyMemory> SEEN = new LinkedHashMap<>();
    /** 本机追踪中的可跟飞弹：每 4 tick 刷一次记忆（加入世界时同步数据还没到）。 */
    private static final LinkedHashMap<UUID, Entity> LIVE = new LinkedHashMap<>();
    private static final Set<EntityType<?>> BROKEN = new HashSet<>();
    private static int refreshTicks;
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(65536));

    private static boolean visible;
    @Nullable private static UUID shownId;
    private static double px, py, pz, vx, vy, vz;
    private static float lookYaw, lookPitch;

    @Nullable private static Entity proxy;
    @Nullable private static UUID proxyId;
    @Nullable private static ClientLevel proxyLevel;
    private static int proxyDataVersion = -1;
    private static boolean rendering;

    private WeaponCamProxy() {}

    /** 本机见到一枚可跟飞的弹：记类型、同步数据；在动时按它实际的 yRot/xRot 学朝向约定。 */
    public static void remember(@Nullable Entity e) {
        remember(e, true);
    }

    private static void remember(@Nullable Entity e, boolean learnRotation) {
        if (e == null || e.getUUID() == null) return;
        WeaponCamProxyMemory m = SEEN.remove(e.getUUID());   // re-put: newest last, oldest evicted first
        if (m == null || m.type != e.getType()) {
            m = new WeaponCamProxyMemory(e.getType(),
                    e instanceof Projectile ? WeaponCamProxyRotation.PROJECTILE : WeaponCamProxyRotation.LOOK);
        }
        SEEN.put(e.getUUID(), m);
        UUID watching = MissileChaseCamController.watchingUuid();
        Iterator<UUID> it = SEEN.keySet().iterator();
        while (SEEN.size() > MEMORY && it.hasNext()) {
            UUID old = it.next();
            if (!old.equals(shownId) && !old.equals(watching)) it.remove();   // never forget the round being followed
        }
        List<SynchedEntityData.DataValue<?>> data = e.getEntityData().getNonDefaultValues();
        if (data != null) {
            m.data = data;
            m.dataVersion++;
        }
        if (!learnRotation) return; // A detached snapshot uses an identity pose and a separate render matrix.
        Vec3 step = e.position().subtract(e.xo, e.yo, e.zo);
        if (step.lengthSqr() < 1.0e-4) step = e.getDeltaMovement();
        if (step.lengthSqr() > 1.0e-4) {
            Vec3 d = step.normalize();
            float ly = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            float lp = (float) Math.toDegrees(Math.atan2(-d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            m.rotation = m.rotation.learn(e.getYRot(), e.getXRot(), ly, lp);
        }
    }

    /** 控制器每帧调用（ComputeCameraAngles，普通跟随视角）。pos 为弹体中心（服务端 y 已含 0.45×高）。 */
    public static void publish(@Nullable UUID id, boolean clientLive, boolean hasPose, boolean lingering,
                               double[] pos, float yaw, float pitch, double[] velPerTick) {
        if (id != null && !clientLive && !lingering && hasPose && !SEEN.containsKey(id)
                && VS2ReflectionHelper.isLiveMinecraftLevel(Minecraft.getInstance().level)) {
            // The chase packet only has coordinates. Use the UUID-bound snapshot's catalog factory, never guess by name.
            Entity model = MunitionDisplay.cameraModel(id);
            remember(model != null ? model : WeaponEchoDisplay.cameraModel(id), false);
        }
        WeaponCamProxyMemory m = id == null ? null : SEEN.get(id);
        visible = WeaponCamProxyRules.canPublish(MissileChaseCamController.isFollowView(), lingering, clientLive,
                hasPose, m != null && !BROKEN.contains(m.type));
        if (!visible) return;
        shownId = id;
        px = pos[0]; py = pos[1]; pz = pos[2];
        vx = velPerTick[0]; vy = velPerTick[1]; vz = velPerTick[2];
        lookYaw = yaw; lookPitch = pitch;
    }

    /** 退出、爆炸停留、无信号、切弹、登出时清掉。 */
    public static void hide() {
        visible = false;
        shownId = null;
        dropProxy();
    }

    private static void dropProxy() {
        proxy = null;
        proxyId = null;
        proxyLevel = null;
        proxyDataVersion = -1;
    }

    private static boolean showing(Minecraft mc) {
        if (!visible || shownId == null || mc.level == null) return false;
        // Re-entry may assign a new numeric ID one packet before the controller rebinds.
        Entity live = LIVE.get(shownId);
        if (live != null && live.level() == mc.level && live.isAlive() && !live.isRemoved()
                && mc.level.getEntity(live.getId()) == live) return false;
        return VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)
                && MissileChaseCamController.isFollowView() && shownId.equals(MissileChaseCamController.watchingUuid())
                && !MunitionDisplay.finished(shownId);
    }

    @Nullable
    private static Entity ensureProxy(Minecraft mc) {
        WeaponCamProxyMemory m = SEEN.get(shownId);
        if (m == null || BROKEN.contains(m.type)) return null;
        if (proxy == null || proxyLevel != mc.level || !shownId.equals(proxyId) || proxy.getType() != m.type) {
            dropProxy();
            Entity made = m.type.create(mc.level);   // never added to the level
            if (made == null) {
                BROKEN.add(m.type);
                RadarAddonMod.LOGGER.warn("[WeaponCamProxy] {} cannot be created on the client; no far model for it", m.type);
                return null;
            }
            made.setUUID(shownId);
            proxy = made;
            proxyId = shownId;
            proxyLevel = mc.level;
        }
        if (m.data != null && proxyDataVersion != m.dataVersion) {
            proxy.getEntityData().assignValues(m.data);
            proxyDataVersion = m.dataVersion;
        }
        return proxy;
    }

    private static void place(Entity e, WeaponCamProxyMemory m) {
        double footY = py - e.getBbHeight() * 0.45;
        e.setPos(px, footY, pz);
        e.xo = px; e.yo = footY; e.zo = pz;
        e.xOld = px; e.yOld = footY; e.zOld = pz;
        float yaw = m.rotation.yaw(lookYaw), pitch = m.rotation.pitch(lookPitch);
        e.setYRot(yaw); e.yRotO = yaw;
        e.setXRot(pitch); e.xRotO = pitch;
        e.setDeltaMovement(vx, vy, vz);
    }

    // Run after MunitionDisplay (NORMAL). A fresh snapshot or an earlier camera pass is not a draw.
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || rendering) return;
        Minecraft mc = Minecraft.getInstance();
        if (!showing(mc) || MunitionDisplay.drawsDetached(shownId) || WeaponEchoDisplay.drawsDetached(shownId)) return;
        Entity e = ensureProxy(mc);
        WeaponCamProxyMemory m = SEEN.get(shownId);
        if (e == null || m == null) return;
        place(e, m);
        double r = Math.max(2.0, Math.max(e.getBbWidth(), e.getBbHeight()) * 4.0);
        if (!event.getFrustum().isVisible(new AABB(px - r, py - r, pz - r, px + r, py + r, pz + r))) return;
        Vec3 cam = event.getCamera().getPosition();
        BlockPos at = BlockPos.containing(px, py, pz);
        int light = MunitionDisplay.modelLight(mc.level, at);
        PoseStack pose = event.getPoseStack();
        rendering = true;
        pose.pushPose();
        try {
            pose.translate(e.getX() - cam.x, e.getY() - cam.y, e.getZ() - cam.z);
            mc.getEntityRenderDispatcher().getRenderer(e).render(e, e.getYRot(), event.getPartialTick(), pose, BUFFERS, light);
            MissileFarTrail.noteModel(e, e.getX(), e.getY(), e.getZ());
        } catch (RuntimeException ex) {
            // A third-party renderer that needs a live entity: log once, stop proxying that type, keep the camera alive.
            BROKEN.add(m.type);
            RadarAddonMod.LOGGER.warn("[WeaponCamProxy] renderer for {} failed on a detached copy; far model disabled for it", m.type, ex);
            dropProxy();
        } finally {
            pose.popPose();
            try { BUFFERS.endBatch(); } finally { rendering = false; }
        }
    }

    /** 尾焰：仅目录内弹种（与 MunitionDisplay 远处代理相同的视觉样式）；不跑实体 tick。 */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (++refreshTicks >= 4) {
            refreshTicks = 0;
            LIVE.values().removeIf(w -> w.isRemoved() || w.level() != mc.level);
            for (Entity w : LIVE.values()) remember(w);
        }
        if (!showing(mc) || MunitionDisplay.tracked(shownId)) return;
        Entity e = ensureProxy(mc);
        WeaponCamProxyMemory m = SEEN.get(shownId);
        if (e == null || m == null) return;
        place(e, m);
        e.tickCount++;
        MunitionDefinition def = MunitionTypes.CATALOG.byEntity(e);
        if (def == null) return;
        // if/else, not an enum switch: no synthetic WeaponCamProxy$1 in an event class.
        MunitionVisualStyle style = def.visualStyle();
        if (style == MunitionVisualStyle.ROCKET_TRAIL) {
            com.yourname.radaraddon.bread.procedures.Rocket_trailProcedure.visual(mc.level, px, py, pz, e, shownId);
        } else if (style == MunitionVisualStyle.ORDINANCE_TRAIL && e instanceof OrdinanceMissileEntity om) {
            Vec3 v = new Vec3(vx, vy, vz);
            Vec3 axis = v.lengthSqr() > 1.0e-6 ? v.normalize() : Vec3.directionFromRotation(lookPitch, lookYaw);
            com.yourname.radaraddon.ordnance.OrdinanceTrail.logical(om, axis);
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()) return;
        Entity e = event.getEntity();
        if (!(e instanceof OrdinanceMissileEntity) && !MissileChaseCamController.isChaseable(e)) return;
        remember(e);
        LIVE.put(e.getUUID(), e);
        Iterator<UUID> it = LIVE.keySet().iterator();
        while (LIVE.size() > MEMORY && it.hasNext()) { it.next(); it.remove(); }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        hide();
        SEEN.clear();
        LIVE.clear();
        BROKEN.clear();
    }
}
