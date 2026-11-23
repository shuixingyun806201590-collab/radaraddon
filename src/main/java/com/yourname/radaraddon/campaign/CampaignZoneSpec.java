package com.yourname.radaraddon.campaign;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * ZONE-1 card v3 (3.6): the world's single-zone file {@code <world>/data/radaraddon_zone.json}, read or written at server start before
 * any chunk is generated. The vertices in the file are what counts: a later config change does not move the zone of a world (its
 * generated terrain would no longer match); deleting the file lays it out again from the seed and the current config.
 * <p>
 * Every world gets the file at its first start (old four-zone saves too); only a single-zone campaign and the terrain pack use it.
 * {@link #current()} is an immutable object behind a volatile field: world-generation threads may read it.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignZoneSpec {
    private CampaignZoneSpec() {}

    public static final String FILE = "radaraddon_zone.json";
    static final int VERSION = 1;

    /** One world's zone. */
    public static final class Spec {
        public final long seed;
        public final double near, areaKm2;
        public final int quadrant;
        private final double[] xs, zs;
        Spec(long seed, double near, double areaKm2, int quadrant, double[] xs, double[] zs) {
            this.seed = seed; this.near = near; this.areaKm2 = areaKm2; this.quadrant = quadrant; this.xs = xs.clone(); this.zs = zs.clone();
        }
        public double[] xs() { return xs.clone(); }
        public double[] zs() { return zs.clone(); }
        public boolean contains(double x, double z) { return CampaignSingleZone.inside(xs, zs, x, z); }
        /** Positive outside, negative inside (TERR-1). */
        public double signedDistance(double x, double z) { return CampaignSingleZone.signedDistance(xs, zs, x, z); }
    }

    private static volatile Spec current;

    /** The zone read or written at this server's start; null before that and after it stopped. */
    public static Spec current() { return current; }

    static Spec compute(long seed, CampaignSingleZone.Params p) {
        CampaignSingleZone.Shape s = CampaignSingleZone.shape(seed, p);
        return new Spec(seed, p.near, p.areaKm2, s.quadrant, s.xs(), s.zs());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aboutToStart(ServerAboutToStartEvent e) {
        MinecraftServer server = e.getServer();
        long seed = server.getWorldData().worldGenOptions().seed();
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE);
        current = load(file, seed);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) { current = null; }

    /** Read the file (its vertices win) or lay the zone out and write it. */
    static Spec load(Path file, long seed) {
        if (Files.isRegularFile(file)) {
            try {
                Spec read = parse(Files.readString(file, StandardCharsets.UTF_8));
                CampaignSingleZone.Params p = new CampaignSingleZone.Params(read.near, read.areaKm2);
                Spec again = compute(read.seed, p);
                if (read.seed != seed || !java.util.Arrays.equals(read.xs, again.xs) || !java.util.Arrays.equals(read.zs, again.zs))
                    RadarAddonMod.LOGGER.warn("Campaign zone file {} differs from seed {} with its own parameters (file seed {}); the file is kept", file, seed, read.seed);
                RadarAddonMod.LOGGER.info("Campaign zone file read: {} (near {}, {} km2, quadrant {})", file, read.near, read.areaKm2, read.quadrant);
                return read;
            } catch (Exception bad) {
                // a broken file is not overwritten: the player may want it; the zone is computed for this run only
                RadarAddonMod.LOGGER.error("Campaign zone file {} unreadable ({}); using the seed and config for this run, file left as it is", file, bad.toString());
                return compute(seed, CampaignZoneConfig.params());
            }
        }
        Spec made = compute(seed, CampaignZoneConfig.params());
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(FILE + ".tmp");
            Files.writeString(tmp, write(made), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            RadarAddonMod.LOGGER.info("Campaign zone file written: {} (near {}, {} km2, quadrant {})", file, made.near, made.areaKm2, made.quadrant);
        } catch (Exception bad) {
            RadarAddonMod.LOGGER.error("Campaign zone file {} could not be written ({}); the zone holds for this run only", file, bad.toString());
        }
        return made;
    }

    static String write(Spec s) {
        JsonObject o = new JsonObject();
        o.addProperty("version", VERSION);
        o.addProperty("seed", Long.toString(s.seed));   // as text: a JSON number would lose the low bits of a long
        o.addProperty("near", s.near);
        o.addProperty("areaKm2", s.areaKm2);
        o.addProperty("quadrant", s.quadrant);
        JsonArray x = new JsonArray(), z = new JsonArray();
        for (int i = 0; i < s.xs.length; i++) { x.add(s.xs[i]); z.add(s.zs[i]); }
        o.add("x", x);
        o.add("z", z);
        return new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o);
    }

    static Spec parse(String text) {
        JsonObject o = JsonParser.parseString(text).getAsJsonObject();
        if (o.get("version").getAsInt() != VERSION) throw new IllegalArgumentException("zone file version " + o.get("version"));
        JsonArray x = o.getAsJsonArray("x"), z = o.getAsJsonArray("z");
        if (x.size() != 12 || z.size() != 12) throw new IllegalArgumentException("zone file needs 12 vertices");
        double[] xs = new double[12], zs = new double[12];
        for (int i = 0; i < 12; i++) {
            xs[i] = x.get(i).getAsDouble(); zs[i] = z.get(i).getAsDouble();
            if (!Double.isFinite(xs[i]) || !Double.isFinite(zs[i])) throw new IllegalArgumentException("zone vertex not finite");
        }
        return new Spec(Long.parseLong(o.get("seed").getAsString()), o.get("near").getAsDouble(), o.get("areaKm2").getAsDouble(), o.get("quadrant").getAsInt(), xs, zs);
    }
}
