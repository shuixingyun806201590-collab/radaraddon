package com.yourname.radaraddon.client.director;

import com.jozufozu.flywheel.backend.Backend;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3d;

import java.util.*;

/** Passive sample on the first and middle frame of a shot. No chunk creation or synthetic render calls. */
public final class DirectorTrace {
    private static DirectorTrace current;
    private final Set<Object> listed = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Object> rendered = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Object> layers = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ClientLevel level;
    private final List<DirectorActor> actors;
    private final Map<Long, DirectorActor> fallback;
    private final DirectorHulls hulls;
    private final String tag;
    private final Vec3 camera;
    private Vec3 cull, actual;
    private net.minecraft.client.renderer.culling.Frustum frustum;
    private boolean entityPass, blockPass;
    private int details, passes;

    private DirectorTrace(ClientLevel level, List<DirectorActor> actors, Map<Long, DirectorActor> fallback,
                          DirectorHulls hulls, String tag, Vec3 camera) {
        this.level = level;
        this.actors = actors;
        this.fallback = fallback;
        this.hulls = hulls;
        this.tag = tag;
        this.camera = camera;
    }

    static void start(ClientLevel level, List<DirectorActor> actors, Map<Long, DirectorActor> fallback,
                      DirectorHulls hulls, String shot, int frame, Vec3 camera) {
        current = new DirectorTrace(level, actors, fallback, hulls, shot + "/" + frame, camera);
    }

    public static void cull(Vec3 pos) { if (current != null) current.cull = pos; }
    public static void flywheelPass() { if (current != null) current.passes++; }
    public static void listed(BlockEntity be) {
        if (current != null && current.listed.size() < 4096) current.listed.add(be);
    }
    public static void rendered(Object object) {
        if (current != null && current.rendered.size() < 4096) current.rendered.add(object);
    }
    public static void layer(AbstractContraptionEntity part, com.mojang.blaze3d.vertex.PoseStack model) {
        DirectorFragments.poseMount(part, model);
        if (current != null && current.layers.size() < 1024) current.layers.add(part);
    }

