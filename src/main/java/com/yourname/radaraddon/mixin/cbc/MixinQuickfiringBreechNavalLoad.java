package com.yourname.radaraddon.mixin.cbc;

import com.simibubi.create.content.contraptions.Contraption;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlock;

/**
 * 旧存档若已把速射闩焊在巨炮上，组装件上手塞弹药仍走速射闩。巨炮只许螺纹炮闩装填。
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）。
 */
@Mixin(value = QuickfiringBreechBlock.class, remap = false)
public abstract class MixinQuickfiringBreechNavalLoad {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$naval;

	@Inject(method = "onInteractWhileAssembled", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$noQfLoad(
			Player player,
			BlockPos localPos,
			Direction side,
			InteractionHand interactionHand,
			Level level,
			Contraption contraption,
			BlockEntity be,
			StructureTemplate.StructureBlockInfo info,
			PitchOrientedContraptionEntity entity,
			CallbackInfoReturnable<Boolean> cir
	) {
		try {
			if (!(contraption instanceof MountedBigCannonContraption cannon)) {
				return;
			}
			radar$resolve();
			if (radar$naval != null && Boolean.TRUE.equals(radar$naval.invoke(null, cannon))) {
				cir.setReturnValue(false);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) {
			return;
		}
		radar$resolved = true;
		try {
			radar$naval = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCannonIds", true, radar$cl())
					.getMethod("isNavalContraption", MountedBigCannonContraption.class);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static ClassLoader radar$cl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return MixinQuickfiringBreechNavalLoad.class.getClassLoader();
	}
}
