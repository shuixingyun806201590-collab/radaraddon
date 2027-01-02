package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.rcws.RcwsStationOpener;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 拦截面包 {@code cannonscope_1/2} 以及我们物品：右键炮座绑定。
 * 无内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ModernCannonScopeInteract {

    private ModernCannonScopeInteract() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        ItemStack held = event.getItemStack();
        if (!ModernCannonScopeBind.isScopeItem(held)) return;
        Player player = event.getEntity();
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        var ring = com.yourname.radaraddon.turret.TurretRingBlock.resolveMaster(level, pos);
        if (ring != null) pos = ring.getBlockPos();
        BlockPos station = ring == null && !CannonScopeAim.isScopeMount(ExistingBlockEntities.sensorAt(level,pos))
                ? com.yourname.radaraddon.rcws.RcwsStationOpener.findNear(level, pos) : null;
        if (station != null) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
            if (level.isClientSide || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) return;
            ModernCannonScopeOps.bind(sp,sl,station,held);
            RcwsStationOpener.markBound(sp);
            sp.displayClientMessage(Component.literal("已绑定遥控武器站"), true);
            return;
        }
        BlockEntity be = ExistingBlockEntities.sensorAt(level, pos);
        if (!CannonScopeAim.isScopeMount(be)) return;                         // user 11-18: a turret trunnion binds too

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (player.isShiftKeyDown() && level.isClientSide) {
            com.yourname.radaraddon.network.SafeClientDispatch.run(
                    "com.yourname.radaraddon.client.ItemClientHooks",
                    "openModernCannonScopeConfig", InteractionHand.class, event.getHand());
        }
        if (level.isClientSide) return;
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) return;
        ModernCannonScopeOps.bind(sp, sl, pos, held);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        ItemStack held = event.getItemStack();
        if (!ModernCannonScopeBind.isScopeItem(held)) return;
        if (held.getItem() instanceof com.yourname.radaraddon.item.ModernCannonScopeItem) return;
        Player player = event.getEntity();
        Level level = event.getLevel();
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) {
                com.yourname.radaraddon.network.SafeClientDispatch.run(
                        "com.yourname.radaraddon.client.ItemClientHooks",
                        "openModernCannonScopeConfig", InteractionHand.class, event.getHand());
            }
            return;
        }
        if (ModernCannonScopeBind.isRcws(held)) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.literal("§e把炮镜放在地上，再右键那块炮镜"), true);
            }
            return;
        }
        if (level.isClientSide) {
            com.yourname.radaraddon.network.SafeClientDispatch.run(
                    "com.yourname.radaraddon.client.ModernCannonScopeHoldClient",
                    "begin", InteractionHand.class, event.getHand());
        }
    }
}
