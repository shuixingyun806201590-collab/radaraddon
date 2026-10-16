package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.block.MagazineBlock;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 运行时弹药区表。方块实体只存区域 id，库存以这里为准并写回每个成员。 */
public final class MagazineZones {

    private static final ConcurrentHashMap<UUID, MagazineZone> LIVE = new ConcurrentHashMap<>();

    private MagazineZones() {}

    public static void claimMount(MagazineZone owner, MagazineMountBind bind) {
        for (MagazineZone z : LIVE.values()) {
            if (z == owner) continue;
            z.mounts.removeIf(old -> old.pos.equals(bind.pos) && old.shipId == bind.shipId);
        }
        owner.mounts.removeIf(old -> old.pos.equals(bind.pos) && old.shipId == bind.shipId);
        owner.mounts.add(bind);
        owner.dirty = true;
    }

    public static MagazineZone get(UUID id) {
        return id == null ? null : LIVE.get(id);
    }

    /**
     * 读档挂靠：区已在 LIVE 且本格不在其 members 里时建新区，不挂卖家那一区。
     * LIVE 里没有该 id 时返回 null，调用方按快照 adopt。
     */
    public static MagazineZone resolveLoad(UUID tagged, BlockPos here) {
        MagazineZone existing = get(tagged);
        if (existing == null) return null;
        if (here != null && !existing.members.contains(here)) {
            MagazineZone fresh = createFresh();
            fresh.members.add(here.immutable());
            return fresh;
        }
        return existing;
    }

    public static void forEachLive(java.util.function.Consumer<MagazineZone> consumer) {
        if (consumer == null) return;
        for (MagazineZone z : LIVE.values()) consumer.accept(z);
    }

    public static MagazineZone createFresh() {
        MagazineZone z = new MagazineZone(UUID.randomUUID());
        LIVE.put(z.id, z);
        return z;
    }

    public static void adopt(MagazineZone zone) {
        MagazineZone prev = LIVE.get(zone.id);
        if (prev == null) {
            LIVE.put(zone.id, zone);
            return;
        }
        if (prev.members.isEmpty() && !zone.members.isEmpty()) {
            LIVE.put(zone.id, zone);
        }
    }

    public static void onPlaced(ServerLevel level, BlockPos pos) {
        MagazineBlockEntity self = be(level, pos);
        if (self == null) return;
        List<MagazineZone> neighbors = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (Direction d : Direction.values()) {
            MagazineBlockEntity n = be(level, pos.relative(d));
            if (n == null || n.zoneId() == null) continue;
            MagazineZone z = get(n.zoneId());
            if (z == null || z.detonated || !seen.add(z.id)) continue;
            neighbors.add(z);
        }
        int sum = 1;
        for (MagazineZone z : neighbors) sum += z.members.size();
        if (neighbors.isEmpty() || sum > MagazineConfig.MAX_ZONE_BLOCKS) {
            MagazineZone fresh = self.zoneId() == null ? createFresh() : get(self.zoneId());
            if (fresh == null) fresh = createFresh();
            fresh.members.clear();
            fresh.members.add(pos.immutable());
            fresh.rescale(1);
            fresh.note = neighbors.isEmpty() ? "" : MagazineConfig.OVER_CAP_NOTE;
            bindSelf(self, fresh);
            saveMembers(level, fresh);
            return;
        }
        neighbors.sort(Comparator.comparingInt((MagazineZone z) -> z.members.size()).reversed());
        MagazineZone keep = neighbors.get(0);
        for (int i = 1; i < neighbors.size(); i++) {
            absorb(keep, neighbors.get(i));
            LIVE.remove(neighbors.get(i).id);
        }
        if (!keep.members.contains(pos)) keep.members.add(pos.immutable());
        keep.note = "";
        keep.rescale(keep.members.size());
        for (BlockPos p : keep.members) {
            MagazineBlockEntity m = be(level, p);
            if (m != null) bindSelf(m, keep);
        }
        saveMembers(level, keep);
    }

