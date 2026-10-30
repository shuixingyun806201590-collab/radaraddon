package com.yourname.radaraddon.console;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 剪线钳 {@code console_cutter}（TK-007 §3.4）：右键端口 → 删该端口全部线；右键线缆中段（射线与线缆胶囊相交，半径 0.1 格）→ 删该线。
 * 服务端自己做射线求交，不需要 C2S 包。
 */
public final class ConsoleCutterItem extends Item {

    public ConsoleCutterItem() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        BlockPos pos = ctx.getClickedPos();
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        return ConsoleCables.cut(sl, sp, pos, ctx.getClickedFace(), ctx.getClickLocation())
                ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    /** 右键空气：按视线剪 6 格内挂在空中的线（以玩家脚下方块为中心找操作台）。 */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            if (ConsoleCables.cutRay(sl, sp, player.blockPosition(), null)) return InteractionResultHolder.consume(stack);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> out, TooltipFlag flag) {
        out.add(Component.translatable("console.radaraddon.cutter_hint"));
    }
}
