package com.yourname.radaraddon.beampd.client;

import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.beampd.BeamPdBlockEntity;
import com.yourname.radaraddon.beampd.BeamPdClientHook;
import com.yourname.radaraddon.beampd.BeamPdGeometry;
import com.yourname.radaraddon.beampd.BeamPdTuning;
import com.yourname.radaraddon.cannon.lance.LanceRegistry;
import com.yourname.radaraddon.client.beam.BeamColumnRenderer;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LZ-1 client: the beam (world-space column from the emitter to the synced aim point, shared BeamColumnRenderer = own
 * buffer, additive) and the sounds, driven only by the block entity's update tag (no packet). Sounds reuse registered
 * events: doors = vanilla iron trapdoor open / close; lasing = the light lance's fire_start then fire_loop, stop on cease,
 * impact on a kill (no new sound registration). Budget: at most MAX_BEAMS beams drawn per frame, nearest first not needed
 * (turrets are few); beams expire when the turret leaves LASING or unloads. Client only, top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BeamPdBeams {
    private static final Map<BeamPdBlockEntity, BeamPdClientState> TURRETS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final int MAX_BEAMS = 32;
    /** light_lance fire_start length (4.29 s) before its loop takes over, as LanceClientBeams. */
    private static final int FIRE_START_TICKS = 86;
    private static final float VOL = 1.1f, PITCH = 1.25f;
    private static final int CORE = 0xFFF4E6, SHELL = 0xFF5A30;

    private BeamPdBeams() {}

    public static void install() {
        BeamPdClientHook.install(be -> TURRETS.computeIfAbsent(be, k -> new BeamPdClientState()));
    }

    /** Emitter, world, from the drawn pose (ship-aware). */
    static Vec3 emitter(BeamPdBlockEntity be, float pt) {
        float[] s = BeamPdTurn.shown(be, pt);
        BlockPos pos = be.getBlockPos();
        Vec3 local = Vec3.atBottomCenterOf(pos).add(BeamPdGeometry.emitter(s[0], s[1]));
        try {
            Object ship = VS2ReflectionHelper.getShipManagingPos(be.getLevel(), pos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, local.x, local.y, local.z);
                if (w != null) return w;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // VS absent on this client: the turret is in the world frame.
        }
        return local;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) { clear(); return; }
        if (mc.isPaused()) return;
        boolean particles = mc.options.particles().get() != ParticleStatus.MINIMAL;
        synchronized (TURRETS) {
            Iterator<Map.Entry<BeamPdBlockEntity, BeamPdClientState>> it = TURRETS.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                BeamPdBlockEntity be = e.getKey();
                BeamPdClientState st = e.getValue();
                if (be.isRemoved() || be.getLevel() != level) { st.stop(); it.remove(); continue; }
                transitions(level, be, st, particles);
            }
        }
    }

    private static void transitions(ClientLevel level, BeamPdBlockEntity be, BeamPdClientState st, boolean particles) {
        int now = be.phase();
        int before = st.phase;
        Vec3 at = Vec3.atCenterOf(be.getBlockPos()).add(0, 1, 0);
        if (now != before) {
            boolean openNow = now == BeamPdTuning.P_OPENING, closeNow = now == BeamPdTuning.P_CLOSING;
            if (openNow) play(level, at, SoundEvents.IRON_TRAPDOOR_OPEN, 1.0f, 0.8f);
            if (closeNow) play(level, at, SoundEvents.IRON_TRAPDOOR_CLOSE, 1.0f, 0.8f);
            if (now == BeamPdTuning.P_LASING && before != BeamPdTuning.P_LASING) {
                st.start = new BeamPdSound(LanceRegistry.SND_FIRE_START.get(), VOL, PITCH, pt -> live(be) ? emitter(be, (float)pt) : null, false);
                Minecraft.getInstance().getSoundManager().play(st.start);
                st.loop = new BeamPdSound(LanceRegistry.SND_FIRE_LOOP.get(), VOL, PITCH, pt -> live(be) ? emitter(be, (float)pt) : null, true);
                Minecraft.getInstance().getSoundManager().playDelayed(st.loop, FIRE_START_TICKS);
            }
            if (before == BeamPdTuning.P_LASING && now != BeamPdTuning.P_LASING) {
                st.stop();
                play(level, at, LanceRegistry.SND_STOP.get(), VOL, PITCH);
            }
            st.phase = now;
        }
        int kills = be.clientKills();
        if (st.kills >= 0 && kills > st.kills) {
            Vec3 p = st.lastTo != null ? st.lastTo : at;
            play(level, p, LanceRegistry.SND_IMPACT.get(), VOL, PITCH);
            if (particles) {
                for (int i = 0; i < 6; i++) level.addParticle(i % 2 == 0 ? ParticleTypes.LAVA : ParticleTypes.END_ROD, p.x, p.y, p.z,
                        (i - 3) * 0.04, 0.08, (3 - i) * 0.04);
                level.addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 0, 0.05, 0);
            }
        }
        st.kills = kills;
        if (be.beamTo() != null) st.lastTo = be.beamTo();
        if (particles && now == BeamPdTuning.P_LASING && be.beamTo() != null && level.getGameTime() % 3 == 0) {
            Vec3 p = be.beamTo();
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 0, 0.02, 0);
        }
    }

    private static boolean live(BeamPdBlockEntity be) {
        return !be.isRemoved() && be.phase() == BeamPdTuning.P_LASING && TURRETS.containsKey(be);
    }

    private static void play(ClientLevel level, Vec3 p, SoundEvent ev, float vol, float pitch) {
        level.playLocalSound(p.x, p.y, p.z, ev, SoundSource.BLOCKS, vol, pitch, false);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || TURRETS.isEmpty()) return;
        if (ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        int drawn = 0;
        BeamColumnRenderer.beginAdditive();
        BufferBuilder buf = BeamColumnRenderer.begin();
        try {
            synchronized (TURRETS) {
                for (BeamPdBlockEntity be : TURRETS.keySet()) {
                    if (drawn >= MAX_BEAMS) break;
                    if (be.isRemoved() || be.getLevel() != mc.level || be.phase() != BeamPdTuning.P_LASING || be.beamTo() == null) continue;
                    Vec3 a = emitter(be, partial).subtract(cam);
                    Vec3 b = be.beamTo().subtract(cam);
                    Vec3 d = b.subtract(a);
                    double len = d.length();
                    if (len < 0.05) continue;
                    Vec3 dir = d.scale(1.0 / len);
                    Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                    up = up.subtract(dir.scale(up.dot(dir))).normalize();
                    float glow = BeamPdTurn.shown(be, partial)[3];
                    float flicker = 0.9f + 0.1f * (float) Math.sin((mc.level.getGameTime() + partial) * 1.9 + be.getBlockPos().hashCode());
                    float intensity = glow * flicker * (float) (0.45 + 0.55 * be.weather());
                    BeamColumnRenderer.column(buf, pose, a, b, up, 0.045, 0.12, 0.34, 0.0016, CORE, SHELL, intensity);
                    drawn++;
                }
            }
            BeamColumnRenderer.draw();
        } finally {
            BeamColumnRenderer.discard();
            BeamColumnRenderer.endAdditive();
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    private static void clear() {
        synchronized (TURRETS) {
            for (BeamPdClientState s : TURRETS.values()) s.stop();
            TURRETS.clear();
        }
    }
}
