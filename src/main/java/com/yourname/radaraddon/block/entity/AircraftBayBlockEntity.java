package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BayVolume;
import com.yourname.radaraddon.blueprint.BayVolumeVisualizer;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.menu.AircraftBayMenu;
import com.yourname.radaraddon.network.AircraftBayOutlinePacket;
import com.yourname.radaraddon.network.AircraftBaySyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.shipyard.ShipYardConfig;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class AircraftBayBlockEntity extends BlockEntity implements MenuProvider {

    public static final int SLOTS = 4;

    private final AircraftBlueprint[] slots = new AircraftBlueprint[SLOTS];
    /** 放出用：体积内无固体方块 */
    public boolean spaceClear = false;
    /** 收纳用：体积内有完整进入的飞机 */
    public boolean shipInBay = false;
    private int checkTimer = 0;
    public int selectedSlot = 0;

    public AircraftBayBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AIRCRAFT_BAY_BE.get(), pos, state);
    }

    public Direction getFacing() {
        if (getBlockState().hasProperty(HorizontalDirectionalBlock.FACING)) {
            return getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        }
        return Direction.NORTH;
    }

    public AircraftBlueprint getSlot(int i) {
        if (i < 0 || i >= SLOTS) return null;
        return slots[i];
    }

    public int firstEmptySlot() {
        for (int i = 0; i < SLOTS; i++) if (slots[i] == null) return i;
        return -1;
    }

    public boolean hasEmptySlot() {
        return firstEmptySlot() >= 0;
    }

    private long selfShipId(ServerLevel sl) {
        Object self = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        return self == null ? 0 : VS2ReflectionHelper.getShipId(self);
    }

    public void serverTick() {
        if (level == null || level.isClientSide) return;
        checkTimer++;
        if (checkTimer >= 20) {
            checkTimer = 0;
            refreshStatus();
        }
    }

    public void refreshStatus() {
        if (!(level instanceof ServerLevel sl)) {
            spaceClear = false;
            shipInBay = false;
            return;
        }
        AABB box = BayVolume.worldAABB(sl, worldPosition, getFacing());
        spaceClear = BayVolume.isSpaceClear(sl, box);
        Vec3 bayWorld = VsShipCache.getBlockWorldPos(sl, worldPosition);
        // 10m 内有非本舰载具 → 视为占用（放出时提示）
        shipInBay = !BlueprintIO.listNearby(sl, bayWorld, selfShipId(sl)).isEmpty();
    }

    public void showVolume(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        refreshStatus();
        AABB box = BayVolume.worldAABB(sl, worldPosition, getFacing());
        BayVolumeVisualizer.show(sl, box, spaceClear, player);
        RadarAddonNetwork.sendToClient(player, new AircraftBayOutlinePacket(box, spaceClear));
    }

    /**
     * 为库坞 10m 内附近 VS 船申请 48 小时不被回收站自动回收。
     * 可重复申请：以更晚到期为准续期。
     */
    public boolean protectNearbyShips(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return false;
        if (!VS2ReflectionHelper.isVS2Present()) {
            player.displayClientMessage(Component.literal("§c需要 Valkyrien Skies 2"), true);
            return false;
        }
        Vec3 bayWorld = VsShipCache.getBlockWorldPos(sl, worldPosition);
        var nearby = BlueprintIO.listNearby(sl, bayWorld, selfShipId(sl));
        if (nearby.isEmpty()) {
            player.displayClientMessage(Component.literal(
                    "§c库坞 10m 内没有可保护的载具。请把飞机开近后再申请。"), true);
            return false;
        }
        long now = System.currentTimeMillis();
        long until = now + ShipYardConfig.BAY_PROTECT_MS;
        var data = com.yourname.radaraddon.shipyard.ShipYardSavedData.get(sl);
        StringBuilder names = new StringBuilder();
        int n = 0;
        for (var ship : nearby) {
            data.grantBayProtect(ship.id(), until);
            // 保护期间清掉无人认领计时，避免豁免结束后立刻回收
            data.unclaimedSeenSince.remove(ship.id());
            if (n > 0) names.append(", ");
            names.append(ship.name()).append("(ID ").append(ship.id()).append(")");
            n++;
        }
        data.setDirty();
        long hours = ShipYardConfig.BAY_PROTECT_MS / (3600_000L);
        player.displayClientMessage(Component.literal(
                "§a已为 " + n + " 艘附近载具申请 " + hours + "h 回收豁免：" + names
                        + "（至 " + formatProtectUntil(until) + "）"), false);
        syncTo(player);
        return true;
    }

    private static String formatProtectUntil(long ms) {
        java.time.Instant i = java.time.Instant.ofEpochMilli(ms);
        return java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm")
                .withZone(java.time.ZoneId.systemDefault())
                .format(i);
    }

    public boolean storeAircraft(ServerPlayer player, int slotHint, String query) {
        if (!(level instanceof ServerLevel sl)) return false;
        if (!VS2ReflectionHelper.isVS2Present()) {
            player.displayClientMessage(Component.literal("§c需要 Valkyrien Skies 2"), true);
            return false;
        }
        refreshStatus();
        long selfShip = selfShipId(sl);
        Vec3 bayWorld = VsShipCache.getBlockWorldPos(sl, worldPosition);

        Object ship = BlueprintIO.findShipForStore(sl, bayWorld, selfShip, query);
        if (ship == null) {
            var nearby = BlueprintIO.listNearby(sl, bayWorld, selfShip);
            if (nearby.isEmpty()) {
                player.displayClientMessage(Component.literal(
                        "§c库坞 10m 内没有载具。请把飞机开近后输入 ID/名称，或留空收最近一艘。"), true);
            } else {
                StringBuilder sb = new StringBuilder("§e未匹配到载具。10m 内有: ");
                for (int i = 0; i < Math.min(5, nearby.size()); i++) {
                    var n = nearby.get(i);
                    if (i > 0) sb.append(", ");
                    sb.append(n.name()).append("(ID ").append(n.id()).append(", ")
                            .append(String.format("%.1fm", n.dist())).append(")");
                }
                player.displayClientMessage(Component.literal(sb.toString()), true);
            }
            syncTo(player);
            return false;
        }

        if (BlueprintIO.hasPlayerOnShip(sl, ship)) {
            player.displayClientMessage(Component.literal("§c请先离开该载具（站到地面）再收纳"), true);
            return false;
        }

        int slot = slotHint;
        if (slot < 0 || slot >= SLOTS || slots[slot] != null) slot = firstEmptySlot();
        if (slot < 0) {
            player.displayClientMessage(Component.literal("§c四个蓝图槽已满，请先放出或删除"), true);
            return false;
        }

        long sid = VS2ReflectionHelper.getShipId(ship);
        String slug = VS2ReflectionHelper.getShipSlug(ship);
        String name = (slug != null && !slug.isBlank()) ? slug : ("AC-" + sid);
        AircraftBlueprint bp = FullShipIO.captureKeepItems(sl, ship, name);
        if (bp == null) {
            player.displayClientMessage(Component.literal("§c完整捕获失败（空船或捕获异常）。已尝试重组原船"), true);
            return false;
        }

        if (!BlueprintIO.deleteCapturedShip(sl, ship)) {
            player.displayClientMessage(Component.literal("§c捕获成功但删船失败，蓝图未保存（防复制）"), true);
            return false;
        }

        slots[slot] = bp;
        selectedSlot = slot;
        setChanged();
        refreshStatus();
        syncTo(player);
        player.displayClientMessage(Component.literal("§a已完整收纳至槽位 " + (slot + 1) + "：" + bp.name
                + " ID=" + sid + " (" + bp.blockCount + "块"
                + (bp.hasWireNetwork ? " ·线网" : "")
                + (bp.entities.isEmpty() ? "" : " ·胶" + bp.entities.size())
                + ")"), false);
        return true;
    }

    /** 兼容旧调用 */
    public boolean storeAircraft(ServerPlayer player, int slotHint) {
        return storeAircraft(player, slotHint, "");
    }

    public boolean deployAircraft(ServerPlayer player, int slot) {
        if (!(level instanceof ServerLevel sl)) return false;
        if (slot < 0 || slot >= SLOTS || slots[slot] == null) {
            player.displayClientMessage(Component.literal("§c该槽位没有蓝图"), true);
            return false;
        }
        if (!VS2ReflectionHelper.isVS2Present()) {
            player.displayClientMessage(Component.literal("§c需要 Valkyrien Skies 2"), true);
            return false;
        }
        refreshStatus();
        if (shipInBay) {
            player.displayClientMessage(Component.literal("§c库坞内已有飞机，请先移开再放出"), true);
            return false;
        }

        AircraftBlueprint bp = slots[slot];
        Rotation rot = BlueprintIO.rotationBetween(bp.nose, getFacing());
        int sx = BlueprintIO.sizeXAfter(bp.sizeX, bp.sizeZ, rot);
        int sy = bp.sizeY;
        int sz = BlueprintIO.sizeZAfter(bp.sizeX, bp.sizeZ, rot);
        BlockPos origin = BayVolume.deployOrigin(sl, worldPosition, getFacing(), sx, sy, sz);
        AABB placeBox = new AABB(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + sx, origin.getY() + sy, origin.getZ() + sz);
        if (!BayVolume.isSpaceClear(sl, placeBox)) {
            showVolume(player);
            player.displayClientMessage(Component.literal("§c放出位置有阻挡，请清空停机坪附近"), true);
            return false;
        }

        Object ship = FullShipIO.deployKeepItems(sl, bp, origin, rot);
        if (ship == null) {
            player.displayClientMessage(Component.literal("§c完整放出失败（组装失败），蓝图仍保留"), true);
            return false;
        }

        slots[slot] = null;
        setChanged();
        refreshStatus();
        syncTo(player);
        player.displayClientMessage(Component.literal("§a已完整放出：" + bp.name
                + " → " + getFacing().getSerializedName()), false);
        return true;
    }

    public boolean deleteBlueprint(ServerPlayer player, int slot) {
        if (slot < 0 || slot >= SLOTS || slots[slot] == null) {
            player.displayClientMessage(Component.literal("§c该槽位为空"), true);
            return false;
        }
        String n = slots[slot].name;
        slots[slot] = null;
        setChanged();
        syncTo(player);
        player.displayClientMessage(Component.literal("§7已删除蓝图：" + n), false);
        return true;
    }

    public void syncTo(ServerPlayer player) {
        RadarAddonNetwork.sendToClient(player, buildSyncPacket());
    }

    private AircraftBaySyncPacket buildSyncPacket() {
        CompoundTag[] metas = new CompoundTag[SLOTS];
        for (int i = 0; i < SLOTS; i++) {
            metas[i] = slots[i] != null ? slots[i].saveMeta() : new CompoundTag();
        }
        List<BlueprintIO.NearbyShip> nearby = List.of();
        if (level instanceof ServerLevel sl) {
            Vec3 bayWorld = VsShipCache.getBlockWorldPos(sl, worldPosition);
            nearby = BlueprintIO.listNearby(sl, bayWorld, selfShipId(sl));
        }
        return new AircraftBaySyncPacket(worldPosition, spaceClear, shipInBay, selectedSlot, metas, nearby);
    }

    /** 打开 GUI 时刷新并同步 */
    public void onOpen(ServerPlayer player) {
        refreshStatus();
        syncTo(player);
        // 打开时自动投影一次，避免玩家不知道范围
        showVolume(player);
    }

    public boolean isPlayerInRange(Player player) {
        if (level == null) return false;
        Vec3 bayWorld = level instanceof ServerLevel sl
                ? VsShipCache.getBlockWorldPos(sl, worldPosition)
                : Vec3.atCenterOf(worldPosition);
        // 玩家若在同一船上，船坞坐标与世界坐标可能不一致：同时试船坞距离
        double dWorld = player.position().distanceToSqr(bayWorld);
        double dLocal = player.distanceToSqr(
                worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        return Math.min(dWorld, dLocal) <= 16.0 * 16.0;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.radaraddon.aircraft_bay");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new AircraftBayMenu(id, inv, worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("space", spaceClear);
        tag.putInt("sel", selectedSlot);
        ListTag list = new ListTag();
        for (int i = 0; i < SLOTS; i++) {
            CompoundTag slot = new CompoundTag();
            slot.putInt("i", i);
            if (slots[i] != null) slot.put("bp", slots[i].save());
            list.add(slot);
        }
        tag.put("slots", list);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        spaceClear = tag.getBoolean("space");
        selectedSlot = tag.getInt("sel");
        for (int i = 0; i < SLOTS; i++) slots[i] = null;
        ListTag list = tag.getList("slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag slot = list.getCompound(i);
            int idx = slot.getInt("i");
            if (idx < 0 || idx >= SLOTS) continue;
            if (slot.contains("bp", Tag.TAG_COMPOUND)) {
                slots[idx] = AircraftBlueprint.load(slot.getCompound("bp"));
            }
        }
    }
}
