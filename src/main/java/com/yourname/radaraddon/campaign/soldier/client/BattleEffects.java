package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.campaign.soldier.SoldierShout;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.SiegeFxPacket;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.ArrayList;
import java.util.Arrays;
import static com.yourname.radaraddon.network.SiegeFxPacket.*;

/** Local-only transient effects. Render frames interpolate, never advance time or add particles. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class BattleEffects {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldGlow("soldier-traces", 8192);
    private static final ArrayList<BattleEffect> LIVE = new ArrayList<>(64);
    private static final InfantryAudio INFANTRY = new InfantryAudio();
    private static final long[] accepted = new long[7];
    private static long machine, walls, streaks, frames, sounds;
    private static ClientLevel bound;
    private static int dustBudget;

    public static void accept(SiegeFxPacket p) {
        ClientLevel l = Minecraft.getInstance().level;
        if (l == null || p.type() == MORTAR || p.type() == DISTANT) return;
        if (l != bound) { reset(); bound = l; }
        if (p.type() == VOICE) {
            SoundEvent voice = switch (p.detail()) {
                case SoldierShout.VOICE_REPLY -> SoundEvents.PILLAGER_AMBIENT;
                case SoldierShout.VOICE_ALARM -> SoundEvents.VINDICATOR_CELEBRATE;
                case SoldierShout.VOICE_CHARGE -> SoundEvents.PILLAGER_CELEBRATE;
                default -> SoundEvents.VINDICATOR_AMBIENT;
            };
            boolean yell = p.detail() >= SoldierShout.VOICE_ALARM;
            sound(l, p.from(), voice, yell ? .87f : .51f, (yell ? 1.13f : .97f) + (p.seed() & 15) * .009f);
        } else if (p.type() == WHISTLE) {
            sounds += INFANTRY.whistle(p);
        } else if (p.type() == DUST) {
            impact(l, p);
        } else {
            if (LIVE.size() >= (p.type() == SHOT ? 54 : 64)) return;
            Vec3 eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            if (p.type() == SHOT && eye.distanceToSqr(p.from())<=96*96) {
                var hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clipWorldBlock(l, p.from(), p.to());
                if (hit != null && hit.isInside()) return;
                if (hit != null) p = BattleEffect.clip(p, hit.getLocation());
            }
            if (p.type()==SHOT) {
                FarFxDepth.request();
                if (INFANTRY.farShot(p)) sounds++;
            }
            BattleEffect e = new BattleEffect(p);
            LIVE.add(e);
            if (e.mg) machine++;
        }
        accepted[p.type()]++;
    }

    private static void sound(ClientLevel l, Vec3 p, SoundEvent s, float volume, float pitch) {
        l.playLocalSound(p.x, p.y, p.z, s, SoundSource.HOSTILE, volume, pitch, false);
        sounds++;
    }

    private static void reset() {
        LIVE.clear();
        INFANTRY.reset();
        bound = null;
        Arrays.fill(accepted, 0);
        machine = walls = streaks = frames = sounds = 0;
        dustBudget = 6;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == bound && bound != null) reset();
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END || bound == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != bound) { reset(); return; }
        if (mc.isPaused()) return;
        dustBudget = 6;
        for (int i = LIVE.size() - 1; i >= 0; --i) {
            BattleEffect e = LIVE.get(i);
            if (e.cue.type() == BED) bed(bound, e);
            else shot(bound, e);
            e.age++;
            if (e.expired()) LIVE.remove(i);
        }
        if (INFANTRY.endTick()) sounds++;
    }

    /** A short, low-level burst on one flank and a distant response on the opposite flank. */
    private static void bed(ClientLevel l, BattleEffect e) {
        SiegeFxPacket p = e.cue;
        if (e.age == 0 || e.age == 3 || (p.detail() == 1 && e.age == 5))
            sound(l, p.from(), MianbaosModernwarfareModSounds.MUSKET_FIRE.get(), .15f,
                    1.04f + e.age * .025f + (p.seed() & 3) * .04f);
        if (e.age == 10) {
            if ((p.seed() & 3) == 0)
                sound(l, p.to(), ModSounds.WARIUM_SMALLEXPLOSIONDISTANT.get(), .105f, .87f);
            else {
                // This mono recording already includes distant filtering. Preserve its bearing inside its 32 m radius.
                Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
                Vec3 ray = p.to().subtract(ear);
                Vec3 at = ray.lengthSqr() < 324 ? p.to() : ear.add(ray.normalize().scale(18));
                sound(l, at, MianbaosModernwarfareModSounds.HEAVY_MACHINE_GUN_FIRE_FAR.get(), .16f, .93f);
            }
        }
    }

    private static void shot(ClientLevel l, BattleEffect e) {
        SiegeFxPacket p = e.cue;
        if (e.age == 0 && !e.delegated && Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(p.from())<=96*96) {
            Vec3 a = p.from();
            l.addParticle(ParticleTypes.SMOKE, a.x, a.y, a.z, 0, .024, 0);
            if (e.mg) l.addParticle(ParticleTypes.SMALL_FLAME, a.x, a.y, a.z, 0, .012, 0);
        }
        if (e.age == e.duration && !e.delegated) impact(l, p);
    }

    private static void impact(ClientLevel l, SiegeFxPacket p) {
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(p.to())>96*96)return;
        if (INFANTRY.impact(l, p)) sounds++;
        if ((p.detail() & HIT) != 0) {
            Vec3 a = p.to();
            l.addParticle(ParticleTypes.CRIT, a.x, a.y, a.z, 0, .12, 0);
        }
        if ((p.detail() & WALL) == 0 || dustBudget <= 0) return;
        dustBudget--;
        walls++;
        Vec3 back = p.from().subtract(p.to()).normalize();
        Vec3 a = p.to().add(back.scale(.12));
        double size = (p.detail() & MG) == 0 ? 1 : 1.55;
        int count = size == 1 ? 2 : 4;
        for (int j = 0; j < count; j++) {
            double angle = (p.seed() & 31) * .21 + j * 2.4;
            double dx = .08 * back.x + Math.sin(angle) * .07, dz = .08 * back.z + Math.cos(angle) * .07;
            l.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()),
                    a.x, a.y, a.z, dx, .04 + .035 * j, dz);
        }
        l.addParticle(ParticleTypes.CRIT, a.x, a.y, a.z, back.x * .3, .19, back.z * .3);
        puff(a, .08, .56f, (float)size, 14);
    }

    private static void puff(Vec3 a, double rise, float gray, float scale, int life) {
        // The ordinary distance limit on vanilla smoke would hide every perimeter strike.
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (a.distanceToSqr(eye) > 165 * 165) return;
        var smoke = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.LARGE_SMOKE,
                a.x, a.y, a.z, 0, rise, 0);
        if (smoke != null) {
            smoke.setColor(gray, gray * .89f, gray * .79f);
            smoke.setLifetime(life);
            smoke.scale(scale);
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent ev) {
        if (ev.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || LIVE.isEmpty()
                || Minecraft.getInstance().level != bound || ParticleWaterDepth.skipFrame() || !MESH.tryEnter()) return;
        Vec3 eye = ev.getCamera().getPosition();
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            FarFxDepth.request();
            if(FarFxDepth.shadersReady())FarFxDepth.shader(false,0);
            else RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            int drawn = 0;
            for (BattleEffect e : LIVE) {
                if (e.cue.type() == BED || e.expired() || e.span < .1) continue;
                double t = e.progress(ev.getPartialTick());
                if (t <= 0 || t >= 1) continue;
                float fade = (float)Math.min(1, (1 - t) * 5);
                line(buf, ev.getPoseStack().last().pose(), eye, e.tail(t), e.point(t), fade, e.mg ? .91f : .78f);
                drawn++;
            }
            if (drawn != 0) {
                MESH.drawIfBuilding();
                frames++;
                streaks += drawn;
            } else MESH.discardQuiet();
        } catch (RuntimeException badFrame) {
            MESH.discardQuiet();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            MESH.exit();
        }
    }

    private static void line(BufferBuilder b, org.joml.Matrix4f view, Vec3 eye, Vec3 a, Vec3 z, float fade, float green) {
        b.vertex(view, (float)(a.x - eye.x), (float)(a.y - eye.y), (float)(a.z - eye.z)).color(1f, .36f, .10f, .21f * fade).endVertex();
        b.vertex(view, (float)(z.x - eye.x), (float)(z.y - eye.y), (float)(z.z - eye.z)).color(1f, green, .54f, .98f * fade).endVertex();
    }

    public static String sample() {
        return "shot=" + accepted[SHOT] + " mg=" + machine + " wall=" + walls + " whistle=" + accepted[WHISTLE] + " bed=" + accepted[BED]
                + " voice=" + accepted[VOICE] + " frames=" + frames
                + " streaks=" + streaks + " sounds=" + sounds + " live=" + LIVE.size() + INFANTRY.sample();
    }
}
