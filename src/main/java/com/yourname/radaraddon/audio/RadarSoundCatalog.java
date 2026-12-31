package com.yourname.radaraddon.audio;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.random.RandomGenerator;

/** Confined to the decoder. Other namespaces are read only for explicit event aliases. */
public final class RadarSoundCatalog {
    public interface Manifest { InputStream open() throws IOException; }
    public interface Resources {
        InputStream open(String namespace, String path) throws IOException;
        default List<Manifest> manifests(String namespace) throws IOException {
            return List.of(() -> open(namespace, "sounds.json"));
        }
    }
    record Variant(String name, boolean event, int weight, double volume, double pitch, boolean stream, double range) {}
    record Clip(short[] samples, double volume, double pitch, double range, String asset) {}
    private final Resources resources;
    private final RandomGenerator random;
    private final Set<String> loaded = new HashSet<>();
    private final Map<String, List<Variant>> events = new HashMap<>();
    private final Cache effects = new Cache(32 << 20), streams = new Cache(12 << 20);
    static final class Cache extends LinkedHashMap<String, short[]> {
        private final int budget;
        int samples;
        Cache(int bytes) { super(32, .75f, true); budget = bytes/2; }
        void remember(String key, short[] data) {
            if (data.length > budget) return;
            short[] old = put(key, data);
            if (old != null) samples -= old.length;
            samples += data.length;
            var it = values().iterator();
            while (samples > budget || size() > 1024) {
                samples -= it.next().length;
                it.remove();
            }
        }
    }

    RadarSoundCatalog(Resources resources, RandomGenerator random) {
        this.resources = resources;
        this.random = random;
    }
    int cachedSamples() { return effects.samples + streams.samples; }

    private static double number(JsonObject o, String key, double fallback) {
        double v = o.has(key) ? o.get(key).getAsDouble() : fallback;
        if (!Double.isFinite(v) || v <= 0) throw new IllegalArgumentException(key);
        return v;
    }
    private void index(String ns) throws IOException {
        if (!loaded.add(ns)) return;
        for (Manifest manifest : resources.manifests(ns)) {
            try (var reader = new InputStreamReader(manifest.open(), StandardCharsets.UTF_8)) {
                for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                    String id = ns + ":" + entry.getKey();
                    JsonObject event = entry.getValue().getAsJsonObject();
                    List<Variant> variants = events.computeIfAbsent(id, k -> new ArrayList<>());
                    if (event.has("replace") && event.get("replace").getAsBoolean()) variants.clear();
                    if (!event.has("sounds")) continue;
                    for (JsonElement el : event.getAsJsonArray("sounds")) {
                        JsonObject o = el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
                        String name = el.isJsonObject() ? o.get("name").getAsString() : el.getAsString();
                        if (!name.contains(":")) name = "minecraft:" + name;
                        boolean alias = o.has("type") && "event".equals(o.get("type").getAsString());
                        variants.add(new Variant(name, alias, Math.max(1, (int)number(o,"weight",1)),
                                number(o,"volume",1), number(o,"pitch",1),
                                o.has("stream") && o.get("stream").getAsBoolean(), number(o,"attenuation_distance",16)));
                    }
                }
            } catch (RuntimeException e) { throw new IOException("Invalid " + ns + ":sounds.json", e); }
        }
    }

    // A finite shuffle bag per indexed combat event. Preserve relative weights for
    // ordinary resource-pack aliases and never walk another namespace looking for variants.
    private final Map<String,ArrayList<Variant>> bags = new HashMap<>();
    private final Map<String,String> previous = new HashMap<>();

    private Variant next(String event, List<Variant> list) {
        boolean rotate = list.size()>1 && (event.startsWith("radaraddon:chain.")
                || event.startsWith("radaraddon:infantry_") || event.startsWith("radaraddon:assault_whistle")
                || event.startsWith("radaraddon:ui.hitmarker_vehicle") || event.startsWith("radaraddon:armor_hit_")
                || event.startsWith("radaraddon:flyby_") || event.startsWith("radaraddon:hit") || event.startsWith("radaraddon:cannon_mix."));
        ArrayList<Variant> bag = null;
        if (rotate) {
            bag = bags.computeIfAbsent(event,k->new ArrayList<>());
            if (bag.isEmpty()) bag.addAll(list);
            list = bag;
        }
        String avoid = rotate && list.size()>1 ? previous.get(event) : null;
        long total = 0;
        for (Variant v : list) if (!v.name.equals(avoid)) total += v.weight;
        if (total==0) return bag.remove(0);
        long index = random.nextLong(total);
        for (int i=0; i<list.size(); i++) {
            Variant v = list.get(i);
            if (v.name.equals(avoid) || (index-=v.weight)>=0) continue;
            if (rotate) { previous.put(event,v.name); bag.remove(i); }
            return v;
        }
        throw new IllegalStateException("Empty sound distribution");
    }

    Variant choose(String event) throws IOException {
        double gain = 1, pitch = 1;
        boolean stream = false;
        for (int depth = 0; depth < 16; depth++) {
            index(event.substring(0, event.indexOf(':')));
            var list = events.get(event);
            if (list == null || list.isEmpty()) throw new IOException("Missing event " + event);
            Variant v = next(event,list);
            gain *= v.volume;
            pitch *= v.pitch;
            stream |= v.stream;
            if (!v.event) return new Variant(v.name,false,1,gain,pitch,stream,v.range);
            event = v.name;
        }
        throw new IOException("Cyclic sound alias " + event);
    }

    // Six zero-byte placeholders in the original pack. A resource pack can supply the real clip.
    private static String substitute(String path) {
        return switch (path) {
            case "auto_cannon_fire" -> "new_autocannon_fire";
            case "cannon_fire" -> "naval_cannon_fire";
            case "emp_pulse" -> "stalker.alert_pulse";
            case "missile_launch" -> "missilelaunch";
            case "missile_explode" -> "new_rocket_explode";
            case "shell_explode" -> "new_mortar_explode2";
            default -> null;
        };
    }

    private final Set<String> broken = new HashSet<>(), warned = new HashSet<>();
    Clip load(String path, boolean wav) throws IOException {
        String fallback = wav ? null : substitute(path);
        if (fallback == null) return read(path, wav);
        try {
            if (!broken.contains(path)) return read(path, false);
        } catch (IOException ex) {
            // Keep valid CBC aliases selectable even if a local placeholder failed.
            var variants = events.get("radaraddon:" + path);
            if (variants == null || variants.size() == 1) broken.add(path);
            if (warned.add(path)) System.getLogger("radaraddon.audio").log(System.Logger.Level.WARNING,
                    "Using " + fallback + " for " + path + " (" + ex.getMessage() + ")");
        }
        return read(fallback, false);
    }

    private Clip read(String path, boolean wav) throws IOException {
        Variant v = wav ? new Variant("radaraddon:" + path, false, 1, 1, 1, false, 0)
                : choose("radaraddon:" + path);
        String key = v.name + (wav ? ".wav" : ".ogg");
        Cache cache = v.stream ? streams : effects;
        short[] samples = cache.get(key);
        if (samples == null) {
            int split = key.indexOf(':');
            try (var input = resources.open(key.substring(0,split), "sounds/" + key.substring(split+1))) {
                samples = OggPcmDecoder.decode(input, wav);
                cache.remember(key, samples);
            }
        }
        return new Clip(samples, v.volume, v.pitch, v.range, key);
    }
}
