package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.SearchRadarBlock;
import com.yourname.radaraddon.block.SensorDisplayBlock;
import com.yourname.radaraddon.block.SonarBlock;
import com.yourname.radaraddon.block.TrackingRadarBlock;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class SensorDisplayClientEvents {

    private SensorDisplayClientEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide()) return;
        if (event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (event.getEntity().isShiftKeyDown()) return;

        SensorDisplayClientInteract.onRightClickDisplay(event);
        if (event.isCanceled()) return;

        if (SensorDisplayBlock.pendingBindClient == null) return;
        if (System.currentTimeMillis() > SensorDisplayBlock.pendingBindUntilMs) {
            SensorDisplayBlock.pendingBindClient = null;
            return;
        }

        BlockPos pos = event.getPos();
        Block clicked = ExistingBlockEntities.blockState(event.getLevel(), pos).getBlock();
        if (clicked instanceof SensorDisplayBlock) return;

        if (!(clicked instanceof SearchRadarBlock || clicked instanceof SonarBlock
                || clicked instanceof TrackingRadarBlock || clicked instanceof AirborneRadarBlock
                || clicked instanceof com.yourname.radaraddon.block.PeriscopeBlock)) {
            return;
        }
        BlockPos display = SensorDisplayBlock.pendingBindClient;
        if (display != null && ExistingBlockEntities.blockState(event.getLevel(), display).getBlock()
                instanceof com.yourname.radaraddon.block.HudDisplayBlock
                && !(clicked instanceof AirborneRadarBlock)) {
            event.getEntity().displayClientMessage(Component.literal("§cHUD 屏只能绑定机载雷达"), true);
            event.setCanceled(true);
            return;
        }

        if (SensorDisplayBlock.tryClientBindToSensor(pos)) {
            event.getEntity().displayClientMessage(Component.literal("§a正在绑定墙屏…"), true);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        SensorDisplayClientInteract.onScroll(event);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        SensorDisplayClientInteract.tickPeriWallDrag();
        ThreatDesktop.tickDrag();
        ThreatDesktop.tickShare();
        if ((Minecraft.getInstance().level != null)
                && (Minecraft.getInstance().level.getGameTime() % 40L) == 0L) {
            ThreatDesktop.tickCleanup();
        }
        while (KeyBindings.PPI_REPLAY.consumeClick()) {
            var looking = SensorDisplayHitUtil.resolveMasterLooking(Minecraft.getInstance());
            if (looking != null
                    && !com.yourname.radaraddon.block.SensorDisplayBlock.isHudGlass(looking.getBlockState())) {
                SensorDisplayClientInteract.toggleReplay();
            }
        }
    }
}
