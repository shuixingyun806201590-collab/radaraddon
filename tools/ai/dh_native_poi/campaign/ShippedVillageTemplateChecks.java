package com.yourname.radaraddon.campaign;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.state.BlockState;

/** Real shipped resources plus metadata-budget counterexamples; Minecraft palette parsing is real, not substituted. */
public final class ShippedVillageTemplateChecks {
    private static final String MINIMAL = "{\"schema\":1,\"size\":[1,1,1],\"entrance\":[0,0,0],\"palette\":[\"minecraft:stone\"],\"blocks\":[[0,0,0,0]]}";
    private static int checks, lastSteps;
    private static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    private static BlockState state(String text) {
        try { return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), new com.mojang.brigadier.StringReader(text), false).blockState(); }
        catch (Exception failure) { throw new IllegalArgumentException(text, failure); }
    }
    private static CampaignVillageTemplate decode(String text) throws IOException {
        try (var loader = new CampaignVillageTemplateLoad(new StringReader(text), ShippedVillageTemplateChecks::state)) {
            lastSteps = 0;
            do { if (++lastSteps > 200_000) throw new AssertionError("unbounded template steps"); } while (!loader.step());
            return loader.result;
        }
    }
    private static String metadata(String value) { return "{\"preview\":" + value + "," + MINIMAL.substring(1); }
    private static void refuses(String source, String message) throws IOException {
        try { decode(source); throw new AssertionError("accepted invalid input: " + message); }
        catch (IOException expected) { check(expected.getMessage().contains(message), "wrong refusal: " + expected.getMessage()); }
    }
    private static void shipped(Path directory) throws IOException {
        var files = Files.list(directory);
        try (files) {
            var templates = files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList();
            check(templates.size() == 12, "must test every one of the 12 shipped cluster modules");
            int total = 0;
            for (Path path : templates) {
                String content = Files.readString(path);
                JsonObject reference = JsonParser.parseString(content).getAsJsonObject();
                CampaignVillageTemplate loaded = decode(content);
                var size = reference.getAsJsonArray("size");
                check(loaded.width == size.get(0).getAsInt() && loaded.height == size.get(1).getAsInt() && loaded.depth == size.get(2).getAsInt(), "exact shipped dimensions");
                var entrance = reference.getAsJsonArray("entrance");
                check(Arrays.equals(loaded.entrance, new int[]{entrance.get(0).getAsInt(), entrance.get(1).getAsInt(), entrance.get(2).getAsInt()}), "exact shipped entrance");
                var palette = reference.getAsJsonArray("palette"); check(loaded.palette.size() == palette.size(), "exact palette length");
                for (int i = 0; i < palette.size(); i++) check(loaded.palette.get(i).equals(state(palette.get(i).getAsString())), "actual vanilla palette state preserved");
                var blocks = reference.getAsJsonArray("blocks"); check(loaded.blocks.size() == blocks.size(), "exact shipped block count");
                int[][] top = new int[loaded.width][loaded.depth];
                for (int i = 0; i < blocks.size(); i++) {
                    var entry = blocks.get(i).getAsJsonArray(); int[] expected = {entry.get(0).getAsInt(), entry.get(1).getAsInt(), entry.get(2).getAsInt(), entry.get(3).getAsInt()};
                    check(Arrays.equals(loaded.blocks.get(i), expected), "exact shipped coordinate/palette index preserved");
                    top[expected[0]][expected[2]] = Math.max(top[expected[0]][expected[2]], expected[1]);
                }
                check(Arrays.deepEquals(loaded.columnTop, top), "column clearance derived from the original blocks");
                total += loaded.blocks.size();
                System.out.println("PASS shipped " + path.getFileName() + " blocks=" + loaded.blocks.size() + " steps=" + lastSteps);
            }
            System.out.println("PASS all_shipped_clusters=12 blocks=" + total);
        }
    }
    private static void boundedMetadata() throws IOException {
        decode(MINIMAL); int base = lastSteps;
        int count = 4096; String array = "[" + "0,".repeat(count - 1) + "0]";
        CampaignVillageTemplate template = decode(metadata(array));
        check(lastSteps == base + count + 3, "unknown array consumes exactly one token per step, not a whole skipValue call");
        check(template.blocks.size() == 1 && template.palette.get(0).equals(state("minecraft:stone")), "large metadata cannot change construction fields");
        template = decode(metadata("{\"blocks\":[[-100,999,0,999]],\"palette\":[\"other:bad\"],\"nested\":[true,false,null,{\"x\":2.3}],\"text\":\"preview only\"}"));
        check(template.blocks.size() == 1 && Arrays.equals(template.blocks.get(0), new int[]{0,0,0,0}), "nested metadata names do not shadow construction fields");
        decode(metadata("null")); decode(metadata("false")); decode(metadata("\"string\"")); decode(metadata("17"));
        refuses(metadata("[".repeat(33) + "0" + "]".repeat(33)), "metadata depth bound");
        refuses(metadata("[" + "0,".repeat(65_536) + "0]"), "metadata token bound");
        String half = "[" + "0,".repeat(32_767) + "0]";
        refuses("{\"first\":"+half+",\"second\":"+half+","+MINIMAL.substring(1), "metadata token bound");
        refuses(metadata("\"" + "x".repeat(4097) + "\""), "metadata string bound");
        refuses(MINIMAL.replace("[[0,0,0,0]]", "[[1,0,0,0]]"), "template coordinate");
        refuses(MINIMAL.replace("minecraft:stone", "other:stone"), "non-vanilla palette");
        refuses(MINIMAL.replace("minecraft:stone", "minecraft:chest"), "block entity in scenery");
        refuses(MINIMAL.replace("\"schema\":1", "\"schema\":2"), "template schema");
        refuses(MINIMAL.replace("\"schema\":1", "\"schema\":1,\"schema\":1"), "duplicate template field");
        System.out.println("PASS bounded_metadata_and_construction_guards");
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        if (args.length > 1 && args[1].equals("baseline-command")) {
            decode(Files.readString(Path.of(args[0]).resolve("command_l.json")));
            throw new AssertionError("baseline unexpectedly accepted command_l metadata");
        }
        shipped(Path.of(args[0])); boundedMetadata();
        System.out.println("PASS ShippedVillageTemplateChecks assertions=" + checks + "; official MC palette parser, all bundled resources unchanged; no Forge world claim");
    }
}
