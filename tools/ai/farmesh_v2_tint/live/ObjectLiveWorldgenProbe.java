package com.yourname.radaraddon.dhground;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

/** Actual dedicated server, production source/capture/codec. Only subscription, Forge and VS boundaries are fixtures. */
public final class ObjectLiveWorldgenProbe {
    private static final int X = 128, Z = -128;
    private static final UUID OWNER = new UUID(29, 31);
    public static boolean wanted = true;
    private static DhGroundObjectPrepareMinecraft backend;
    private static DhGroundObjectPrepareQueue<DhGroundObjectWorld> queue;
    private static DhGroundObjectWorld world;
    private static long tick;
    private static boolean done;

    public static void tick(MinecraftServer server) {
        if (done || server.overworld() == null || ++tick < 20) return;
        try {
            if (world == null) {
                if (GrassColor.get(.8, .4) != 0 || FoliageColor.get(.8, .4) != 0)
                    throw new AssertionError("This dedicated probe did not start with vanilla uninitialized color tables");
                try { Class.forName("net.minecraft.client.Minecraft"); throw new AssertionError("Client class present in dedicated runtime"); }
                catch (ClassNotFoundException expected) { }
                ServerLevel level = server.overworld(); backend = new DhGroundObjectPrepareMinecraft(); queue = new DhGroundObjectPrepareQueue<>(backend);
                world = new DhGroundObjectWorld(level, new DhGroundObjectStore(server.getWorldPath(LevelResource.ROOT).resolve("tint-probe-cache"), 3, 21, System.out::println), 21, tick);
                System.out.println("TINT_DEDICATED_STARTED actualMinecraft=1.20.1 grassTable=0 foliageTable=0 clientClasses=absent");
            }
            queue.offer(world, X, Z, 0, tick, OWNER); backend.tick(tick); queue.tick(tick, 1, 35);
            world.store.tick(world.level, tick, System.nanoTime() + 2_000_000L);
            if (world.store.current(X, Z) && queue.holdsReady(world, X, Z, OWNER, tick)) {
                DhGroundObjectChunk captured = world.store.get(X, Z);
                Files.write(Path.of("captured-tint.bin"), DhGroundObjectCodec.encode(captured));
                JsonObject result = new JsonObject(); result.addProperty("chunkX", X); result.addProperty("chunkZ", Z);
                JsonArray grid = new JsonArray(); LevelChunk chunk = world.level.getChunkSource().getChunkNow(X, Z);
                for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
                    int bx = X * 16 + x * 4 + 2, bz = Z * 16 + z * 4 + 2;
                    int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15);
                    grid.add(sample(chunk.getNoiseBiome(bx >> 2, y >> 2, bz >> 2).value(), bx, bz));
                }
                result.add("grid", grid);
                JsonArray cases = new JsonArray(); var biomes = world.level.registryAccess().registryOrThrow(Registries.BIOME);
                for (String name : new String[]{"plains", "desert", "badlands", "dark_forest", "swamp", "savanna", "taiga", "snowy_plains", "jungle", "mangrove_swamp"}) {
                    Biome biome = biomes.get(new ResourceLocation(name));
                    for (int point = 0; point < 8; point++) { JsonObject one = sample(biome, point * 137 - 4096, point * 73 - 211); one.addProperty("name", name); cases.add(one); }
                }
                for (BiomeSpecialEffects.GrassColorModifier modifier : BiomeSpecialEffects.GrassColorModifier.values()) {
                    Biome black = new Biome.BiomeBuilder().hasPrecipitation(true).temperature(.8f).downfall(.4f)
                            .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0x123456).waterFogColor(0).skyColor(0)
                                    .grassColorOverride(0).foliageColorOverride(0).grassColorModifier(modifier).build())
                            .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
                    JsonObject one = sample(black, -79, 121); one.addProperty("name", "black_override_" + modifier.getSerializedName()); cases.add(one);
                }
                result.add("cases", cases); Files.writeString(Path.of("captured-biomes.json"), result.toString());
                int grass = 0, foliage = 0, climate = 0;
                for (int i = 0; i < captured.size(); i++) {
                    if (captured.material(i).startsWith("minecraft:grass_block")) grass++;
                    if (captured.kind(i) == DhGroundObjectChunk.LEAVES) foliage++;
                    if (captured.tintKind(i) >= 5) climate++;
                }
                if (grass == 0 || foliage == 0) throw new AssertionError("Real captured forest lacks required grass/leaves");
                System.out.println("TINT_DEDICATED_CAPTURE grassRuns=" + grass + " leafRuns=" + foliage + " climateRuns=" + climate
                        + " bytes=" + DhGroundObjectCodec.encodedSize(captured) + " copyAttempts=" + world.store.copyAttempts + " maxCopyMs=" + world.store.maxCopyNanos / 1e6);
                queue.releaseOwner(world, X, Z, OWNER); queue.tick(tick + 1, 1, 35);
                if (queue.activeCount() != 0) throw new AssertionError("Tint probe lease not released");
                world.store.close(); backend.stopped(); done = true;
                Files.writeString(Path.of("tint-server-result.txt"), "TINT_DEDICATED_EXPORT_PASS actualMinecraft=1.20.1 serverTables=uninitialized active=0 forge=fixture zoneMixins=not-loaded\n");
                server.halt(false);
            }
            if (tick > 1200) throw new AssertionError("Tint capture did not finish within the bounded run");
        } catch (Throwable failure) {
            done = true; failure.printStackTrace(); if (queue != null) queue.clear(); if (world != null) world.store.close(); server.halt(false);
        }
    }
    private static JsonObject sample(Biome biome, int x, int z) {
        JsonObject out = new JsonObject(); out.addProperty("x", x); out.addProperty("z", z);
        out.add("biome", Biome.NETWORK_CODEC.encodeStart(JsonOps.INSTANCE, biome).result().orElseThrow());
        DhGroundObjectBiomeTint tint = DhGroundObjectBiomeTint.capture(biome, x, z);
        out.addProperty("grass", tint.grass()); out.addProperty("foliage", tint.foliage()); out.addProperty("water", tint.water());
        out.addProperty("grassKind", tint.grassKind()); out.addProperty("foliageKind", tint.foliageKind()); return out;
    }
}
