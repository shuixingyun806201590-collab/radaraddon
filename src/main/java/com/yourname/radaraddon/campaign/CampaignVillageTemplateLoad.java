package com.yourname.radaraddon.campaign;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.mojang.brigadier.StringReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Streaming template decode: one palette entry, block or metadata token per step, with finite input/list bounds. */
final class CampaignVillageTemplateLoad implements AutoCloseable {
    static final int MAX_BLOCKS = 45 * 45 * 24, MAX_PALETTE = 256, MAX_CHARS = 4 * 1024 * 1024;
    private JsonReader reader;
    private CampaignVillageTemplateRead pending;
    private boolean progressed;
    private final Function<String, BlockState> parser;
    private final Set<String> fields = new HashSet<>();
    private final List<BlockState> palette = new ArrayList<>();
    private final List<int[]> blocks = new ArrayList<>();
    private int[] size, entrance;
    private int[][] top;
    private boolean started, schema, closed;
    private int section;
    private final CampaignVillageTemplateMetadata metadata = new CampaignVillageTemplateMetadata();
    CampaignVillageTemplate result;

    CampaignVillageTemplateLoad(ServerLevel level, String id) throws IOException {
        if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) throw new IOException("not a live Minecraft level");
        // Capture only the resource manager/name for background I/O. Palette resolution below stays on the server thread.
        pending = CampaignVillageTemplateIo.open(level.getServer().getResourceManager(),
                new ResourceLocation("radaraddon", "campaign_structures/" + id + ".json"));
        parser = value -> {
            try { return BlockStateParser.parseForBlock(level.holderLookup(Registries.BLOCK), new StringReader(value), false).blockState(); }
            catch (Exception failure) { throw new IllegalArgumentException("template palette", failure); }
        };
    }

    CampaignVillageTemplateLoad(CampaignVillageTemplateRead pending, Function<String, BlockState> parser) {
        this.pending = pending; this.parser = parser;
    }

    CampaignVillageTemplateLoad(Reader input, Function<String, BlockState> parser) {
        reader = new JsonReader(new CampaignVillageTemplateReader(input, MAX_CHARS)); this.parser = parser;
    }

    boolean step() throws IOException {
        progressed = false;
        if (result != null) return true;
        if (reader == null) {
            if (pending == null || !pending.future.isDone()) return false;
            try { reader = new JsonReader(new java.io.StringReader(pending.future.get())); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IOException("template read interrupted", interrupted); }
            catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException failure) { throw new IOException("template read failed", failure); }
            pending = null;
        }
        progressed = true;
        if (!started) { reader.beginObject(); started = true; return false; }
        if (section == 3) {
            if (metadata.step(reader)) section = 0;
            return false;
        }
        if (section != 0) {
            if (!reader.hasNext()) { reader.endArray(); section = 0; return false; }
            if (section == 1) {
                if (palette.size() >= MAX_PALETTE) throw new IOException("template palette bound");
                String value = reader.nextString();
                if (value.length() > 512 || !value.startsWith("minecraft:")) throw new IOException("non-vanilla palette");
                BlockState state = parser.apply(value);
                if (state.hasBlockEntity()) throw new IOException("block entity in scenery");
                palette.add(state);
            } else {
                if (blocks.size() >= MAX_BLOCKS) throw new IOException("template block bound");
                int[] b = ints(4);
                if (b[0] < 0 || b[0] >= size[0] || b[1] < 0 || b[1] >= size[1] || b[2] < 0 || b[2] >= size[2]
                        || b[3] < 0 || b[3] >= palette.size()) throw new IOException("template coordinate");
                blocks.add(b); top[b[0]][b[2]] = Math.max(top[b[0]][b[2]], b[1]);
            }
            return false;
        }
        if (!reader.hasNext()) {
            reader.endObject();
            if (!schema || size == null || entrance == null || palette.isEmpty() || !fields.contains("blocks")) throw new IOException("incomplete template");
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("trailing template data");
            result = new CampaignVillageTemplate(size, entrance, top, blocks, palette); close(); return true;
        }
        String name = reader.nextName();
        if (name.length() > 512 || fields.size() >= 128) throw new IOException("template field bound");
        if (!fields.add(name)) throw new IOException("duplicate template field");
        switch (name) {
            case "schema" -> { if (reader.nextInt() != 1) throw new IOException("template schema"); schema = true; }
            case "title" -> { if (reader.nextString().length() > 512) throw new IOException("template title bound"); }
            case "size" -> {
                size = ints(3);
                if (size[0] < 1 || size[0] > 45 || size[1] < 1 || size[1] > 24 || size[2] < 1 || size[2] > 45) throw new IOException("template bounds");
                top = new int[size[0]][size[2]];
            }
            case "entrance" -> entrance = ints(3);
            case "palette" -> { reader.beginArray(); section = 1; }
            case "blocks" -> {
                // Native prep accepts the shipped schema order; unusual resource overrides still use the original near loader.
                if (size == null || palette.isEmpty()) throw new IOException("template metadata must precede blocks for incremental decode");
                reader.beginArray(); section = 2;
            }
            // Shipped modules include role/tags/walkTargets/doorways/roofStyle/verticalAccess and future preview metadata.
            // Only these non-construction values are ignored; palette, coordinates and schema above remain strict.
            default -> { metadata.begin(); section = 3; }
        }
        return false;
    }

    private int[] ints(int size) throws IOException {
        int[] out = new int[size]; reader.beginArray();
        for (int i = 0; i < size; i++) out[i] = reader.nextInt();
        reader.endArray(); return out;
    }
    boolean progressed() { return progressed; }
    @Override public void close() throws IOException {
        if (!closed) { closed = true; if (pending != null) { pending.close(); pending = null; } if (reader != null) reader.close(); }
    }
}
