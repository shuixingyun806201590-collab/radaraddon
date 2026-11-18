package com.yourname.radaraddon.para.client;

import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.para.ParaCarrierEntity;
import com.yourname.radaraddon.para.ParatrooperEntity;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/**
 * User 11-18 (PA-3 revision 3): paratroopers in a flying plane blinked out for ~3 ticks every ~10.
 * <p>
 * Root cause (container probe 11-18, {@code pa3-flicker-probe.txt}): vanilla {@code LevelRenderer.renderLevel} draws an entity only
 * if the world render section at its block position is compiled ({@code isChunkCompiled}). A trooper on a cabin carrier / troop
 * seat sits at a world point (VS keeps riders of shipyard entities there on the client) that moves with the plane. Vanilla only
 * compiles sections inside the camera's frustum; looking aft in a plane flying forward, the sections the plane flies into were
 * behind the camera and were never compiled, so each time a rider crosses into the next section (every 16 / speed ticks, 30 m/s:
 * ~10) he is skipped until that empty sky section gets compiled (~3 ticks under llvmpipe): 396 of 947 in-view frames, and in all
 * 396 the section was uncompiled and the dispatcher said "render".
 * <p>
 * The same hit a jumper in his first ticks out of the door (29 frames after the cabin fix): he is in the plane's slipstream,
 * in the same never-compiled sky sections.
 * <p>
 * Fix: a trooper riding a carrier / troop seat, or in the air (not on the ground, not in water: out of the door, under a canopy),
 * that the dispatcher wants drawn (frustum, his renderer's own hide rules) but vanilla skipped this frame because his section is
 * uncompiled is drawn here, right after the entity pass, with the same transform vanilla uses, into this class's own buffers. Nothing is drawn twice: a trooper
 * vanilla drew (RenderLivingEvent.Post seen) is left alone; one skipped for any other reason too. On the ground an uncompiled
 * section means the terrain is not drawn either - left to vanilla. Client only, top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ParatrooperShipDraw {
    private ParatrooperShipDraw() {}

    /** Entity ids of paratroopers drawn this frame (render thread). */
    private static final Set<Integer> DRAWN = new HashSet<>();
    private static int extra;
    /**
     * Code review 8.5 N1 (AGENTS.md: world rendering uses its own buffers): vanilla's shared bufferSource holds batches it has
     * not flushed yet at AFTER_ENTITIES (block entities, translucent); ending it here would flush them early, out of order.
     */
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(16384));

    /** Frames' extra draws since start (probe / log). */
    public static int extraDraws() {
        return extra;
    }

    @SubscribeEvent
    public static void drawn(RenderLivingEvent.Post<?, ?> e) {
        if (e.getEntity() instanceof ParatrooperEntity) DRAWN.add(e.getEntity().getId());
    }

    /** A trooper this fix may draw: riding a cabin carrier or a troop seat (both in the shipyard), or in the air. */
    static boolean mayDraw(Entity en) {
        if (!(en instanceof ParatrooperEntity)) return false;
        if (en.getVehicle() instanceof ParaCarrierEntity || en.getVehicle() instanceof CrewSeatEntity) return true;
        return !en.onGround() && !en.isInWater();
    }

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            DRAWN.clear();
            return;
        }
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            DRAWN.clear();
            return;
        }
        EntityRenderDispatcher d = mc.getEntityRenderDispatcher();
        Vec3 cam = e.getCamera().getPosition();
        float pt = e.getPartialTick();
        boolean any = false;
        for (Entity en : mc.level.entitiesForRendering()) {
            if (!mayDraw(en) || DRAWN.contains(en.getId())) continue;
            if (!d.shouldRender(en, e.getFrustum(), cam.x, cam.y, cam.z)) continue;
            if (mc.levelRenderer.isChunkCompiled(en.blockPosition())) continue;   // skipped for another reason: leave it
            any = true;
            double x = Mth.lerp(pt, en.xOld, en.getX()), y = Mth.lerp(pt, en.yOld, en.getY()), z = Mth.lerp(pt, en.zOld, en.getZ());
            float yaw = Mth.lerp(pt, en.yRotO, en.getYRot());
            d.render(en, x - cam.x, y - cam.y, z - cam.z, yaw, pt, e.getPoseStack(), BUFFERS, d.getPackedLightCoords(en, pt));
            extra++;
        }
        if (any) BUFFERS.endBatch();                                            // ours only
        DRAWN.clear();
    }
}
