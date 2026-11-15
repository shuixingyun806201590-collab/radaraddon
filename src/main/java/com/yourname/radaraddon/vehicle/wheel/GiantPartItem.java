package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nullable;
import java.util.List;

/**
 * GT-1 R2 巨型部件物品（用户 11-14「超级难放」）：点在已有巨型部件上 → 接着它摆（{@link GiantPlacement}：对齐 4 格宽、同朝向、标准高度、
 * 悬挂直接压到负重轮上）；别处以准星为中心往前铺开。GT-1 R3：放置位置 = 预览框（同一份计算，按船坐标定朝向）。手里拿着时客户端画占格预览框（{@code client.GiantPlacePreview}：绿 = 放得下、红 = 有东西挡着）。
 * 注册 ID 不变（原来就是这四个方块物品）。顶层类。
 */
public class GiantPartItem extends BlockItem {
	private final GiantKind kind;

	public GiantPartItem(Block block, GiantKind kind, Properties props) {
		super(block, props);
		this.kind = kind;
	}

	@Override
	public InteractionResult place(BlockPlaceContext ctx) {
		GiantPlacement plan = GiantPlacement.plan(ctx, kind);
		if (!plan.fits) {
			// 预览框红 = 这里也放不下：提示后直接不放（不让原版 / VS 换个朝向或位置重算，放到框外去）
			if (!ctx.getLevel().isClientSide && ctx.getPlayer() != null) {
				ctx.getPlayer().displayClientMessage(Component.translatable("radaraddon.track.giant.no_room", kind.along, kind.up, GiantKind.WIDTH), true);
			}
			return InteractionResult.FAIL;
		}
		// GT-1 R3：一律按算好的根格 / 朝向放（预览框 = 实际位置）
		return super.place(new GiantPlaceContext(ctx, plan));
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
		super.appendHoverText(stack, level, tooltip, flag);
		tooltip.add(Component.translatable("radaraddon.track.giant.size", kind.along, kind.up, GiantKind.WIDTH).withStyle(ChatFormatting.GRAY));
		tooltip.add(Component.translatable("radaraddon.track.giant.place_hint").withStyle(ChatFormatting.DARK_GRAY));
	}
}
