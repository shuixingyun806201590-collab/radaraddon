package com.yourname.radaraddon.mixin.taov;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockItem;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;

/**
 * 视线火控方块物品也能点转台（ICannonAccess），不硬引用 radaraddon 类。
 * TAOV jar 是 SRG，{@code useOn} 字节码为 {@code m_6225_}。
 */
@Mixin(value = CannonControllerBlockItem.class, remap = false)
public abstract class MixinCannonControllerBlockItemLink {

	@Inject(method = "m_6225_", at = @At("HEAD"), cancellable = true, remap = false)
	private void radar$linkTel(UseOnContext ctx, CallbackInfoReturnable<InteractionResult> cir) {
		Level world = ctx.getLevel();
		BlockPos pos = radar$bindPos(world, ctx.getClickedPos());
		if (world.getBlockState(pos).getBlock() instanceof CannonMountBlock) {
			return;
		}
		BlockEntity be = world.getBlockEntity(pos);
		if (!(be instanceof ICannonAccess)) {
			return;
		}
		if (world.isClientSide()) {
			cir.setReturnValue(InteractionResult.SUCCESS);
			return;
		}
		Player player = ctx.getPlayer();
		ListTag selected = ctx.getItemInHand().getOrCreateTag().getList("SelectedPositions", 10);
		if (selected.size() >= 20) {
			cir.setReturnValue(InteractionResult.PASS);
			return;
		}
		selected.add(selected.size(), SerializeUtils.BLOCK_POS.serialize(pos));
		ctx.getItemInHand().getOrCreateTag().put("SelectedPositions", selected);
		if (player != null) {
			player.displayClientMessage(Component.literal("link with: " + pos.toShortString()), true);
		}
		cir.setReturnValue(InteractionResult.SUCCESS);
	}

	private static BlockPos radar$bindPos(Level world, BlockPos pos) {
		try {
			ClassLoader cl = radar$cl();
			Class<?> ops = Class.forName("com.yourname.radaraddon.ordnance.OrdinanceTelNestOps", true, cl);
			Object v = ops.getMethod("bindPos", Level.class, BlockPos.class).invoke(null, world, pos);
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