    static void stage(RenderLevelStageEvent e) {
        var t = current;
        if (t == null || e.getCamera() != Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            t.entityPass = true;
            t.actual = e.getCamera().getPosition();
            t.frustum = e.getFrustum();
        }
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) t.blockPass = true;
    }

    static void clear() { current = null; }
    static void finish() {
        DirectorTrace t = current;
        clear();
        if (t == null || t.frustum == null || !VsPhysics.isLiveLevel(t.level)) return;
        RadarAddonMod.LOGGER.info("[DirectorTrace] {} camera={} cull={} delta={} entities={} blockEntities={} flywheel={} layerPasses={} matrices={}",
                t.tag, t.actual, t.cull, t.cull == null ? -1 : t.camera.distanceTo(t.cull),
                t.entityPass, t.blockPass, Backend.getBackendType(), t.passes, t.layers.size());
        for (var actor : t.actors) {
            if (actor.kind().equals("ship") && actor.id().startsWith("ship_"))
                t.ship(Long.parseLong(actor.id().substring(5)), actor);
        }
    }

    private Vec3 world(DirectorActor ship, Vec3 pos) {
        return ship.pos().add(ship.offset(pos.subtract(ship.pivot()).multiply(ship.scale())));
    }

    private boolean visible(DirectorActor a, AABB box) {
        Vec3 p = box.getCenter();
        if (!VsPhysics.clientShipyard(level, p)) return frustum.isVisible(box);
        Vec3 center = world(a, p);
        Vec3 x = a.offset(new Vec3(box.getXsize() * a.scale().x, 0, 0));
        Vec3 y = a.offset(new Vec3(0, box.getYsize() * a.scale().y, 0));
        Vec3 z = a.offset(new Vec3(0, 0, box.getZsize() * a.scale().z));
        return frustum.isVisible(AABB.ofSize(center, Math.abs(x.x)+Math.abs(y.x)+Math.abs(z.x),
                Math.abs(x.y)+Math.abs(y.y)+Math.abs(z.y), Math.abs(x.z)+Math.abs(y.z)+Math.abs(z.z)));
    }

    private void ship(long id, DirectorActor actor) {
        details = 0;
        var live = VsPhysics.clientShip(level, id);
        double delta = -1;
        if (live != null) {
            var p = actor.pivot();
            var v = live.getRenderTransform().getShipToWorld().transformPosition(new Vector3d(p.x,p.y,p.z));
            delta = actor.pos().distanceTo(new Vec3(v.x, v.y, v.z));
        }
        int scanned=0, count=0, drawn=0, matrix=0, inView=0;
        for (Entity e : level.entitiesForRendering()) {
            if (++scanned > 4096) break;
            if (!(e instanceof AbstractContraptionEntity part)) continue;
            BlockPos key = part instanceof CranePartEntity crane ? crane.owner() : part.blockPosition();
            if (key == null) continue;
            var owner = VsPhysics.clientShipAt(level, key);
            boolean matches = owner != null && owner.getId() == id;
            if (!matches && Vec3.atCenterOf(key).distanceToSqr(actor.pivot()) > 192*192
                    && part.position().distanceToSqr(actor.pos()) > 192*192) continue;
            boolean vis = visible(actor, e.getBoundingBoxForCulling());
            count++;
            if (vis) inView++;
            if (rendered.contains(part)) drawn++;
            if (layers.contains(part)) matrix++;
            if (details++ < 32 || !(part instanceof CranePartEntity) && details < 64)
                RadarAddonMod.LOGGER.info("[DirectorTrace] {} ship={} entity={}#{} anchor={} pos={} owner={} match={} list=true frustum={} dispatch={} createMatrices={} ready={}",
                        tag, id, part.getType(), e.getId(), key, e.position(), owner == null ? -1 : owner.getId(), matches,
                        vis, rendered.contains(part), layers.contains(part), part.isReadyForRender());
        }
        var hull = hulls.bodies.get(id);
        var o = hulls.origins.get(id);
        int beCount=0, registered=0, dispatched=0, calls=0, beView=0, hmg=0, missing=0;
        if (hull != null && o != null) for (var block : hull.blocks()) {
            if (!block.state().contains("radaraddon:") && !block.state().contains("create:")
                    && !block.state().contains("createbigcannons:cannon_mount")) continue;
            var pos = new BlockPos((int)o.x()+block.x(), (int)o.y()+block.y(), (int)o.z()+block.z());
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            BlockEntity be = chunk == null ? null : chunk.getBlockEntities().get(pos);
            if (be == null || be.isRemoved()) {
                if (block.state().contains("machinegun") || block.state().contains("limb_base")
                        || block.state().contains("bearing") || block.state().contains("createbigcannons:cannon_mount")) {
                    missing++;
                    if (details++ < 64) RadarAddonMod.LOGGER.info("[DirectorTrace] {} ship={} missingBE={} pos={}",tag,id,block.state(),pos);
                }
                continue;
            }
            var owner = VsPhysics.clientShipAt(level, pos);
            var renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
            boolean vis = visible(actor, be.getRenderBoundingBox());
            beCount++;
            if (vis) beView++;
            if (renderer != null) registered++;
            if (listed.contains(be)) dispatched++;
            if (rendered.contains(be)) calls++;
            if (be instanceof HeavymachinegunBlockEntity) hmg++;
            if (details++ < 64) RadarAddonMod.LOGGER.info("[DirectorTrace] {} ship={} BE={} at={} world={} owner={} match={} frustum={} registered={} listed={} BER={} aim={}",
                    tag,id,ForgeRegistries.BLOCK_ENTITY_TYPES.getKey(be.getType()),pos,world(actor,Vec3.atCenterOf(pos)),
                    owner == null ? -1 : owner.getId(),owner != null && owner.getId()==id,vis,renderer!=null,
                    listed.contains(be),rendered.contains(be),be instanceof HeavymachinegunBlockEntity gun ? gun.aimYaw()+"/"+gun.aimPitch() : "-");
        }
        RadarAddonMod.LOGGER.info("[DirectorTrace] {} ship={} loaded={} fallback={} transformError={} contraptions={} frustum={} dispatch={} matrices={} BE={} frustumBE={} registered={} list={} BER={} guns={} missing={} scanCapped={}",
                tag,id,live!=null,fallback.containsKey(id),delta,count,inView,drawn,matrix,beCount,beView,registered,dispatched,calls,hmg,missing,scanned>4096);
    }
}
