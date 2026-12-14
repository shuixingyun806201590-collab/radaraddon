package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * JRN-1 (user 11-17 "234做了吧"): the campaign's files keep block states by name, not by the number the game gives a state while
 * it runs ({@link Block#getId}: it follows the order the blocks were registered in, so it moves when a mod is added, taken out or
 * updated - a journal written before then would put back the wrong blocks). In memory the numbers stay (quick, and fixed for the
 * run); a file holds a palette of the states' names ("minecraft:oak_stairs[facing=north,...]") and each entry its index there.
 * A file of the old version (the numbers themselves) is still read as it was, and written anew by name at the next save.
 * <p>
 * Used by CampaignRoadJournal (roads' and towns' journals), CampaignScars, CampaignCityRepair and CampaignRoadCraters.
 */
final class CampaignStateNames {
    private CampaignStateNames() {}

    /** Most names a palette may hold (a file claiming more is damaged). */
    static final int MAX = 1 << 20;
    /** A name looked up: its run-time id, or {@link #UNKNOWN} (kept so a name is parsed once). */
    private static final ConcurrentHashMap<String, Integer> IDS = new ConcurrentHashMap<>();
    private static final int UNKNOWN = -2;

    /**
     * A palette being written: {@link #index} each run-time id the file holds (first pass), {@link #write} the names, then the
     * entries by {@link #index} again (the same index). -1 (nothing recorded) stays -1 and takes no place.
     */
    static final class Out {
        private final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap index = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        private final java.util.ArrayList<Integer> ids = new java.util.ArrayList<>();

        int index(int id) {
            if (id < 0) return -1;
            int i = index.getOrDefault(id,-1);
            if (i < 0) {
                i = ids.size();
                ids.add(id);
                index.put(id, i);
            }
            return i;
        }

        void write(DataOutputStream out) throws IOException {
            out.writeInt(ids.size());
            for (int id : ids) out.writeUTF(name(id));
        }
    }

    /** Reads a palette {@link Out#write} wrote: index to this run's id (a name this game does not know: air's). */
    static int[] read(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MAX) throw new IOException("state palette size " + n);
        int[] ids = new int[n];
        int unknown = 0;
        for (int i = 0; i < n; i++) {
            int id = lookup(in.readUTF());
            if (id == UNKNOWN) unknown++;
            ids[i] = id == UNKNOWN ? air() : id;
        }
        if (unknown > 0) RadarAddonMod.LOGGER.warn("Campaign file: {} block state names this game does not know (a mod taken out?) read as air", unknown);
        return ids;
    }

    /** The run-time id of a palette entry ({@code index} -1: nothing recorded, -1). */
    static int at(int[] palette, int index) throws IOException {
        if (index < 0) return -1;
        if (index >= palette.length) throw new IOException("state index " + index + " past a palette of " + palette.length);
        return palette[index];
    }

    /** The name a state is written by. */
    static String name(int id) {
        return BlockStateParser.serialize(Block.stateById(id));
    }

    /** The run-time id of a written name; air's for a name this game does not know. */
    static int id(String name) {
        int id = lookup(name);
        return id == UNKNOWN ? air() : id;
    }

    private static int lookup(String name) {
        return IDS.computeIfAbsent(name, s -> {
            try {
                BlockState st = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState();
                return Block.getId(st);
            } catch (Exception notKnown) {
                return UNKNOWN;
            }
        });
    }

    private static int air() {
        return Block.getId(Blocks.AIR.defaultBlockState());
    }
}
