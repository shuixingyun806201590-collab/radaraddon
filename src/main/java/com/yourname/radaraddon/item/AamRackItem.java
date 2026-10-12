package com.yourname.radaraddon.item;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 空空挂架方块物品：手持右键开冷发射设置（点火延迟 / 抛射角），放置时写入方块实体。
 */
public class AamRackItem extends BlockItem {

    public AamRackItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            boolean rocket = com.yourname.radaraddon.bread.cannon.RocketpodOps.isFamily(getBlock());
            SafeClientDispatch.run("com.yourname.radaraddon.client.ItemClientHooks",
                    rocket ? "openRocketRackConfig" : "openAamRackConfig", InteractionHand.class, hand);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player,
                                                 ItemStack stack, BlockState state) {
        boolean ok = super.updateCustomBlockEntityTag(pos, level, player, stack, state);
        if (!level.isClientSide()) {
            AamRackSettings.Data data = com.yourname.radaraddon.bread.cannon.RocketpodOps.isFamily(getBlock())
                    ? AamRackSettings.readRocket(stack)
                    : AamRackSettings.read(stack);
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null) {
                AamRackSettings.writeToBlock(be, data);
            }
            com.yourname.radaraddon.aam.RackTune.write(level, pos, data);
            com.yourname.radaraddon.aam.AamRackSettings.writeCall(level, pos,
                    com.yourname.radaraddon.aam.AamRackSettings.readCall(stack));
        }
        return ok;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        boolean rocket = com.yourname.radaraddon.bread.cannon.RocketpodOps.isFamily(getBlock());
        AamRackSettings.Data d = rocket ? AamRackSettings.readRocket(stack) : AamRackSettings.read(stack);
        if (rocket) {
            tip.add(Component.literal("§7右键：引信安全时间（松开右键保存）"));
            tip.add(Component.literal("§8放置后空手右键挂架也可调"));
            tip.add(Component.literal(String.format("§8安全时间 %.2fs · 抛射角 %.0f°",
                    d.fuseTicks() / 20.0, d.pitchDeg())));
        } else {
            tip.add(Component.literal("§7右键：冷发射设置（松开右键保存）"));
            tip.add(Component.literal("§8放置后空手右键挂架也可调"));
            tip.add(Component.literal(String.format("§8点火延迟 %.2fs · 抛射角 %.0f°",
                    d.igniteTicks() / 20.0, d.pitchDeg())));
            if (com.yourname.radaraddon.aam.RackTune.isIrCloseBlock(getBlock().defaultBlockState())) {
                tip.add(Component.literal(String.format("§8缩圈 %.1fs 后 → 全视场 %.0f°",
                        d.uncageTicks() / 20.0, d.finalFovDeg())));
            }
        }
    }
}
