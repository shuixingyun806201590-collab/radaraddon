package com.yourname.radaraddon.bread.item;

import com.yourname.radaraddon.radionet.RadioNetOps;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 对讲机：长按 RMB 开轮盘；潜行+右键开电台界面。附近 10 格要有战术电台，或背着背负电台。
 */
public class FiresupportcallermortarItem extends Item {
	public FiresupportcallermortarItem() {
		super(new Item.Properties().stacksTo(1).rarity(Rarity.COMMON));
	}

	@Override
	public int getUseDuration(ItemStack stack) {
		return 72000;
	}

	@Override
	public UseAnim getUseAnimation(ItemStack stack) {
		return UseAnim.NONE;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player.isShiftKeyDown()) {
			// BP-1：潜行+右键 = 打开电台界面（背着电台就是背负电台，否则附近的电台）；不开轮盘、不快标。
			if (!level.isClientSide && player instanceof ServerPlayer sp) {
				if (RadioNetOps.openCabinMap(sp)) return InteractionResultHolder.success(stack);
				RadioStationSnap near = RadioNetOps.findNear(sp);
				if (near == null) {
					sp.displayClientMessage(Component.literal("§c附近 10 格需要电台或机载火控，或背上背负电台"), true);
					return InteractionResultHolder.fail(stack);
				}
				RadioNetOps.openGui(sp, near.pos);
			}
			return InteractionResultHolder.success(stack);
		}
		if (!level.isClientSide && player instanceof ServerPlayer sp) {
			RadioStationSnap near = RadioNetOps.findNear(sp);
			if (near == null) {
				sp.displayClientMessage(Component.literal("§c附近 10 格需要电台或机载火控，或背上背负电台"), true);
				return InteractionResultHolder.fail(stack);
			}
			RadioNetOps.sendSync(sp, near.pos);
			if (near.iff <= 0) {
				sp.displayClientMessage(Component.literal("§e先设置 IFF：潜行+右键对讲机打开电台"), true);
			}
		}
		player.startUsingItem(hand);
		return InteractionResultHolder.consume(stack);
	}

	@Override
	public void appendHoverText(ItemStack itemstack, Level level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(itemstack, level, list, flag);
		list.add(Component.translatable("item.radaraddon.firesupportcallermortar.description_0"));
		list.add(Component.translatable("item.radaraddon.firesupportcallermortar.description_1"));
		list.add(Component.translatable("item.radaraddon.firesupportcallermortar.description_2"));
	}
}
