package com.yourname.radaraddon.limb.art;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.render.ContraptionRenderDispatcher;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * LIMB-14 (user 11-19 「vs实体的模型渲染消失了 但是碰撞箱还在」「有时候能触发」), client: vanilla calls an entity's renderer only
 * when the render section at its block is built, and a client never builds a ship chunk holding no ship blocks (RIG-S1).
 * Create 0.5.1.j can also register structures during ContraptionRenderingWorld.tick. In either route
 * the owning limb has to pose the same live instance before it can render. A skipped entity render can leave its
 * blocks invisible, its outline and collision there. And a leg's first part draws every hinge and the claw
 * (LimbHingeRender / LimbClawRender): when its renderer is not called, all of them vanish. After the entities each frame:
 * <ul>
 *   <li>a part whose renderer never ran gets its render info made once (renderFromEntity on a fresh info draws nothing:
 *       its matrices are not ready) - from then on Create draws it every frame by itself;</li>
 *   <li>a leg's first part whose renderer did not run this frame: its hinges and claw drawn here, in the pose vanilla would
 *       have used (the part's ship's render transform; light where it is in the world).</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class LimbPartRender {
	/** Structures whose renderer ran at least once (their render info exists). */
	private static final Map<Contraption, Boolean> SEEN = new WeakHashMap<>();
	/** The frame each part's renderer last ran in (entity id). */
	private static final Int2LongOpenHashMap RAN = new Int2LongOpenHashMap();
	private static long frame;

	private LimbPartRender() {}

	/** From CranePartRenderer#render: this part's renderer ran this frame. */
	public static void rendered(CranePartEntity part) {
		if (part.getContraption() != null) {
			SEEN.put(part.getContraption(), Boolean.TRUE);
		}
		RAN.put(part.getId(), frame);
	}

	/** Tests: part {@code id}'s own renderer has run at least once (in the last 1024 frames). */
	public static boolean rendererRan(int id) {
		return RAN.containsKey(id);
	}

    @SubscribeEvent
    public static void removed(net.minecraftforge.event.entity.EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ClientLevel level) || !(event.getEntity() instanceof CranePartEntity part)) return;
        Contraption c = part.getContraption();
        if (c != null) SEEN.remove(c);
        // Create indexes render infos by numeric entity id, not UUID. A late unload
        // must never invalidate a replacement already occupying the same id.
        Entity live = level.getEntity(part.getId());
        if (live != null && live != part) return;
        RAN.remove(part.getId());
        // The dispatcher can rebuild its info from the collision list before that list's
        // next sweep. Clear only our exact weak reference, never mutate the iterated map.
        var tracked = com.simibubi.create.content.contraptions.ContraptionHandler.loadedContraptions
                .get(level).get(part.getId());
        if (tracked != null && tracked.get() == part) tracked.clear();
        if (c != null && c.entity == part && level == Minecraft.getInstance().level)
            ContraptionRenderDispatcher.invalidate(c);
    }

    @SubscribeEvent
    public static void unload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            RAN.clear();
            SEEN.clear();
        }
    }

	@SubscribeEvent
	public static void onStage(RenderLevelStageEvent e) {
		if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
			frame++;
			if ((frame & 1023L) == 0L) {
				RAN.values().removeIf((long f) -> frame - f > 1024L);
			}
			return;
		}
		if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		float pt = e.getPartialTick();
		Vec3 cam = e.getCamera().getPosition();
		boolean drew = false;
		for (Entity en : level.entitiesForRendering()) {
			if (!(en instanceof CranePartEntity part) || part.getContraption() == null || !part.isAlive()) {
				continue;
			}
			Contraption c = part.getContraption();
            if (!part.renderablePart()) {
                // Flywheel caches the structure beyond its entity renderer's last frame.
                if (SEEN.remove(c)!=null && c.entity==part) ContraptionRenderDispatcher.invalidate(c);
                RAN.remove(part.getId());
                continue;
            }
			if (!SEEN.containsKey(c)) {
				SEEN.put(c, Boolean.TRUE);
				try {
					ContraptionRenderDispatcher.renderFromEntity(part, c, buffers);   // makes its render info (draws nothing yet)
				} catch (RuntimeException ex) {
					com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[LIMB-14] could not make the render info of part {}", part.getId(), ex);
				}
			}
			long ran = RAN.getOrDefault(part.getId(), Long.MIN_VALUE);
			if (ran == frame) {
				continue;
			}
			LimbBaseBlockEntity be = LimbHingeRender.base(part);
			if (be == null) {
				continue;
			}
			List<CranePartEntity> parts = be.boundParts();
			if (parts.isEmpty() || parts.get(0) != part) {
				continue;
			}
			drew |= drawFor(level, part, pt, cam, e.getPoseStack(), buffers);
		}
		if (drew) {
			buffers.endBatch(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
		}
	}

	/** A leg's hinges and claw, as its first part's renderer would have drawn them. */
	private static boolean drawFor(ClientLevel level, CranePartEntity part, float pt, Vec3 cam, PoseStack ms, MultiBufferSource buffers) {
		Vec3 origin = new Vec3(Mth.lerp(pt, part.xo, part.getX()), Mth.lerp(pt, part.yo, part.getY()), Mth.lerp(pt, part.zo, part.getZ()));
		Object ship = VsPhysics.shipAt(level,part.owner());
		Vec3 world = ship == null ? origin : VsPhysics.pointToWorld(ship, origin, true);
		if (world == null) {
			return false;
		}
		ms.pushPose();
		try {
			ms.translate(world.x - cam.x, world.y - cam.y, world.z - cam.z);
			if (ship != null) {
				Vec3 ex = VsPhysics.directionToWorld(ship, new Vec3(1, 0, 0), true);
				Vec3 ey = VsPhysics.directionToWorld(ship, new Vec3(0, 1, 0), true);
				Vec3 ez = VsPhysics.directionToWorld(ship, new Vec3(0, 0, 1), true);
				if (ex == null || ey == null || ez == null) {
					return false;
				}
				Matrix3f r = new Matrix3f((float) ex.x, (float) ex.y, (float) ex.z, (float) ey.x, (float) ey.y, (float) ey.z,
						(float) ez.x, (float) ez.y, (float) ez.z);
				ms.last().pose().mul(new Matrix4f().set(r));
				ms.last().normal().mul(r);
			}
			int light = LevelRenderer.getLightColor(level, BlockPos.containing(world));
			LimbHingeRender.render(part, pt, ms, buffers, light);
			LimbClawRender.render(part, pt, ms, buffers, light);
			return true;
		} finally {
			ms.popPose();
		}
	}
}
