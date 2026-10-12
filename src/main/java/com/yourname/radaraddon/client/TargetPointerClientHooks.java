package com.yourname.radaraddon.client;

import com.yourname.radaraddon.block.TargetPointerOps;
import com.yourname.radaraddon.client.screen.TargetPointerScreen;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** 目标指示方块开屏。独立顶层类。 */
@OnlyIn(Dist.CLIENT)
public final class TargetPointerClientHooks {

	private TargetPointerClientHooks() {}

	public static void open(BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof TargetPointerScreen) {
			return;
		}
		int iff = 0;
		int pri = 1;
		boolean lase = false;
		if (mc.level != null && pos != null) {
			BlockEntity be = ExistingBlockEntities.get(mc.level, pos);
			if (be != null) {
				iff = TargetPointerOps.iff(be);
				pri = TargetPointerOps.pri(be);
				lase = TargetPointerOps.isOn(be);
			}
		}
		mc.setScreen(new TargetPointerScreen(pos == null ? BlockPos.ZERO : pos, 0, iff, pri, lase));
	}

	public static void openMounted(Integer entityId) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof TargetPointerScreen) {
			return;
		}
		int id = entityId == null ? 0 : entityId;
		int iff = 0;
		int pri = 1;
		boolean lase = false;
		if (mc.level != null && id != 0) {
			Entity e = mc.level.getEntity(id);
			if (e instanceof PitchOrientedContraptionEntity poce) {
				BlockEntity be = TargetPointerOps.mountedBe(poce.getContraption());
				if (be != null) {
					iff = TargetPointerOps.iff(be);
					pri = TargetPointerOps.pri(be);
					lase = TargetPointerOps.isOn(be);
				}
			}
		}
		mc.setScreen(new TargetPointerScreen(BlockPos.ZERO, id, iff, pri, lase));
	}
}
