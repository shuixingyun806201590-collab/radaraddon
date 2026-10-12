package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * M4：同舰弹药库 → 航母 {@link CarrierBlockEntity#bombStock} 补给。
 * 消耗库内炸弹类物品（保留 NBT 直至消耗整件）。
 */
public final class MagazineCarrierSupply {

    private MagazineCarrierSupply() {}

    public static void tickCarrier(CarrierBlockEntity carrier) {
        if (carrier == null || carrier.getLevel() == null || carrier.getLevel().isClientSide) return;
        if (CarrierConfig.BOMB_STOCK_INFINITE) return;
        if (!(carrier.getLevel() instanceof ServerLevel sl)) return;
        if ((sl.getGameTime() % MagazineConfig.CARRIER_SUPPLY_INTERVAL) != 0) return;
        if (carrier.bombStock >= CarrierConfig.BOMB_STOCK_MAX) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;

        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, carrier.getBlockPos());
        long shipId = VS2ReflectionHelper.getShipId(ship);
        if (shipId <= 0) {
            MagazineDiagLog.info("SUPPLY", "carrier not on ship pos=" + carrier.getBlockPos());
            return;
        }

        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
        Level scan = yard != null ? yard : sl;
        BlockPos origin = carrier.getBlockPos();

        MagazineBlockEntity best = null;
        double bestD = Double.MAX_VALUE;
        final int R = 64;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = origin.getY() - R; y <= origin.getY() + R; y++) {
            for (int z = origin.getZ() - R; z <= origin.getZ() + R; z++) {
                for (int x = origin.getX() - R; x <= origin.getX() + R; x++) {
                    cursor.set(x, y, z);
                    if (!scan.isLoaded(cursor)) continue;
                    BlockEntity be = scan.getBlockEntity(cursor);
                    if (!(be instanceof MagazineBlockEntity m)) continue;
                    MagazineBlockEntity c = m.getController();
                    if (c == null || !c.isController() || c.isDetonated()) continue;
                    if (VS2ReflectionHelper.getShipId(
                            VS2ReflectionHelper.getShipManagingPos(scan, c.getBlockPos())) != shipId) {
                        continue;
                    }
                    double d = c.getBlockPos().distSqr(origin);
                    if (d < bestD && hasBombSupply(c.getItems())) {
                        bestD = d;
                        best = c;
                    }
                }
            }
        }

        if (best == null) {
            if ((sl.getGameTime() % 200) == 0) {
                MagazineDiagLog.fail("SUPPLY", "no bomb ammo on ship#" + shipId
                        + " carrier=" + origin + " stock=" + carrier.bombStock);
            }
            return;
        }

        if (consumeOneBomb(best.getItems())) {
            carrier.adjustBombStock(+1);
            best.setChanged();
            MagazineDiagLog.ok("SUPPLY",
                    "ship#" + shipId + " mag=" + best.getBlockPos()
                            + " → carrier stock=" + carrier.bombStock
                            + "/" + CarrierConfig.BOMB_STOCK_MAX);
        }
    }

    public static boolean isBombSupplyItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (!MagazineAmmoFilter.isAllowed(stack)) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return false;
        String path = id.getPath();
        return path.contains("bomb")
                || path.contains("he_shell")
                || path.contains("high_explosive")
                || path.contains("cluster")
                || path.contains("aerial")
                || path.contains("munition");
    }

    private static boolean hasBombSupply(ItemStackHandler h) {
        if (h == null) return false;
        for (int i = 0; i < h.getSlots(); i++) {
            if (isBombSupplyItem(h.getStackInSlot(i))) return true;
        }
        return false;
    }

    private static boolean consumeOneBomb(ItemStackHandler h) {
        if (h == null) return false;
        for (int i = 0; i < h.getSlots(); i++) {
            ItemStack s = h.getStackInSlot(i);
            if (!isBombSupplyItem(s)) continue;
            ItemStack left = s.copy();
            left.shrink(1);
            h.setStackInSlot(i, left.isEmpty() ? ItemStack.EMPTY : left);
            return true;
        }
        return false;
    }
}
