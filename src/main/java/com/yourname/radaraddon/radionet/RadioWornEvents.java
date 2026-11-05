package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 背负电台站点的节拍、换装、右键背上电台与清理（BP-1）。只调 {@link RadioWornStation}，顶层类。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadioWornEvents {

    private RadioWornEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
        if (event.getServer().getTickCount() % RadioWornStation.REFRESH_TICKS != 0) return;
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
            if (RadioWornStation.live(p.getUUID()) || RadioWornStation.worn(p) != null) RadioWornStation.tick(p);
        }
    }

    /** 穿上 / 摘下立刻生效，不等下一秒。 */
    @SubscribeEvent
    public static void onEquip(LivingEquipmentChangeEvent event) {
        if (event.getSlot() != EquipmentSlot.CHEST || !(event.getEntity() instanceof ServerPlayer p)) return;
        RadioWornStation.tick(p);
    }

    /**
     * 右键别人背上的电台（点在他身体后半边、躯干高度）：打开他那台背负电台的界面（要在 4 米内）。两端都吃掉这次交互，
     * 客户端不再补发普通交互包、不挥手打人。
     */
    @SubscribeEvent
    public static void onInteractBack(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!(event.getTarget() instanceof Player wearer) || wearer == event.getEntity()) return;
        ItemStack chest = wearer.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.isEmpty() || !chest.is(RadarAddonMod.BACKPACK_RADIO.get())) return;
        Vec3 hit = event.getLocalPos();
        if (!RadioWornKey.onBack(wearer.yBodyRot, hit.x, hit.y, hit.z)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer viewer && wearer instanceof ServerPlayer w) {
            String msg = RadioWornStation.openFor(viewer, w);
            if (msg != null) viewer.displayClientMessage(Component.literal(msg), true);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) RadioWornStation.logout(p);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        RadioWornStation.clear();
    }
}
