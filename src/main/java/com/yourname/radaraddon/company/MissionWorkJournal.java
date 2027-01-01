package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailyTrenchSite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;

/** A named state palette survives registry remaps. Each page carries 256 absolute positions
 * and pairs of old / installed state indices. The sign bit transfers ownership to a player. */
final class MissionWorkJournal {
    private static final int PAGE = 256;
    private final ListTag pages;
    private final ListTag palette;
    private final ArrayList<BlockState> states = new ArrayList<>();
    private final IdentityHashMap<BlockState,Integer> indices = new IdentityHashMap<>();

    MissionWorkJournal(CompoundTag data) {
        pages = data.getList("placed", Tag.TAG_COMPOUND);
        palette = data.getList("workPalette", Tag.TAG_COMPOUND);
        data.put("placed", pages);
        data.put("workPalette", palette);
        for (int i=0;i<palette.size();i++) {
            BlockState state = decode(palette.getCompound(i));
            states.add(state);
            indices.put(state,i);
        }
    }

    private static BlockState decode(CompoundTag tag) {
        return NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),tag);
    }

    private int index(BlockState state) {
        return indices.computeIfAbsent(state, key -> {
            int id=states.size();
            if (id>=32768) throw new IllegalStateException("Daily site palette overflow");
            palette.add(NbtUtils.writeBlockState(key));
            states.add(key);
            return id;
        });
    }

    void record(BlockPos p, BlockState old, BlockState installed) {
        CompoundTag page=pages.isEmpty()?null:pages.getCompound(pages.size()-1);
        if (page==null || page.getInt("n")==PAGE) {
            page=new CompoundTag();
            page.putLongArray("at",new long[PAGE]);
            page.putIntArray("ids",new int[PAGE]);
            pages.add(page);
        }
        int n=page.getInt("n");
        page.getLongArray("at")[n]=p.asLong();
        page.getIntArray("ids")[n]=index(old) | index(installed)<<16;
        page.putInt("n",n+1);
    }

    static boolean replaced(CompoundTag data, long pos) {
        for (var item:data.getList("placed",Tag.TAG_COMPOUND)) {
            var page=(CompoundTag)item;
            if (page.contains("pos")) { // A contract accepted before paged journals.
                if (page.getLong("pos")!=pos) continue;
                page.putBoolean("replaced",true);
                return true;
            }
            long[] at=page.getLongArray("at");
            for (int i=0;i<page.getInt("n");i++) if (at[i]==pos) {
                page.getIntArray("ids")[i]|=Integer.MIN_VALUE;
                return true;
            }
        }
        return false;
    }

    boolean rollback(DailyTrenchSite site, MissionWorkBudget budget) {
        while (!pages.isEmpty() && budget.available()) {
            var page=pages.getCompound(pages.size()-1);
            boolean legacy=page.contains("pos");
            int i=legacy ? 0 : page.getInt("n")-1;
            int ids=legacy ? 0 : page.getIntArray("ids")[i];
            if (ids>=0 && !page.getBoolean("replaced")) {
                var pos=BlockPos.of(legacy?page.getLong("pos"):page.getLongArray("at")[i]);
                BlockState now=site.read(pos);
                if (now==null) return false;
                BlockState old=legacy ? (page.contains("old") ? decode(page.getCompound("old")) :
                        Blocks.AIR.defaultBlockState()) : states.get(ids & 65535);
                boolean ours=legacy ? BuiltInRegistries.BLOCK.getKey(now.getBlock()).toString().equals(page.getString("type"))
                        : now.is(states.get(ids>>>16).getBlock());
                // Missing work may already have been destroyed, including the lip of an excavation.
                if (now!=old && (ours || now.isAir()) && !now.hasBlockEntity() && now.getFluidState().isEmpty()
                        && !site.protectedAt(pos)) {
                    if (!old.isAir() && site.occupied(pos) || !site.write(pos,old)) return false;
                    budget.writes++;
                }
            }
            if (i==0) pages.remove(pages.size()-1);
            else page.putInt("n",i);
        }
        if (!pages.isEmpty()) return false;
        palette.clear();
        return true;
    }
}