    public static void onRemoved(ServerLevel level, BlockPos pos, UUID zoneId) {
        MagazineZone zone = get(zoneId);
        if (zone == null) return;
        zone.members.remove(pos);
        if (zone.members.isEmpty()) {
            dropPending(level, pos, zone);
            LIVE.remove(zone.id);
            return;
        }
        List<List<BlockPos>> parts = components(zone.members);
        parts.sort(Comparator.comparingInt((List<BlockPos> p) -> p.size()).reversed());
        List<BlockPos> main = parts.get(0);
        zone.members.clear();
        zone.members.addAll(main);
        zone.rescale(zone.members.size());
        for (BlockPos p : main) {
            MagazineBlockEntity m = be(level, p);
            if (m != null) bindSelf(m, zone);
        }
        saveMembers(level, zone);
        for (int i = 1; i < parts.size(); i++) {
            MagazineZone split = createFresh();
            split.members.addAll(parts.get(i));
            split.hp = MagazineConfig.HP_PER_BLOCK * split.members.size();
            split.maxHp = split.hp;
            for (BlockPos p : split.members) {
                MagazineBlockEntity m = be(level, p);
                if (m != null) bindSelf(m, split);
            }
            saveMembers(level, split);
        }
        dropPending(level, pos, zone);
    }

    public static void saveMembers(ServerLevel level, MagazineZone zone) {
        CompoundTag snap = zone.save();
        for (BlockPos p : zone.members) {
            MagazineBlockEntity m = be(level, p);
            if (m == null) continue;
            m.applyZoneSnap(zone.id, snap);
            MagazineBlock.syncLargeProperty(level, p, zone.volume());
        }
    }

    private static void absorb(MagazineZone keep, MagazineZone other) {
        for (BlockPos p : other.members) {
            if (!keep.members.contains(p)) keep.members.add(p.immutable());
        }
        for (int i = 0; i < other.items.getSlots(); i++) {
            ItemStack s = other.items.getStackInSlot(i);
            if (s.isEmpty()) continue;
            ItemStack left = s.copy();
            for (int j = 0; j < keep.items.getSlots() && !left.isEmpty(); j++) {
                left = keep.items.insertItem(j, left, false);
            }
            if (!left.isEmpty()) keep.pendingDrop.add(left);
        }
        for (int i = 0; i < other.items.getSlots(); i++) {
            other.items.setStackInSlot(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < com.yourname.radaraddon.magazine.MagazineReadyRack.COUNT; i++) {
            ItemStack s = other.rack.shells.getStackInSlot(i);
            if (s.isEmpty()) continue;
            ItemStack left = s.copy();
            for (int j = 0; j < keep.items.getSlots() && !left.isEmpty(); j++) {
                left = keep.items.insertItem(j, left, false);
            }
            if (!left.isEmpty()) keep.pendingDrop.add(left);
        }
        other.rack.clear();
        keep.mounts.addAll(other.mounts);
        int old = keep.maxHp + other.maxHp;
        keep.hp = keep.hp + other.hp;
        keep.maxHp = Math.max(1, old);
    }

    private static void bindSelf(MagazineBlockEntity be, MagazineZone zone) {
        be.attachZone(zone.id);
    }

    private static List<List<BlockPos>> components(List<BlockPos> members) {
        Set<BlockPos> left = new HashSet<>(members);
        List<List<BlockPos>> out = new ArrayList<>();
        while (!left.isEmpty()) {
            BlockPos start = left.iterator().next();
            List<BlockPos> part = new ArrayList<>();
            ArrayList<BlockPos> q = new ArrayList<>();
            q.add(start);
            left.remove(start);
            for (int i = 0; i < q.size(); i++) {
                BlockPos p = q.get(i);
                part.add(p);
                for (Direction d : Direction.values()) {
                    BlockPos n = p.relative(d);
                    if (left.remove(n)) q.add(n);
                }
            }
            out.add(part);
        }
        return out;
    }

    private static void dropPending(ServerLevel level, BlockPos pos, MagazineZone zone) {
        for (ItemStack s : zone.pendingDrop) {
            if (!s.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), s.copy());
        }
        zone.pendingDrop.clear();
    }

    private static MagazineBlockEntity be(Level level, BlockPos pos) {
        BlockEntity found = ExistingBlockEntities.get(level, pos);
        return found instanceof MagazineBlockEntity m ? m : null;
    }
}
