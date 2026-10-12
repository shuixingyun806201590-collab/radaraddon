package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.network.ExitCannonScopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * 炮长椅 / 战斗机座椅：坐下且手持已绑定现代炮镜则进镜；离座释放占用。
 * 顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GunnerSeatOps {

    private GunnerSeatOps() {}

    public static boolean isGunnerVehicle(@Nullable Entity vehicle) {
        return vehicle instanceof Seat2Entity;
    }

    @Nullable
    public static ItemStack boundScopeInHands(@Nullable Player player) {
        if (player == null) return null;
        ItemStack main = player.getMainHandItem();
        if (ModernCannonScopeBind.isScopeItem(main) && ModernCannonScopeBind.isBound(main)) return main;
        ItemStack off = player.getOffhandItem();
        if (ModernCannonScopeBind.isScopeItem(off) && ModernCannonScopeBind.isBound(off)) return off;
        return null;
    }

    public static void forceRelease(ServerPlayer player, ServerLevel level) {
        if (player == null) return;
        boolean held = CannonScopeOccupancy.isHeldBy(player.getUUID())
                || ScopeTaovBridge.claimForPlayer(player.getUUID()) != null;
        try {
            CannonScopeOccupancy.releasePlayer(player.getUUID());
        } catch (Throwable ignored) {}
        try {
            ScopeTaovBridge.releasePlayer(player.getUUID());
        } catch (Throwable ignored) {}
        if (!held) return;
        if (level != null) ModernCannonScopeOps.markExit(player.getUUID(), level);
        RadarAddonNetwork.sendToClient(player, new ExitCannonScopePacket());
    }

    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity rider = event.getEntityMounting();
        if (!(rider instanceof ServerPlayer sp)) return;
        if (!isGunnerVehicle(event.getEntityBeingMounted())) return;
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        if (event.isMounting()) {
            ItemStack stack = boundScopeInHands(sp);
            if (stack != null) ModernCannonScopeOps.tryEnter(sp, sl, stack);
            return;
        }
        forceRelease(sp, sl);
    }
}
