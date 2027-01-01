package com.yourname.radaraddon.vehicle.building.client;

import com.yourname.radaraddon.vehicle.building.FallingStructureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Client tick and render callbacks run on the main thread. Nothing is attached to server entities. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class StructureClient {
    private static final StructureCache<FallingStructureEntity,StructureClient> CACHE =
            new StructureCache<>(StructureClient::new, StructureClient::release);
    private static int particles, sounds;
    private final Matrix4f motion = new Matrix4f();
    private final Vector3f point = new Vector3f();
    private StructureMesh mesh;
    private boolean landed;

    private StructureClient() {}

    static StructureMesh mesh(FallingStructureEntity e, int light) {
        var slot = CACHE.get(e);
        if (slot.mesh == null) slot.mesh = new StructureMesh(e, light);
        return slot.mesh;
    }

    private void release() {
        if (mesh != null) mesh.close();
    }

    static void clear() {
        CACHE.clear();
        particles = sounds = 0;
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel && event.getEntity() instanceof FallingStructureEntity e)
            CACHE.remove(e);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) clear();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    @SubscribeEvent public static void budget(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) particles = sounds = 0;
    }

    static void tick(FallingStructureEntity e) {
        if (e.cellCount() > 0 && !e.isRemoved() && e.level() instanceof ClientLevel level)
            CACHE.get(e).effects(e, level);
    }

    private void locate(FallingStructureEntity e, int i) {
        motion.transformPosition((float)(e.relX(i)+.5-e.pivotX()), (float)(e.relY(i)+.5-e.pivotY()),
                (float)(e.relZ(i)+.5-e.pivotZ()), point);
    }

    private void effects(FallingStructureEntity e, ClientLevel level) {
        if (landed) return;
        int age = e.age(), land = e.landTick();
        boolean crack = age <= 1 && land < 0;
        landed = land >= 0 && age >= land;
        if (landed && age-land > 4) return;
        var mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(e.position()) > 96*96) return;
        var random = level.random;
        int count = e.cellCount(), mass = Math.min(12, (int)Math.sqrt(count));
        FallingStructureRenderer.applyMotion(motion.identity(), e.renderDrop(0), e.renderTheta(0), e.dirX(), e.dirZ());
        int anchor = random.nextInt(count);
        if (landed) {
            float bottom = Float.POSITIVE_INFINITY;
            for (int i = 0; i < count; i++) {
                locate(e, i);
                if (point.y < bottom) { bottom = point.y; anchor = i; }
            }
        }
        locate(e, anchor);
        if (sounds < 6 && (crack || landed || age % 9 == 5)) {
            var sound = landed ? SoundEvents.DEEPSLATE_BREAK :
                    crack ? SoundEvents.DRIPSTONE_BLOCK_BREAK : SoundEvents.GRAVEL_BREAK;
            level.playLocalSound(e.getX()+point.x, e.getY()+point.y, e.getZ()+point.z, sound, SoundSource.BLOCKS,
                    landed ? 2.8f+mass*.09f : crack ? 2.2f : .6f, (landed ? .53f : .72f)+random.nextFloat()*.11f, false);
            sounds++;
        }
        int burst = landed ? 22+mass*3 : crack ? 10+mass*2 : 1+mass/5;
        for (int k=0; k<burst && particles<160; k++, particles++) {
            int i = landed && k%3 == 0 ? anchor : random.nextInt(count);
            locate(e, i);
            double x=e.getX()+point.x+random.nextDouble()-.5, y=e.getY()+point.y, z=e.getZ()+point.z+random.nextDouble()-.5;
            double speed = landed ? .64 : crack ? .38 : .16;
            double vx=(random.nextDouble()-.5)*speed, vz=(random.nextDouble()-.5)*speed;
            if (k%3 == 1) {
                var chip = mc.particleEngine.createParticle(new BlockParticleOption(ParticleTypes.BLOCK,e.state(i)),
                        x,y,z,vx,0,vz);
                if (chip != null) chip.setParticleSpeed(vx, landed ? .1+random.nextDouble()*.35 : random.nextDouble()*.12, vz);
            } else {
                var dust = mc.particleEngine.createParticle(ParticleTypes.CLOUD,x,y,z,vx*.5,.02,vz*.5);
                if (dust != null) {
                    float tint = .45f + random.nextFloat()*.26f;
                    dust.setColor(tint, tint*.94f, tint*.86f);
                    dust.scale((landed ? 2.3f : crack ? 1.55f : .8f) * (.8f+random.nextFloat()*.4f));
                    dust.setLifetime((landed ? 26 : 12) + random.nextInt(14));
                }
            }
        }
    }
}
