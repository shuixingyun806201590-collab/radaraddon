package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 扳手左键：沿朝向在格内前后微调屏位。独立顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class SensorDisplayWrenchEvents {

    private SensorDisplayWrenchEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        Player player = event.getEntity();
        if (!SensorDisplayWrench.held(player)) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SensorDisplayBlock)) return;

        event.setCanceled(true);
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        if (level.isClientSide) return;

        int cur = SensorDisplayBlock.insetOf(state);
        int next = player.isShiftKeyDown()
                ? (cur + SensorDisplayBlock.INSET_MAX) % (SensorDisplayBlock.INSET_MAX + 1)
                : (cur + 1) % (SensorDisplayBlock.INSET_MAX + 1);
        if (next == cur) return;
        level.setBlock(pos, state.setValue(SensorDisplayBlock.INSET, next), 3);
        int px = next * SensorDisplayBlock.INSET_STEP;
        player.displayClientMessage(Component.literal(
                "§a屏位 §f" + px + "§7/14 px §8" + (next == 0 ? "靠前" : (next == SensorDisplayBlock.INSET_MAX ? "靠后" : "中间"))),
                true);
    }
}
