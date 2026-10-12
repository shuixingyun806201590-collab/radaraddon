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
 * 对讲机：长按 RMB 开轮盘。附近 10 格要有战术电台。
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
		if (!level.isClientSide && player instanceof ServerPlayer sp) {
			RadioStationSnap near = RadioNetOps.findNear(sp);
			if (near == null) {
				sp.displayClientMessage(Component.literal("§c附近 10 格需要电台或机载火控"), true);
				return InteractionResultHolder.fail(stack);
			}
			RadioNetOps.sendSync(sp, near.pos);
			if (near.iff <= 0) {
				sp.displayClientMessage(Component.literal("§e先打开电台/火控设置 IFF"), true);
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
	}
}
