package com.yourname.radaraddon.industry;

import java.util.List;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.api.distmarker.Dist;

final class SurveyItem extends Item {
    SurveyItem() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack=player.getItemInHand(hand);
        if(!Industry.ENABLED) return InteractionResultHolder.pass(stack);
        if(!Industry.valid(level)) {
            Industry.hint(player,"勘探仪仅支持主世界");
            return InteractionResultHolder.fail(stack);
        }
        if(player.isShiftKeyDown()) {
            if(level.isClientSide) DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->
                    com.yourname.radaraddon.campaign.client.MineralScreen.open());
        } else if(player instanceof ServerPlayer p) Industry.scan(p,p.blockPosition(),false);
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack,Level level,List<Component> lines,TooltipFlag flag) {
        if(!Industry.ENABLED) return;
        lines.add(Component.literal("§a对空扫描  /  潜行对空打开资源地图"));
        lines.add(Component.literal("§7右键矿场天然地表采集  ·  /mineral 查看指南"));
    }
}
