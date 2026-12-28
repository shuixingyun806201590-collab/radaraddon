package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.munition.runtime.MunitionTypes;
import com.yourname.radaraddon.bread.procedures.Rocket_trailProcedure;
import com.yourname.radaraddon.munition.runtime.net.MunitionBatchPacket;
import com.yourname.radaraddon.munition.runtime.net.MunitionRemoval;
import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import java.util.*;
import static com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy.older;
import static com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy.newer;

/** Snapshot interpolation and detached far models. Never registers a proxy as a client entity. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class MunitionDisplay {
    private static final Map<UUID, MunitionDisplayTrack> TRACKS = new HashMap<>();
    private static final Map<UUID, MunitionDisplayStamp> REMOVED = new HashMap<>();
    private static final Map<UUID, Long> DETONATED = new LinkedHashMap<>();
    private static final Map<UUID, Entity> HELD_ENTITIES = new HashMap<>();
    private static final Set<UUID> RETIRED_SESSIONS = new HashSet<>();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(131072));
    private static final Vector3f FORWARD = new Vector3f();
    private static ClientLevel world;
    private static UUID session;
    private static boolean rendering;
    private static long renderPass;
    // Only holds references for the duration of this render pass.
    private static final ArrayList<MunitionDisplayTrack> FAR = new ArrayList<>();
    private MunitionDisplay() {}

    public static void clear() {
        JdamFallLoopSound.clear();
        TRACKS.clear(); REMOVED.clear(); HELD_ENTITIES.clear(); RETIRED_SESSIONS.clear(); DETONATED.clear();
        world = null; session = null;
    }
    static boolean ensureWorld() {
        ClientLevel now = Minecraft.getInstance().level;
        if (now != world) { clear(); world = now; }
        return world != null;
    }
    public static void accept(MunitionBatchPacket packet) {
        if (!ensureWorld() || !world.dimension().location().equals(packet.dimension())) return;
        if (!packet.session().equals(session)) {
            if (RETIRED_SESSIONS.contains(packet.session())) return;
            if (session != null) {
                RETIRED_SESSIONS.add(session);
                DETONATED.clear();
                MunitionFrameClock.resetServer();
                JdamFallLoopSound.clear();
            }
            TRACKS.clear(); REMOVED.clear(); HELD_ENTITIES.clear(); session = packet.session();
        }
        MunitionFrameClock.observe(packet.tick());
        long now = world.getGameTime();
        for (MunitionRemoval removal : packet.removed()) {
            MunitionDisplayTrack track = TRACKS.get(removal.id());
            if (track != null && older(removal.generation(), packet.tick(), track.current.generation(), track.currentTick)) continue;
            MunitionDisplayStamp stamp = REMOVED.get(removal.id());
            if (stamp != null && older(removal.generation(), packet.tick(), stamp.generation(), stamp.serverTick())) continue;
            Entity surviving = track == null ? null : actual(track);
            if (surviving != null) HELD_ENTITIES.put(removal.id(), surviving);
            if (track != null) JdamFallLoopSound.detach(removal.id());
            TRACKS.remove(removal.id());
            REMOVED.put(removal.id(), new MunitionDisplayStamp(removal.generation(), packet.tick(), now));
        }
        double receiptTime = MunitionFrameClock.present(Minecraft.getInstance().getFrameTime());
        long receiptNanos = MunitionFrameClock.receiptNanos();
        for (MunitionSnapshot snapshot : packet.snapshots()) {
            if (!snapshot.valid() || finished(snapshot.id())) continue;
            MunitionDisplayStamp stamp = REMOVED.get(snapshot.id());
            if (stamp != null && !newer(snapshot.generation(), packet.tick(), stamp.generation(), stamp.serverTick())) continue;
            MunitionDisplayTrack track = TRACKS.get(snapshot.id());
            if (track != null && !newer(snapshot.generation(), packet.tick(), track.current.generation(), track.currentTick)) continue;
            // A logical identity cannot change type, even across representation generations.
            if(track!=null && track.current.kind()!=snapshot.kind())continue;
            if (track == null) {
                track = new MunitionDisplayTrack();
                TRACKS.put(snapshot.id(), track);
                if (snapshot.kind() == 3) AirCombatProbe.newInfraredTrack();
            }
            track.update(snapshot, packet.tick(), now, receiptTime, receiptNanos, MunitionFrameClock.rate());
            com.yourname.radaraddon.client.director.DirectorRecorder.munition(world, snapshot);
            HELD_ENTITIES.remove(snapshot.id());
            REMOVED.remove(snapshot.id());
        }
    }
    /** Only called for a logical round's confirmed terminal event, never for generic explosion sources. */
    static void detonated(UUID id) {
        if (!ensureWorld()) return;
        if (DETONATED.size() >= 512 && !DETONATED.containsKey(id))
            DETONATED.remove(DETONATED.keySet().iterator().next());
        DETONATED.put(id, world.getGameTime());
        MunitionDisplayTrack track = TRACKS.remove(id);
        if (track != null) {
            Entity nativeEntity = actual(track);
            if (nativeEntity != null) HELD_ENTITIES.put(id, nativeEntity);
            stopEffects(track);
        }
        MissileFarTrail.stopEmission(id);
        JdamFallLoopSound.finish(id);
        RackFlightSound.finish(id);
    }

    public static boolean finished(UUID id) { return !DETONATED.isEmpty() && DETONATED.containsKey(id); }

    /** Reuse the rendered pose without advancing the presentation clock from a recording tick. */
    public static Vec3 recordedPosition(UUID id) {
        var track = TRACKS.get(id);
        if (track == null) return null;
        return track.poseFrame == Long.MIN_VALUE
                ? new Vec3(track.current.x(), track.current.y(), track.current.z())
                : new Vec3(track.shownX, track.shownY, track.shownZ);
    }

    public static boolean tracked(UUID id) {
        return ensureWorld() && (TRACKS.containsKey(id) || HELD_ENTITIES.containsKey(id) || finished(id));
    }
    /** Per AFTER_ENTITIES pass, not per tick or per frame: a second camera can have a different frustum. */
    public static boolean drawsDetached(UUID id) {
        MunitionDisplayTrack track = ensureWorld() ? TRACKS.get(id) : null;
        return track != null && track.submittedPass == renderPass && actual(track) == null;
    }

    /** Exact type and synced appearance for a followed UUID that never entered native client tracking. */
    static Entity cameraModel(UUID id) {
        MunitionDisplayTrack track = ensureWorld() ? TRACKS.get(id) : null;
        if (track == null) return null;
        Entity model = proxy(track);
        applyLayout(model, track.current);
        return model;
    }

    static int modelLight(ClientLevel level, BlockPos pos) {
        // An untracked outdoor chunk still uses the sky lightmap (including night), never emissive block light.
        return level.hasChunkAt(pos) ? LevelRenderer.getLightColor(level, pos) : LightTexture.pack(0, 15);
    }
    /** Called once from a migrated client entity tick, before vanilla arrow physics. */
    public static boolean apply(Entity entity) {
        if (entity == null || !entity.level().isClientSide() || !ensureWorld() || entity.level() != world) return false;
        MunitionDisplayTrack track = TRACKS.get(entity.getUUID());
        if (track == null) {
            // Interest can end before vanilla's entity tracking ends. Do not resume
            // client-only projectile physics while awaiting removal or resubscription.
            if (HELD_ENTITIES.get(entity.getUUID()) != entity) return false;
            entity.xo=entity.getX(); entity.yo=entity.getY(); entity.zo=entity.getZ();
            entity.yRotO=entity.getYRot(); entity.xRotO=entity.getXRot();
            entity.setDeltaMovement(0, 0, 0);
            return true;
        }
        if(entity.getClass()!=MunitionTypes.CATALOG.requireKind(track.current.kind()).entityClass())return false;
        track.actual = entity;
        double time = track.tickTime(MunitionFrameClock.tickTime(0));
        // Derive both interpolation endpoints from the same snapshot history, rather
        // than accepting coordinates most recently touched by a vanilla movement packet.
        track.sample(time - 1.0);
        entity.xo = track.x; entity.yo = track.y; entity.zo = track.z;
        FORWARD.set(0, 0, 1).rotate(track.rotation);
        entity.yRotO = (float)Math.toDegrees(Math.atan2(FORWARD.x, FORWARD.z));
        entity.xRotO = (float)Math.toDegrees(Math.atan2(FORWARD.y, Math.hypot(FORWARD.x, FORWARD.z)));
        track.sample(time);
        entity.setPos(track.x, track.y, track.z);
        FORWARD.set(0, 0, 1).rotate(track.rotation);
        float yaw = (float)Math.toDegrees(Math.atan2(FORWARD.x, FORWARD.z));
        float pitch = (float)Math.toDegrees(Math.atan2(FORWARD.y, Math.hypot(FORWARD.x, FORWARD.z)));
        // Keep interpolation on the short side of +/-180 degrees.
        entity.yRotO = yaw + net.minecraft.util.Mth.wrapDegrees(entity.yRotO - yaw);
        entity.xRotO = pitch + net.minecraft.util.Mth.wrapDegrees(entity.xRotO - pitch);
        entity.setYRot(yaw); entity.setXRot(pitch);
        MunitionSnapshot row = track.current;
        entity.setDeltaMovement(row.vx()/20.0, row.vy()/20.0, row.vz()/20.0);
        applyLayout(entity, row);
        return true;
    }
    static net.minecraft.world.phys.Vec3 soundPosition(java.util.UUID id, float partial) {
        var t = TRACKS.get(id);
        if (t == null) return null;
        present(t,partial,MunitionFrameClock.present(partial));
        return new Vec3(t.shownX,t.shownY,t.shownZ);
    }
    static Vec3 soundVelocity(UUID id) {
        var t=TRACKS.get(id);
        if (t==null) return Vec3.ZERO;
        return new Vec3(t.current.vx()/20.,t.current.vy()/20.,t.current.vz()/20.);
    }
    /** Near models use the presented orientation. A detached proxy already has the whole quaternion on its matrix. */
    static float modelAngle(Entity entity, float partial, boolean pitch) {
        if (TRACKS.isEmpty()) return Float.NaN;
        var track = TRACKS.get(entity.getUUID());
        if (track == null || track.proxy == entity || actual(track) != entity) return Float.NaN;
        present(track, partial, MunitionFrameClock.present(partial));
        return pitch ? track.shownPitch : track.shownYaw;
    }

    private static void present(MunitionDisplayTrack track,float partial,double clock) {
        long frame = MunitionFrameClock.frameNanos();
        if (frame == track.poseFrame) return;
        track.poseFrame = frame;
        double at = track.presentationTime(clock);
        track.sample(at);
        track.shownRotation.set(track.rotation);
        FORWARD.set(0, 0, 1).rotate(track.shownRotation);
        track.shownYaw = (float)Math.toDegrees(Math.atan2(FORWARD.x, FORWARD.z));
        track.shownPitch = (float)Math.toDegrees(Math.atan2(FORWARD.y, Math.hypot(FORWARD.x, FORWARD.z)));
        var row=track.current;
        var released=RackDropVisual.position(row.id(),partial,track.x,track.y,track.z);
        var handoff=MunitionSmoothing.takeNativeDraw(row.id(),row.vx()/20,row.vy()/20,row.vz()/20,MunitionFrameClock.rate());
        track.present(at,released==null?track.x:released.x,released==null?track.y:released.y,released==null?track.z:released.z,handoff);
    }
    @SubscribeEvent public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !ensureWorld()) return;
        boolean paused = Minecraft.getInstance().isPaused();
        BombWhistleOutput.pause(paused);
        if (paused) return;
        long now = world.getGameTime();
        // A stalled connection must not hand an authoritative near entity back to vanilla
        // arrow physics. Keep its last bounded pose until a lifecycle message removes it.
        // Unrepresented stale proxies may be forgotten and recreated on the next snapshot.
        TRACKS.entrySet().removeIf(e -> {
            MunitionDisplayTrack track = e.getValue();
            if (now - track.receivedTick <= 60) return false;
            JdamFallLoopSound.detach(e.getKey());
            return actual(track) == null;
        });
        if (!TRACKS.isEmpty()) {
            long start = AirCombatProbe.enabled() ? System.nanoTime() : 0;
            for (MunitionDisplayTrack track : TRACKS.values()) tickEffects(track, now);
            if (start != 0) AirCombatProbe.effects(System.nanoTime() - start);
        }
        JdamFallLoopSound.tickAll();
        HELD_ENTITIES.entrySet().removeIf(e -> e.getValue().isRemoved()
                || world.getEntity(e.getValue().getId()) != e.getValue());
        REMOVED.entrySet().removeIf(e -> now - e.getValue().clientTick() > 200);
        DETONATED.entrySet().removeIf(e -> now - e.getValue() > 200 && !HELD_ENTITIES.containsKey(e.getKey()));
    }
    @SubscribeEvent public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
    @SubscribeEvent public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() == world) clear();
    }
    private static Entity actual(MunitionDisplayTrack track) {
        if (track.actual != null && !track.actual.isRemoved()
                && world.getEntity(track.actual.getId()) == track.actual) return track.actual;
        track.actual = null;
        if (track.current.entityId() < 0) return null;
        Entity found = world.getEntity(track.current.entityId());
        if (found != null && found.getUUID().equals(track.current.id())
                && found.getClass()==MunitionTypes.CATALOG.requireKind(track.current.kind()).entityClass()) track.actual = found;
        return track.actual;
    }

    private static void applyLayout(Entity entity, MunitionSnapshot row) {
        if (!(entity instanceof OrdinanceMissileEntity missile) || row.layout().isEmpty()) return;
        missile.setEngineLit(row.powered());
        byte[] current=missile.layout();
        boolean same=current!=null && current.length==row.layout().size();
        if(same)for(int i=0;i<current.length;i++)if(current[i]!=row.layout().get(i).byteValue()) { same=false; break; }
        if(!same) {
            byte[] codes=new byte[row.layout().size()];
            for(int i=0;i<codes.length;i++)codes[i]=row.layout().get(i).byteValue();
            missile.setLayout(codes);
        }
    }

    private static Entity proxy(MunitionDisplayTrack track) {
        if (track.proxy == null) {
            track.proxy = MunitionTypes.CATALOG.requireKind(track.current.kind()).create(world);
            track.proxy.setUUID(track.current.id());
        }
        return track.proxy;
    }

    private static void stopEffects(MunitionDisplayTrack track) {
        JdamFallLoopSound.stopLogical(track.proxy);
        JdamFallLoopSound.stopForEntity(track.actual);
    }

    /** Shared by sound and tick FX. Reads only loaded fluid data; no entity tick is run. */
    static boolean effectActive(Entity proxy) {
        if (world == null || proxy.level() != world || Minecraft.getInstance().level != world) return false;
        MunitionDisplayTrack track = TRACKS.get(proxy.getUUID());
        if (track == null || track.proxy != proxy || world.getGameTime() - track.receivedTick > 60) return false;
        BlockPos pos = BlockPos.containing(proxy.getX(), proxy.getY(), proxy.getZ());
        return !world.hasChunkAt(pos) || world.getFluidState(pos).isEmpty();
    }

    private static void tickEffects(MunitionDisplayTrack track, long now) {
        if (now - track.receivedTick > 60 || track.lastFxTick == now) return;
        track.lastFxTick = now;
        var style = MunitionTypes.CATALOG.requireKind(track.current.kind()).visualStyle();
        // A coasting rocket has no motor FX. Preserve other styles' sound/lifecycle paths.
        if (!track.current.powered() && style == com.yourname.radaraddon.munition.runtime.MunitionVisualStyle.ROCKET_TRAIL) return;
        float partial = Minecraft.getInstance().getFrameTime();
        present(track, partial, MunitionFrameClock.present(partial));
        Entity proxy = proxy(track);
        proxy.setPos(track.shownX, track.shownY, track.shownZ);
        applyLayout(proxy, track.current);
        proxy.tickCount = (int)now;
        if (!effectActive(proxy)) {
            JdamFallLoopSound.terminalIfBound(proxy.getUUID());
            return;
        }
        switch(style) {
            case BOMB_FALL -> JdamFallLoopSound.ensureLogical(proxy);
            case ROCKET_TRAIL -> {
                if(track.current.powered())Rocket_trailProcedure.visual(world, track.shownX, track.shownY, track.shownZ, proxy, track.current.id());
            }
            case ORDINANCE_TRAIL -> {
                if(track.current.powered() && proxy instanceof OrdinanceMissileEntity missile) {
                    FORWARD.set(0,0,1).rotate(track.shownRotation);
                    com.yourname.radaraddon.ordnance.OrdinanceTrail.logical(missile,new Vec3(FORWARD.x,FORWARD.y,FORWARD.z));
                }
            }
            case NONE -> { }
        }
    }
    @SubscribeEvent public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || rendering) return;
        renderPass++;
        if (!ensureWorld() || TRACKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        double time = MunitionFrameClock.present(event.getPartialTick());
        boolean measure = AirCombatProbe.enabled();
        long start = measure ? System.nanoTime() : 0;
        int draws = 0;
        rendering = true;
        try {
            for (MunitionDisplayTrack track : TRACKS.values()) {
                present(track,event.getPartialTick(),time);
                double x=track.shownX, y=track.shownY, z=track.shownZ;
                if (measure && track.current.kind()==3 && world.getGameTime()-track.receivedTick<=60)
                    AirCombatProbe.infrared(x-camera.x,y-camera.y,z-camera.z);
                if (actual(track)!=null) continue;
                double extent=Math.max(2,track.current.layout().size()*.5+1);
                // Classify against the original camera projection before changing framebuffers.
                if (FarMunitionPass.beyond(event,x,y,z,extent)) {
                    FAR.add(track);
                    continue;
                }
                if (!event.getFrustum().isVisible(new AABB(x-extent,y-extent,z-extent,x+extent,y+extent,z+extent))) continue;
                drawProxy(track,mc,event,camera);
                draws++;
            }
            if (!FAR.isEmpty()) {
                // Flush near models once. All distant models share one depth target and camera.
                FarMunitionPass.begin(BUFFERS);
                try {
                    for (int i=0; i<FAR.size(); i++) drawProxy(FAR.get(i),mc,event,camera);
                } finally {
                    FarMunitionPass.end(BUFFERS);
                }
            }
        } finally {
            try {
                BUFFERS.endBatch();
            } finally {
                if (measure) AirCombatProbe.display(System.nanoTime()-start,draws+FAR.size(),FAR.isEmpty()?0:1);
                FAR.clear();
                rendering=false;
            }
        }
    }

    private static void drawProxy(MunitionDisplayTrack track,Minecraft mc,RenderLevelStageEvent event,Vec3 camera) {
        double x=track.shownX, y=track.shownY, z=track.shownZ;
        Entity proxy = proxy(track);
        applyLayout(proxy, track.current);
        proxy.setPos(x,y,z);
        proxy.xo=x; proxy.yo=y; proxy.zo=z;
        proxy.setYRot(0); proxy.yRotO=0; proxy.setXRot(0); proxy.xRotO=0;
        BlockPos pos = BlockPos.containing(x,y,z);
        int light = modelLight(world, pos);
        PoseStack pose=event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(x-camera.x,y-camera.y,z-camera.z);
            pose.mulPose(track.shownRotation);
            mc.getEntityRenderDispatcher().getRenderer(proxy).render(proxy,0,event.getPartialTick(),pose,BUFFERS,light);
            track.submittedPass = renderPass;
            MissileFarTrail.noteModel(proxy,x,y,z);
        } finally {
            pose.popPose();
        }
    }
}
