package com.yourname.radaraddon.client.director;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.observer.ReplayMeshes;
import com.yourname.radaraddon.client.observer.replay.ReplayBody;
import com.yourname.radaraddon.client.observer.replay.ReplayVec3;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.valkyrienskies.core.impl.game.ships.ShipObjectClient;

import java.util.*;

/** Live terrain, recorded clock and actors. Never spawn, tick or move world entities. */
final class DirectorPlayback implements AutoCloseable {
    private final ClientLevel level;
    private final String localActor;
    private final DirectorOutput output;
    private final DirectorFragments fragments;
    private final Map<Long, List<DirectorMount>> mounts;
    private long waitingSince;
    private int warm;
    private final ReplayMeshes meshes = new ReplayMeshes();
    private final PoseStack modelPose = new PoseStack();
    private final MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(new BufferBuilder(262144));
    private final List<DirectorShipView> installed = new ArrayList<>();
    private final Map<String, Entity> doubles = new HashMap<>();
    private final Set<String> hidden = new HashSet<>(), missing = new HashSet<>();
    private final Map<Long, DirectorActor> fallback = new LinkedHashMap<>();
    private List<DirectorActor> actors = List.of();
    private long day;
    private boolean changed, drawing;
    private double sourceTick;

    DirectorPlayback(ClientLevel level, DirectorOutput output) {
        this.level = level;
        localActor=DirectorScene.entityId(Minecraft.getInstance().player);
        this.output = output;
        mounts = DirectorMount.index(output.hulls);
        fragments = new DirectorFragments(level, output.take);
    }

    void sample(double tick) {
        sourceTick = tick;
        actors = output.take.actors(tick);
        hidden.clear();
        for (DirectorActor a : actors) {
            if (a.kind().equals("living") || a.kind().equals("player")) hidden.add(a.id());
        }
        doubles.keySet().removeIf(id -> {
            for (DirectorActor a : actors) if (a.id().equals(id)) return false;
            return true;
        });
    }

    boolean hideLive(Entity entity) {
        return changed && !drawing && entity.level() == level && (fragments.hide(entity)
                || entity instanceof LivingEntity && hidden.contains(DirectorScene.entityId(entity)));
    }

    // Never publish a static substitute as a successful replay of a moving assembly.
    // Leave the ordinary renderer running while the client receives the source ship.
    private boolean resident() {
        for (var actor : actors) {
            if (!actor.kind().equals("ship") || !actor.id().startsWith("ship_")) continue;
            long id = Long.parseLong(actor.id().substring(5));
            var required = mounts.get(id);
            if (required == null) continue;
            if (output.take.timeline.affected(id)) continue;
            var ship = VsPhysics.clientShip(level, id);
            String reason = null;
            if (!(ship instanceof ShipObjectClient client) || !nearPivot(actor, client)) reason = "原船未加载或已回收";
            else if (client.getTransformProvider() != null) reason = "船体正由其他视角接管";
            else for (DirectorMount part : required) {
                if (output.take.timeline.broken(part.pos().asLong())) continue;
                if (!part.ready(level, id)) {
                    reason = "部件未同步或已改变 " + part.block() + " " + part.pos();
                    break;
                }
            }
            if (reason != null) {
                long now = System.nanoTime();
                if (waitingSince == 0) {
                    waitingSince = now;
                    RadarAddonMod.LOGGER.warn("[DirectorTrace] waiting ship={} required={} reason={} staticFallback=false", id, required.size(), reason);
                }
                if (now - waitingSince > 5_000_000_000L)
                    throw new IllegalStateException("船 " + id + " " + reason + "，请在原船仍在场时导出，已回收需重新录制");
                warm = 3;
                return false;
            }
        }
        waitingSince = 0;
        if (warm > 0) { warm--; return false; }
        return true;
    }

    boolean begin() {
        if (!resident()) return false;
        day = level.getDayTime();
        changed = true;
        level.getLevelData().setDayTime(output.take.dayTime(sourceTick));
        RegionalWeatherAccess.previewFrame(level, output.take.rain(sourceTick), output.take.thunder(sourceTick));
        fallback.clear();
        boolean ready = true;
        for (DirectorActor actor : actors) {
            if (!actor.kind().equals("ship") || !actor.id().startsWith("ship_")) continue;
            long id = Long.parseLong(actor.id().substring(5));
            var ship = VsPhysics.clientShip(level, id);
            if (ship instanceof ShipObjectClient client && ship.getTransformProvider() == null
                    && nearPivot(actor, client)) {
                DirectorShipView view = new DirectorShipView(client, actor);
                installed.add(view);
                view.apply();
                continue;
            }
            ReplayBody hull = output.hulls.bodies.get(id);
            if (hull == null) { note(actor); continue; }
            if (ready && !meshes.ready(id)) {
                meshes.advance(hull);
                ready = meshes.ready(id);
            }
            if (meshes.ready(id) && (!hull.appearanceComplete() || !meshes.hasGeometry(id))) note(actor);
            fallback.put(id, actor);
        }
        return ready && fragments.prepare(sourceTick,meshes);
    }

    void trace(String shot, int frame, Vec3 camera) {
        DirectorTrace.start(level, actors, fallback, output.hulls, shot, frame, camera);
    }

