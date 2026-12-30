package com.yourname.radaraddon.client.perf;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.client.CannonTraces;
import com.yourname.radaraddon.client.HitSfxClientConfig;
import com.yourname.radaraddon.client.HitSfxFlybyClient;
import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.rounds.RoundBatch;
import com.yourname.radaraddon.rounds.RoundMotion;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.effects.particles.smoke.TrailSmokeParticleData;
import rbasamoyai.createbigcannons.index.CBCSoundEvents;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

import static com.yourname.radaraddon.rounds.RoundBatch.*;

/** Client main thread only. CBC's own renderer reads a reusable, never-attached
 * display entity per type. No client world entity, collision, chunk or damage calls. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID,value=Dist.CLIENT)
public final class RoundDisplay {
    private static final int LIMIT=8192;
    private static final Int2ObjectOpenHashMap<Trace> LIVE=new Int2ObjectOpenHashMap<>();
    private static final AbstractAutocannonProjectile[] MODELS=new AbstractAutocannonProjectile[2];
    private static ClientLevel world;
    private static MultiBufferSource.BufferSource buffer;
    private static boolean reported;
    private RoundDisplay() {}

    private static final class Trace {
        final RoundMotion motion=new RoundMotion();
        int id, flags, quiet, ticks;
        boolean fresh, light;
        Vec3 direction=Vec3.ZERO;
        AABB bounds;
        void segment() {
            RoundMotion m=motion;
            if (direction.x!=m.dx || direction.y!=m.dy || direction.z!=m.dz) direction=new Vec3(m.dx,m.dy,m.dz);
            bounds=new AABB(m.x,m.y,m.z,m.x-m.dx,m.y-m.dy,m.z-m.dz).inflate(1);
        }
    }

    public static void receive(Connection connection,RoundBatch batch) {
        Minecraft mc=Minecraft.getInstance();
        ClientLevel level=mc.level;
        if (level==null || mc.getConnection()==null || mc.getConnection().getConnection()!=connection
                || !level.dimension().location().equals(batch.dimension)) return;
        if (world!=level) { reset(); world=level; }
        AirCombatProbe.batch(batch.count);
        if (!reported) {
            reported=true;
            RadarAddonMod.LOGGER.info("[Rounds91] visual stream active, using CBC renderers");
        }
        for (int i=0;i<batch.count;i++) {
            int id=batch.ids[i], p=3*i;
            Trace trace=LIVE.get(id);
            if (trace==null) {
                if (LIVE.size()>=LIMIT) { AirCombatProbe.visualRejected(); continue; }
                trace=new Trace();
                trace.id=id;
                // The visual stream shares the solid shot ID between gun classes. Freeze the
                // visual grade at first observation so drag cannot change it mid-flight.
                float dx=batch.step[p],dy=batch.step[p+1],dz=batch.step[p+2];
                trace.light=(batch.flags[i]&FLAK)==0 && dx*dx+dy*dy+dz*dz<=8.5*8.5;
                LIVE.put(id,trace);
            }
            trace.flags=batch.flags[i];
            trace.fresh=true;
            trace.motion.reset(batch.xyz[p],batch.xyz[p+1],batch.xyz[p+2],
                    batch.step[p],batch.step[p+1],batch.step[p+2]);
            trace.segment();
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || LIVE.isEmpty()) return;
        Minecraft mc=Minecraft.getInstance();
        if (mc.level!=world) { reset(); return; }
        if (mc.isPaused()) return;
        var camera=mc.gameRenderer.getMainCamera();
        Vec3 eye=camera.getPosition();
        var trail=CBCConfigs.SERVER.munitions.autocannonTrailType.get();
        int life=trail==AbstractAutocannonProjectile.TrailType.NONE ? 0 :
                CbcVisualWork.trailLife(trail==AbstractAutocannonProjectile.TrailType.SHORT?50:125);
        boolean sounds=CBCConfigs.CLIENT.enableAutocannonFlybySounds.get();
        boolean flyby=HitSfxClientConfig.flyby();
        int checked=0;
        int key=System.identityHashCode(world);
        long now=world.getGameTime();
        var it=LIVE.int2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            var entry=it.next();
            Trace t=entry.getValue();
            RoundMotion m=t.motion;
            if (!t.fresh && ((t.flags&LAST)!=0 || m.age>=RoundMotion.EXPIRE)) {
                if ((t.flags&LAST)==0) AirCombatProbe.visualExpired();
                HitSfxFlybyClient.endStream(entry.getIntKey());
                it.remove();
                continue;
            }
            long start=CbcVisualWork.startTick();
            if (!t.fresh) {
                m.advance();
                if (m.age<=RoundMotion.REFRESH+1) t.segment();
            }
            t.fresh=false;
            t.ticks++;
            if (t.quiet>0) t.quiet--;
            int requested=0, emitted=0;
            if (camera.isInitialized() && t.direction.lengthSqr()>1e-8 && m.age<=RoundMotion.REFRESH+1) {
                if (life>0) {
                    requested=10;
                    int mask=CbcVisualWork.streamMask(key,now,entry.getIntKey(),eye.distanceToSqr(m.x,m.y,m.z));
                    if (mask!=0) {
                        TrailSmokeParticleData particle=new TrailSmokeParticleData(life);
                        emitted=Integer.bitCount(mask);
                        while (mask!=0) {
                            double f=(Integer.numberOfTrailingZeros(mask)+1)*0.1;
                            mask&=mask-1;
                            world.addAlwaysVisibleParticle(particle,true,m.x-f*m.dx,m.y-f*m.dy,m.z-f*m.dz,
                                    drift(),drift(),drift());
                        }
                    }
                }
                if (flyby && t.ticks>=3 && checked<128 && eye.distanceToSqr(m.x,m.y,m.z)<=4096) {
                    checked++;
                    HitSfxFlybyClient.stream(mc,eye,entry.getIntKey(),m.x,m.y,m.z,m.dx,m.dy,m.dz);
                }
                if (sounds && mc.player!=null && t.bounds.distanceToSqr(mc.player.position())<4.0) {
                    if (t.quiet==0) {
                        float volume=t.direction.dot(mc.player.position().subtract(m.x-m.dx,m.y-m.dy,m.z-m.dz))<0 ? .25f:1f;
                        world.playLocalSound(m.x,m.y,m.z,CBCSoundEvents.AUTOCANNON_ROUND_FLYBY.getMainEvent(),
                                SoundSource.NEUTRAL,volume,.95f+world.random.nextFloat()*.2f,false);
                    }
                    t.quiet=3;
                }
            }
            if (start!=0) { AirCombatProbe.visualTick(); CbcVisualWork.endTick(start,requested,emitted); }
        }
    }

    private static double drift() { return world.random.nextDouble()*.004-.002; }

    private static AbstractAutocannonProjectile model(int index) {
        if (MODELS[index]==null) {
            var type=ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("createbigcannons",
                    index==0?"ap_autocannon":"flak_autocannon"));
            if (type==null || !(type.create(world) instanceof AbstractAutocannonProjectile display)) return null;
            display.setPos(0,0,0);
            MODELS[index]=display;
        }
        return MODELS[index];
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || LIVE.isEmpty()
                || Minecraft.getInstance().level!=world) return;
        if (buffer==null) buffer=MultiBufferSource.immediate(new BufferBuilder(65536));
        var pose=e.getPoseStack();
        var camera=e.getCamera().getPosition();
        var dispatcher=Minecraft.getInstance().getEntityRenderDispatcher();
        float partial=e.getPartialTick();
        try {
            // Two materials. Group by tracer flag to avoid switching buffers per round.
            for (int pass=0;pass<=TRACER;pass+=TRACER) {
                for (Trace t:LIVE.values()) {
                    if ((t.flags&TRACER)!=pass || t.motion.age>RoundMotion.REFRESH+1
                            || t.direction.lengthSqr()<1e-8 || !e.getFrustum().isVisible(t.bounds)) continue;
                    var display=model(t.flags&FLAK);
                    if (display==null) continue;
                    RoundMotion m=t.motion;
                    display.setTracer(pass==TRACER);
                    display.setDeltaMovement(t.direction);
                    display.setOrientation(t.direction);
                    // The first segment grows from the muzzle. CBC caps later ones to one step.
                    display.setTotalDisplacement(t.direction.length()*(t.ticks<=1?1:2));
                    display.xOld=-m.dx; display.yOld=-m.dy; display.zOld=-m.dz;
                    pose.pushPose();
                    try {
                        double x=m.x-camera.x-(1-partial)*m.dx, y=m.y-camera.y-(1-partial)*m.dy, z=m.z-camera.z-(1-partial)*m.dz;
                        if(pass==TRACER) CannonTraces.vehicle(world,t.id,t.light,x,y,z,m.dx,m.dy,m.dz,
                                t.direction.length()*(Math.max(0,t.ticks-1)+partial));
                        pose.translate(x,y,z);
                        AirCombatProbe.visualDraw();
                        dispatcher.getRenderer(display).render(display,0,partial,pose,buffer,LightTexture.FULL_BRIGHT);
                    } finally { pose.popPose(); }
                }
            }
        } finally { buffer.endBatch(); }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload e) { if (e.getLevel()==world) reset(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { reset(); }
    private static void reset() {
        var ids=LIVE.keySet().iterator();
        while (ids.hasNext()) HitSfxFlybyClient.endStream(ids.nextInt());
        LIVE.clear();
        MODELS[0]=MODELS[1]=null;
        world=null;
        reported=false;
    }
}
