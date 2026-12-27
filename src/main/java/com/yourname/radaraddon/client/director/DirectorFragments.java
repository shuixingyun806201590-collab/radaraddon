package com.yourname.radaraddon.client.director;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.debris.ThrownTurretEntity;
import com.yourname.radaraddon.bread.procedures.ShellRackExplodeFx;
import com.yourname.radaraddon.client.observer.ReplayMeshes;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.damage.*;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import java.util.*;

import static com.yourname.radaraddon.client.director.DirectorJson.check;

/** One instance per export. No world insertion, physics writes, damage operations or server commands. */
final class DirectorFragments {
    private final ClientLevel level;
    private final DirectorTake take;
    private final DirectorTimeline timeline;
    private final Map<String,Entity> live=new HashMap<>(), debris=new HashMap<>();
    private final List<DirectorJointRestore> restore=new ArrayList<>();
    private final Map<DirectorBody,DirectorBodyPose> missing=new LinkedHashMap<>();
    // Only while a frame is installed. At most one entry per recorded body (MAX_BODIES).
    private static DirectorFragments active;
    private final Map<AbstractContraptionEntity,DirectorBodyPose> mounts=new IdentityHashMap<>();
    private int applied;
    private final Set<String> loggedMounts=new HashSet<>();
    private final Set<String> boundSkins=new HashSet<>();
    private long donorBytes;
    private final Set<String> logged=new HashSet<>();
    private int nextLook,last=-1;
    private double time;
    private int effects,rendered,joints;

    DirectorFragments(ClientLevel level, DirectorTake take) {
        this.level=level;
        this.take=take;
        timeline=take.timeline;
    }

    boolean hide(Entity e) {
        return (e instanceof ThrownTurretEntity || e instanceof LimbDebrisEntity)
                && timeline.bodies.containsKey(e.getStringUUID());
    }

    private void findLive() {
        if (nextLook-- > 0) return;
        nextLook=19;
        live.clear();
        int n=0;
        for(Entity e:level.entitiesForRendering()) {
            if (++n>4096) break;
            if (e instanceof AbstractContraptionEntity && timeline.bodies.containsKey(e.getStringUUID()))
                live.put(e.getStringUUID(),e);
        }
    }

    boolean prepare(double tick,ReplayMeshes meshes) {
        time=tick;
        if (timeline.bodies.isEmpty()) return true;
        findLive();
        missing.clear();
        for (var b:timeline.bodies.values()) {
            if (!b.assembly()) continue;
            var actor=take.actor("ship_"+b.ship,tick);
            if(actor==null) continue;
            var pose=b.at(tick);
            if (pose==null) continue;
            var e=live.get(b.id);
            if(e instanceof AbstractContraptionEntity part && part.isAlive() && part.getContraption()!=null) {
                if(part instanceof CranePartEntity crane && crane.owner()!=null && crane.owner().asLong()==b.owner) {
                    restore.add(new DirectorJointRestore(crane,new Vec3(crane.xo,crane.yo,crane.zo),
                            crane.position(),crane.rotation(0),crane.rotation()));
                    var q=pose.q();
                    crane.snapPose(pose.pos().add(-.5,-.5,-.5),new double[]{q.w,q.x,q.y,q.z});
                    joints++;
                } else if (b.kind.equals("mount")) {
                    mounts.put(part,pose);
                    active=this;
                }
                continue;
            }
            if(b.kind.equals("mount") && boundSkins.add(b.id))
                donorBytes+=DirectorSkins.bind(level,b,DirectorSkins.LIMIT-timeline.skinBytes-donorBytes);
            if (!meshes.ready(b.mesh.id())) {
                meshes.advance(b.mesh);
                if(!meshes.ready(b.mesh.id())) return false;
            }
            check(meshes.hasGeometry(b.mesh.id()),"部件外观不可用 "+b.id);
            missing.put(b,pose);
        }
        return true;
    }

    // CaptureBodies stores the transformed centre of cell (0,0,0), in shipyard coordinates.
    // Apply before Create composes projection and light matrices. Keep its real model and BEs.
    static void poseMount(AbstractContraptionEntity part,PoseStack model) {
        DirectorFragments frame=active;
        if(frame==null)return;
        var p=frame.mounts.get(part);
        if(p==null)return;
        float f=com.simibubi.create.foundation.utility.AnimationTickHolder.getPartialTicks();
        double x=p.pos().x-net.minecraft.util.Mth.lerp((double)f,part.xOld,part.getX());
        double y=p.pos().y-net.minecraft.util.Mth.lerp((double)f,part.yOld,part.getY());
        double z=p.pos().z-net.minecraft.util.Mth.lerp((double)f,part.zOld,part.getZ());
        check(x*x+y*y+z*z<4096.0*4096,"炮塔回放偏移越界");
        model.last().pose().identity();
        model.last().normal().identity();
        model.translate(x,y,z);
        model.mulPose(new Quaternionf(p.q()));
        model.translate(-.5,-.5,-.5);
        if(frame.loggedMounts.add(part.getStringUUID()))
            RadarAddonMod.LOGGER.info("[DirectorLife] native mount {} tick={} q={}",part.getStringUUID(),frame.time,p.q());
        frame.applied++;
    }

    void restore() {
        if(active==this)active=null;
        mounts.clear();
        for (var old:restore) {
            old.entity().snapPose(old.prev(),old.a());
            old.entity().setPose(old.pos(),old.b());
        }
        restore.clear();
    }

