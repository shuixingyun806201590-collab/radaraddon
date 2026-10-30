package com.yourname.radaraddon.console;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

/**
 * 操作台说明书 {@code console_manual}（PL-008 D6，TK-007 §4.4）：右键核心（或本台面板）打开说明书界面，
 * 三个入口"摆放模板 / 只接线 / 修复"发包 1；右键空气只看说明（按钮灰掉）。第一期只限创造模式（服务端判），无配方。
 * 打开界面纯客户端，不需要菜单。
 */
public final class ConsoleManualItem extends Item {

    public ConsoleManualItem() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockPos core = null;
        if (ConsoleWorld.core(level, pos) != null) {
            core = pos;
        } else {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, pos);
            if (panel != null) core = panel.corePos();
        }
        if (core == null) return InteractionResult.PASS;
        if (level.isClientSide) open(core);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) open(null);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    private static void open(@Nullable BlockPos core) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                com.yourname.radaraddon.client.console.ConsoleClientHooks.openManual(core));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> out, TooltipFlag flag) {
        out.add(Component.translatable("console.radaraddon.manual_hint"));
        out.add(Component.translatable("console.radaraddon.creative_only"));
    }
}
