package com.yourname.radaraddon.mixin.taov;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.items.binder_tool.BinderToolItem;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

import java.util.List;

/**
 * 绑定器点转台，等同炮座。不硬引用 radaraddon 类。
 */
@Mixin(value = BinderToolItem.class, remap = false)
public abstract class MixinBinderToolTelLink {

	@Inject(method = "onItemUseFirst", at = @At("HEAD"), cancellable = true, remap = false)
	private void radar$bindTel(ItemStack stack, UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
		Level level = context.getLevel();
		BlockPos pos = radar$bindPos(level, context.getClickedPos());
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof ICannonAccess) || be instanceof CannonMountBlockEntity) {
			return;
		}
		List<BlockPos> mounts = BinderToolItem.getCannonMounts(stack);
		if (!mounts.contains(pos)) {
			mounts.add(pos);
		} else {
			mounts.remove(pos);
		}
		ListTag listTag = new ListTag();
		for (BlockPos p : mounts) {
			listTag.add(SerializeUtils.BLOCK_POS.serialize(p));
		}
		stack.getOrCreateTag().put("CannonMountPos", listTag);
		cir.setReturnValue(InteractionResult.CONSUME);
	}

	private static BlockPos radar$bindPos(Level level, BlockPos pos) {
		try {
			ClassLoader cl = radar$cl();
			Class<?> ops = Class.forName("com.yourname.radaraddon.ordnance.OrdinanceTelNestOps", true, cl);
			Object v = ops.getMethod("bindPos", Level.class, BlockPos.class).invoke(null, level, pos);
			if (v instanceof BlockPos bp) {
				return bp;
			}
		} catch (Throwable ignored) {
		}
		return pos;
	}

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
		return Thread.currentThread().getContextClassLoader();
	}
}