    void draw(RenderLevelStageEvent e,MultiBufferSource.BufferSource buffers,ReplayMeshes meshes,boolean publish) {
        Vec3 camera=e.getCamera().getPosition();
        for(var row:missing.entrySet()) {
            var b=row.getKey();
            var p=row.getValue();
            var actor=take.actor("ship_"+b.ship,time);
            Vec3 pos=actor.pos().subtract(camera), off=p.pos().subtract(actor.pivot()),scale=actor.scale();
            var matrix=new Matrix4f(e.getPoseStack().last().pose())
                    .translate((float)pos.x,(float)pos.y,(float)pos.z).rotate(new Quaternionf(actor.quat()))
                    .scale((float)scale.x,(float)scale.y,(float)scale.z)
                    .translate((float)off.x,(float)off.y,(float)off.z).rotate(new Quaternionf(p.q()));
            meshes.draw(b.mesh.id(),matrix,e.getProjectionMatrix());
            if(logged.add(b.id)) RadarAddonMod.LOGGER.info("[DirectorLife] restored {} {} ship={} tick={}",b.kind,b.id,b.ship,time);
        }
        int t=(int)time;
        boolean emit=publish && t!=last;
        for (var b:timeline.bodies.values()) {
            if (b.assembly()) continue;
            var p=b.at(time);
            if (p==null) continue;
            var proxy=debris.get(b.id);
            if (proxy==null) { proxy=create(b); debris.put(b.id,proxy); }
            proxy.setPos(p.pos());
            proxy.xo=proxy.xOld=proxy.getX();
            proxy.yo=proxy.yOld=proxy.getY();
            proxy.zo=proxy.zOld=proxy.getZ();
            int age=t-b.first();
            proxy.tickCount=age;
            var q=p.q();
            if(proxy instanceof ThrownTurretEntity turret) {
                turret.setReplayRotation((float)q.x,(float)q.y,(float)q.z,(float)q.w);
                turret.setReplaySmokeUntil(level.getGameTime()+b.smoke-age);
                if(emit && b.smoke>age) turret.emitReplaySmoke(level.getGameTime(),age);
            } else if(proxy instanceof LimbDebrisEntity limb) {
                limb.setReplayRotation((float)q.x,(float)q.y,(float)q.z,(float)q.w);
                if(emit) limb.emitReplaySmoke(age);
            }
            var pose=e.getPoseStack();
            pose.pushPose();
            try {
                Vec3 delta=p.pos().subtract(camera);
                pose.translate(delta.x,delta.y,delta.z);
                var renderer=Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(proxy);
                renderer.render(proxy,0,(float)(time-t),pose,buffers,LevelRenderer.getLightColor(level,proxy.blockPosition()));
                rendered++;
                if(logged.add(b.id)) RadarAddonMod.LOGGER.info("[DirectorLife] native {} {} smoke={} tick={}",b.kind,b.id,b.smoke,time);
            } finally { pose.popPose(); }
        }
        if(emit) {
            int from=last<0 || t<last || t-last>2?t-1:last;
            var connection=Minecraft.getInstance().getConnection();
            for(int i=timeline.next(from);i<timeline.events.size();i++) {
                var cue=timeline.events.get(i);
                if(cue.tick()>t)break;
                if(!cue.type().equals("NATIVE_FX_CUE")) {
                    RadarAddonMod.LOGGER.info("[DirectorLife] {} ship={} tick={} entity={}",cue.type(),cue.ship(),cue.tick(),cue.entity());
                    continue;
                }
                if(connection==null)continue;
                var p=cue.point();
                if(cue.detail().startsWith("s50_pad;"))
                    com.yourname.radaraddon.limb.S50PadFx.replay(cue.detail(),p,connection::handleParticleEvent);
                else if(cue.detail().startsWith("limb_break"))
                    LimbDamageEvents.replay(level,cue.detail(),p.x,p.y,p.z,connection::handleParticleEvent);
                else if(cue.detail().equals("shellrack_blast")||cue.detail().equals("shellrack_flames"))
                    ShellRackExplodeFx.replay(level,cue.detail(),p.x,p.y,p.z,connection::handleParticleEvent);
                else continue;
                effects++;
            }
            last=t;
        }
    }

    private Entity create(DirectorBody b) {
        var type=ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("radaraddon",b.kind.equals("limb")?"limb_debris":"thrown_turret"));
        Entity e=type==null?null:type.create(level);
        check(e instanceof LimbDebrisEntity || e instanceof ThrownTurretEntity,"残骸注册");
        var buffer=new FriendlyByteBuf(Unpooled.wrappedBuffer(b.spawn));
        try {
            ((IEntityAdditionalSpawnData)e).readSpawnData(buffer);
            check(!buffer.isReadable(),"残骸长度");
            if(e instanceof ThrownTurretEntity t) check(t.snapshot()!=null,"残骸快照");
            if(e instanceof LimbDebrisEntity d) {
                check(!d.states().isEmpty(),"断肢快照");
                for(Vec3 off:d.offsets()) check(off.lengthSqr()<4096.0*4096,"断肢坐标");
            }
        } finally {buffer.release();}
        return e;
    }

    void close() {
        restore();
        RadarAddonMod.LOGGER.info("[DirectorLife] tracks={} poses={} detachedMeshes={} debrisDraws={} nativeFX={}",
                timeline.bodies.size(),joints,logged.size()-debris.size(),rendered,effects);
        RadarAddonMod.LOGGER.info("[DirectorLife] native mount matrices={}",applied);
        missing.clear();live.clear();debris.clear();loggedMounts.clear();boundSkins.clear();
    }
}

record DirectorJointRestore(CranePartEntity entity, Vec3 prev, Vec3 pos, double[] a, double[] b) {}
