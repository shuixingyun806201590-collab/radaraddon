package com.yourname.radaraddon.radar;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** 船坞坐标上的吸波到期时间。48 小时按服务器世界时间计，关服不计入。 */
public final class RamCoatLedger extends SavedData {
    public static final String NAME = "radaraddon_ram_coat";
    /** 20 tick/秒 × 48 小时。 */
    public static final long LIFE_TICKS = 48L * 3600L * 20L;
    public static final int MAX_PER_SHIP = 8192;

    private final Long2ObjectOpenHashMap<Long2LongOpenHashMap> cells = new Long2ObjectOpenHashMap<>();
    private final Long2LongOpenHashMap maxExpiry = new Long2LongOpenHashMap();
    private final Long2ObjectOpenHashMap<String> dims = new Long2ObjectOpenHashMap<>();

    public static RamCoatLedger get(MinecraftServer server) {
        return get(server.overworld());
    }

    public static RamCoatLedger get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(RamCoatLedger::load, RamCoatLedger::new, NAME);
    }

    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    public static RamCoatLedger load(CompoundTag tag) {
        RamCoatLedger d = new RamCoatLedger();
        ListTag list = tag.getList("s", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag s = list.getCompound(i);
            long id = s.getLong("id");
            if (id == 0L) continue;
            long[] pos = s.getLongArray("p");
            long[] exp = s.getLongArray("e");
            int n = Math.min(pos.length, exp.length);
            if (n <= 0) continue;
            Long2LongOpenHashMap map = new Long2LongOpenHashMap();
            long max = 0L;
            for (int k = 0; k < n && map.size() < MAX_PER_SHIP; k++) {
                if (exp[k] <= 0L) continue;
                map.put(pos[k], exp[k]);
                if (exp[k] > max) max = exp[k];
            }
            if (map.isEmpty()) continue;
            d.cells.put(id, map);
            d.maxExpiry.put(id, max);
            if (s.contains("dim")) d.dims.put(id, s.getString("dim"));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Long2ObjectOpenHashMap.Entry<Long2LongOpenHashMap> e : cells.long2ObjectEntrySet()) {
            Long2LongOpenHashMap map = e.getValue();
            if (map == null || map.isEmpty()) continue;
            long[] pos = new long[map.size()];
            long[] exp = new long[map.size()];
            int i = 0;
            for (Long2LongOpenHashMap.Entry c : map.long2LongEntrySet()) {
                pos[i] = c.getLongKey();
                exp[i] = c.getLongValue();
                i++;
            }
            CompoundTag s = new CompoundTag();
            s.putLong("id", e.getLongKey());
            s.putLongArray("p", pos);
            s.putLongArray("e", exp);
            String dim = dims.get(e.getLongKey());
            if (dim != null) s.putString("dim", dim);
            list.add(s);
        }
        tag.put("s", list);
        return tag;
    }

    public void bindDim(long shipId, String dim) {
        if (shipId == 0L || dim == null || dim.isEmpty()) return;
        dims.put(shipId, dim);
        setDirty();
    }

    public String dim(long shipId) {
        return dims.get(shipId);
    }

    /** 喷上一格，刷新 48 小时。 */
    public void paint(long shipId, BlockPos yard, long expiry) {
        if (shipId == 0L || yard == null || expiry <= 0L) return;
        Long2LongOpenHashMap map = cells.get(shipId);
        if (map == null) {
            map = new Long2LongOpenHashMap();
            cells.put(shipId, map);
        }
        long key = yard.asLong();
        if (map.size() >= MAX_PER_SHIP && !map.containsKey(key)) return;
        map.put(key, expiry);
        long prev = maxExpiry.get(shipId);
        if (expiry > prev) maxExpiry.put(shipId, expiry);
        setDirty();
    }

    public boolean coated(long shipId, int x, int y, int z, long now) {
        Long2LongOpenHashMap map = cells.get(shipId);
        if (map == null) return false;
        long exp = map.get(BlockPos.asLong(x, y, z));
        return exp > now;
    }

    public boolean shipLive(long shipId, long now) {
        return maxExpiry.get(shipId) > now;
    }

    public LongArrayList liveShips(long now) {
        LongArrayList ids = new LongArrayList();
        for (Long2LongOpenHashMap.Entry e : maxExpiry.long2LongEntrySet()) {
            if (e.getLongValue() > now) ids.add(e.getLongKey());
        }
        return ids;
    }
}
