package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.DhGroundPlanLocal;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Road;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Town;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.View;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** Client-thread adapter for existing OperationAtlas responses. No packet or save changes. */
public final class DhGroundPlanAtlas {
    private final boolean refined;
    public DhGroundPlanAtlas() { this(false); }
    public DhGroundPlanAtlas(boolean refined) { this.refined = refined; }

    private View cached = DhGroundPlanLocal.EMPTY;
    private long copiedVersion;
    private boolean copied;
    private CompoundTag source;
    private long copyingVersion;
    private int townAt, roadAt;
    private final List<Town> towns = new ArrayList<>();
    private final List<Road> roads = new ArrayList<>();

    public View step() {
        // Never poll the radio from rendering. Even a READ shares a request cooldown
        // with the player and can trigger maintenance of an obsolete operation plan.
        if (source == null) {
            if (copied && copiedVersion == OperationView.version) return cached;
            source = OperationView.atlas;
            copyingVersion = OperationView.version;
            townAt = roadAt = 0;
            towns.clear();
            roads.clear();
        }
        if (!source.getBoolean("enabled")) {
            copied = true;
            copiedVersion = copyingVersion;
            source = null;
            return cached = DhGroundPlanLocal.EMPTY;
        }
        // OperationView swaps complete atlases. Never hand NBT or a shared mutable array to a worker.
        var cs = source.getList("cities", Tag.TAG_COMPOUND);
        int nc = Math.min(DhGroundPlanLocal.MAX_TOWNS, cs.size());
        for (int i = 0; townAt < nc && i < 4; i++) {
            CompoundTag t = cs.getCompound(townAt++);
            byte[] tile = t.getByteArray("tile");
            int x = t.getInt("x"), z = t.getInt("z"), r = t.getInt("extent");
            if (r < 48 || r > 4096 || !coordinate(x) || !coordinate(z)
                    || tile.length != DhGroundPlanLocal.SIZE * DhGroundPlanLocal.SIZE) continue;
            Town prev = towns.size() < cached.towns().size() ? cached.towns().get(towns.size()) : null;
            towns.add(prev != null && prev.matches(x, z, r, tile) ? prev : Town.remote(x, z, r, tile));
        }
        if (townAt < nc) return cached;
        var rs = source.getList("roads", Tag.TAG_INT_ARRAY);
        var nativeRoads = java.util.BitSet.valueOf(source.getLongArray("nativeRoads"));
        int nr = Math.min(DhGroundPlanLocal.MAX_ROADS, rs.size());
        for (int i = 0; roadAt < nr && i < 12; i++) {
            int[] xz = ((IntArrayTag) rs.get(roadAt++)).getAsIntArray();
            if (nativeRoads.get(roadAt - 1)) continue;
            if (xz.length < 4 || xz.length > 2 * DhGroundPlanLocal.MAX_POINTS || (xz.length & 1) != 0) continue;
            boolean valid = true;
            for (int p : xz) if (!coordinate(p)) { valid = false; break; }
            if (!valid) continue;
            Road r = Road.remote(xz,refined);
            Road prev = roads.size() < cached.roads().size() ? cached.roads().get(roads.size()) : null;
            roads.add(prev != null && prev.matches(r) ? prev : r);
        }
        if (roadAt == nr) {
            copied = true;
            copiedVersion = copyingVersion;
            source = null;
            if (!cached.towns().equals(towns) || !cached.roads().equals(roads))
                cached = new View(towns, roads, List.of());
        }
        return cached;
    }

    private static boolean coordinate(int n) { return n >= -30_000_000 && n <= 30_000_000; }
}