    private static boolean nearPivot(DirectorActor actor, ShipObjectClient ship) {
        var p = ship.getTransform().getPositionInShip();
        return actor.pivot().distanceToSqr(p.x(), p.y(), p.z()) < 1024 * 1024;
    }

    private void note(DirectorActor actor) {
        if (missing.size() < 4096 && missing.add(actor.id())) {
            output.missingModels++;
            RadarAddonMod.LOGGER.warn("[Director] incomplete replay model id={} type={} tick={}",actor.id(),actor.type(),sourceTick);
        }
    }

    void draw(RenderLevelStageEvent e, boolean publish) {
        if (!changed || drawing) return;
        drawing = true;
        Vec3 camera = e.getCamera().getPosition();
        try {
            for (var entry : fallback.entrySet()) {
                DirectorActor a = entry.getValue();
                ReplayVec3 origin = output.hulls.origins.get(entry.getKey());
                Vec3 p = a.pos().subtract(camera), pivot = a.pivot(), scale = a.scale();
                Matrix4f matrix = new Matrix4f(e.getPoseStack().last().pose())
                        .translate((float) p.x, (float) p.y, (float) p.z)
                        .rotate(new Quaternionf(a.quat())).scale((float) scale.x, (float) scale.y, (float) scale.z)
                        .translate((float) (origin.x() - pivot.x), (float) (origin.y() - pivot.y), (float) (origin.z() - pivot.z));
                meshes.draw(entry.getKey(), matrix, e.getProjectionMatrix());
            }
            for (DirectorActor a : actors) {
                if (a.kind().equals("ship") || a.id().equals(localActor) || a.pos().distanceToSqr(camera) < .09) continue;
                if (!doubles.containsKey(a.id())) doubles.put(a.id(), model(a));
                Entity proxy = doubles.get(a.id());
                if (proxy == null) { note(a); continue; }
                render(e, camera, proxy, a);
            }
            fragments.draw(e,buffers,meshes,publish);
        } finally {
            drawing = false;
            buffers.endBatch();
        }
    }

    private Entity model(DirectorActor a) {
        try {
            if (a.kind().equals("player")) {
                UUID id = UUID.fromString(a.id().substring("player_".length()));
                var info = Minecraft.getInstance().getConnection();
                var player = info == null ? null : info.getPlayerInfo(id);
                GameProfile profile = player == null ? new GameProfile(id, "Director") : player.getProfile();
                return new RemotePlayer(level, profile);
            }
            ResourceLocation key = ResourceLocation.tryParse(a.type());
            if (key == null || !ForgeRegistries.ENTITY_TYPES.containsKey(key)) return null;
            var type = ForgeRegistries.ENTITY_TYPES.getValue(key);
            return type == null ? null : type.create(level);
        } catch (RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("[Director] model unavailable {}", a.type(), ex);
            return null;
        }
    }

    private void render(RenderLevelStageEvent e, Vec3 camera, Entity proxy, DirectorActor actor) {
        Vec3 p = actor.pos();
        proxy.setPos(p);
        proxy.xOld = proxy.xo = p.x;
        proxy.yOld = proxy.yo = p.y;
        proxy.zOld = proxy.zo = p.z;
        proxy.tickCount = (int) sourceTick;
        // MunitionDisplay.apply uses positive X/Y axes for projectiles, opposite to camera angles.
        int sign = actor.kind().equals("projectile") ? -1 : 1;
        proxy.setYRot(proxy.yRotO = sign * actor.yaw());
        proxy.setXRot(proxy.xRotO = sign * actor.pitch());
        proxy.setDeltaMovement(actor.vel().scale(.05));
        // CBC's renderer reads the independent projectile axis, not the vanilla yaw fields.
        // Only touch the detached playback model. Live shells stay under CBC control.
        if (proxy instanceof rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile shell
                && actor.vel().lengthSqr() > 1e-6) {
            shell.setOrientation(proxy.getDeltaMovement());
        }
        if (proxy instanceof LivingEntity living) {
            living.yBodyRotO = living.yBodyRot = living.yHeadRotO = living.yHeadRot = actor.yaw();
        }
        int light = level.hasChunkAt(proxy.blockPosition()) ? LevelRenderer.getLightColor(level, proxy.blockPosition())
                : LightTexture.FULL_BRIGHT;
        // A third-party renderer may fail after pushing its own transforms. Keep the world stack pristine.
        var pose = modelPose;
        pose.last().pose().set(e.getPoseStack().last().pose());
        pose.last().normal().set(e.getPoseStack().last().normal());
        pose.pushPose();
        try {
            pose.translate(p.x - camera.x, p.y - camera.y, p.z - camera.z);
            Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(proxy)
                    .render(proxy, proxy.getYRot(), (float) (sourceTick - (int) sourceTick), pose, buffers, light);
        } finally { pose.popPose(); }
    }

    void restore() {
        if (!changed) return;
        changed = false;
        fragments.restore();
        level.getLevelData().setDayTime(day);
        RegionalWeatherAccess.previewFrame(null, 0, 0);
        RuntimeException failure = null;
        for (DirectorShipView view : installed) {
            try { view.restore(); }
            catch (RuntimeException ex) {
                if (failure == null) failure = ex;
                else failure.addSuppressed(ex);
            }
        }
        installed.clear();
        if (failure != null) throw failure;
    }

    public void close() {
        try { restore(); }
        finally { fragments.close(); meshes.close(); doubles.clear(); }
    }
}
