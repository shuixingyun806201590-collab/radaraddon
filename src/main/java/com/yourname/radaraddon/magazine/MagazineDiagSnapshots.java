package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 弹药库诊断快照：给人（和读 log 的 AI）一眼看懂当前状态。
 */
public final class MagazineDiagSnapshots {

    private MagazineDiagSnapshots() {}

    public static String format(MagazineBlockEntity mag) {
        MagazineBlockEntity c = mag.getController();
        if (c == null) return "mag=(no controller) @" + mag.getBlockPos();

        BlockPos pos = c.getBlockPos();
        int hp = c.getHp();
        int max = c.getMaxHp();
        int pct = max <= 0 ? 0 : (int) Math.round(100.0 * hp / (double) max);
        int ammo = countAmmo(c.getItems());
        List<BlockPos> members = c.copyMembers();
        int[] size = sizeOf(members);

        String world = "?";
        long shipId = 0;
        if (c.getLevel() instanceof ServerLevel sl) {
            Vec3 w = worldCenter(sl, pos);
            world = String.format("%.1f,%.1f,%.1f", w.x, w.y, w.z);
            if (VS2ReflectionHelper.isVS2Present()) {
                shipId = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(sl, pos));
            }
        }

        return "ctrl=" + pos
                + " world=(" + world + ")"
                + " ship=" + shipId
                + " vol=" + c.getVolume()
                + " size=" + size[0] + "x" + size[1] + "x" + size[2]
                + " members=" + members.size()
                + " hp=" + hp + "/" + max + " (" + pct + "%)"
                + " stage=" + c.getCookoffStage()
                + " cooking=" + c.isCooking() + "/" + c.getCookingTicks()
                + " detonated=" + c.isDetonated()
                + " formed=" + c.isFormed()
                + " ammo=" + ammo;
    }

    public static void writeSnap(ServerLevel sl, MagazineBlockEntity mag, String tag) {
        MagazineDiagLog.banner("SNAP " + tag);
        MagazineDiagLog.event(sl, "SNAP", format(mag));
        MagazineDiagLog.flush();
    }

    /** 玩家同舰 / 附近的控制器列表 */
    public static List<MagazineBlockEntity> findNear(ServerPlayer player, int radius) {
        List<MagazineBlockEntity> out = new ArrayList<>();
        if (!(player.level() instanceof ServerLevel sl)) return out;
        Set<BlockPos> seen = new HashSet<>();

        Object ship = VS2ReflectionHelper.isVS2Present()
                ? VS2ReflectionHelper.getShipManagingPos(sl, player.blockPosition())
                : null;
        if (ship != null) {
            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            if (yard != null) {
                collectControllersInBox(sl, yard, seen, out, 64);
            }
        }

        // 陆上 / 未上船：世界坐标扫一圈
        BlockPos origin = player.blockPosition();
        int r = Math.max(4, Math.min(48, radius));
        for (int x = -r; x <= r; x++) {
            for (int y = -r; y <= r; y++) {
                for (int z = -r; z <= r; z++) {
                    BlockPos p = origin.offset(x, y, z);
                    tryAddController(sl, p, seen, out);
                }
            }
        }
        return out;
    }

    private static void collectControllersInBox(ServerLevel sl, AABB box, Set<BlockPos> seen,
                                                 List<MagazineBlockEntity> out, int max) {
        int minX = (int) Math.floor(box.minX);
        int minY = (int) Math.floor(box.minY);
        int minZ = (int) Math.floor(box.minZ);
        int maxX = (int) Math.ceil(box.maxX);
        int maxY = (int) Math.ceil(box.maxY);
        int maxZ = (int) Math.ceil(box.maxZ);
        // 船太大时步进采样，避免卡顿
        int step = 1;
        long vol = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (vol > 200_000L) step = 2;
        if (vol > 1_000_000L) step = 4;

        for (int x = minX; x <= maxX && out.size() < max; x += step) {
            for (int y = minY; y <= maxY && out.size() < max; y += step) {
                for (int z = minZ; z <= maxZ && out.size() < max; z += step) {
                    tryAddController(sl, new BlockPos(x, y, z), seen, out);
                }
            }
        }
    }

    private static void tryAddController(ServerLevel sl, BlockPos p, Set<BlockPos> seen,
                                         List<MagazineBlockEntity> out) {
        if (!sl.isLoaded(p)) return;
        if (!sl.getBlockState(p).is(RadarAddonMod.AMMO_MAGAZINE.get())) return;
        BlockEntity be = sl.getBlockEntity(p);
        if (!(be instanceof MagazineBlockEntity mag)) return;
        MagazineBlockEntity c = mag.getController();
        if (c == null) return;
        BlockPos cp = c.getBlockPos();
        if (!seen.add(cp.immutable())) return;
        out.add(c);
    }

    public static void tell(ServerPlayer p, String msg) {
        p.sendSystemMessage(Component.literal("[maglog] " + msg));
    }

    static int countAmmo(ItemStackHandler h) {
        if (h == null) return 0;
        int n = 0;
        for (int i = 0; i < h.getSlots(); i++) {
            n += h.getStackInSlot(i).getCount();
        }
        return n;
    }

    static int[] sizeOf(List<BlockPos> members) {
        if (members == null || members.isEmpty()) return new int[]{1, 1, 1};
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : members) {
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        return new int[]{maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1};
    }

    public static Vec3 worldCenter(ServerLevel level, BlockPos shipyardOrWorldPos) {
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, shipyardOrWorldPos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship,
                        shipyardOrWorldPos.getX() + 0.5,
                        shipyardOrWorldPos.getY() + 0.5,
                        shipyardOrWorldPos.getZ() + 0.5);
                if (w != null) return w;
            }
        }
        return Vec3.atCenterOf(shipyardOrWorldPos);
    }
}
