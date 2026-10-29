package com.yourname.radaraddon.console;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 席位服务端事件（FORGE 总线）。下席（Shift / 死亡 / 旁观 / 椅子或核心没了）统一走 {@link EntityMountEvent}
 * 发包 6 让客户端恢复视角；断线在 {@code PlayerList.save} 之前（Forge 47.2.0 {@code PlayerList.remove} 第一句
 * 就是 firePlayerLoggedOut）先下车，玩家存档里不留 RootVehicle。无静态状态。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ConsoleSeatEvents {

    private ConsoleSeatEvents() {}

    @SubscribeEvent
    public static void onMount(EntityMountEvent e) {
        if (e.getLevel().isClientSide() || e.isMounting()) return;
        if (e.getEntityMounting() instanceof ServerPlayer p && e.getEntityBeingMounted() instanceof ConsoleSeatEntity seat) {
            ConsoleSeats.dismounted(p, seat);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.getVehicle() instanceof ConsoleSeatEntity) p.stopRiding();
    }
}
