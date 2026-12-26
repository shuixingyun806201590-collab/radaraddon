package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.company.tech.TechSnapshot;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** One CPU job in flight. Capture models and own the bounded texture cache on the render thread. */
final class TechBlueprintAtlas {
    // At most four candidate products per selection, and only one worker job at a time.
    private static final int MAX_CANDIDATES = 4;
    private static final Set<String> INDUSTRY = Set.of("ind_build","ind_tools","ind_freight","ind_control");
    private static final Set<String> RADARS = Set.of("sapfir_23","n001","zhuk_me","n011m_bars","n035_irbis","n036_byelka");
    // These products share the rack terminal body. A missing feature must not bring it back.
    private static final Set<String> TERMINALS = Set.of("search_radar","tracking_radar","sonar","esm",
            "counter_battery_radar","naval_fire_computer","coordinate_designator","missile_warning","limb_station");
    private static final Set<String> NUCLEAR = Set.of("radaraddon:nuclearbombitem","radaraddon:nuclearbombrack",
            "radaraddon:nuclearcruisemissileitem","radaraddon:groundnuclearcruisemissileitem",
            "radaraddon:nuclearcruisemissile","radaraddon:groundnuclearcruisemissile",
            "radaraddon:nuclearcruisemissilerack","radaraddon:naval_nuke_shell");
    private static final LinkedHashMap<String,TechBlueprintAtlas> CACHE = new LinkedHashMap<>(8,.75f,true);
    private static BakedModel generation;
    private static TechBlueprintAtlas pending;
    private static TechSnapshot.NodeView lastNode;
    private static TechBlueprintAtlas last;

    private final String key;
    private CompletableFuture<TechProjection> task;
    String source = "", product = "";
    boolean concept, fallback, nuclear;
    TechProjection drawing;
    ResourceLocation texture;

    private TechBlueprintAtlas(String key) { this.key = key; }

    static TechBlueprintAtlas get(TechSnapshot.NodeView n) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel missing = mc.getModelManager().getMissingModel();
        if (generation != missing) {
            for (var cached : CACHE.values()) mc.getTextureManager().release(cached.texture);
            CACHE.clear();
            generation = missing;
            lastNode = null;
            last = pending = null;
        }
        if (n == lastNode && last != null) return last;
        if (pending != null && pending.task.isDone()) {
            pending.upload(mc);
            CACHE.put(pending.key, pending);
            pending = null;
            if (CACHE.size() > 5) {
                var oldest = CACHE.remove(CACHE.keySet().iterator().next());
                mc.getTextureManager().release(oldest.texture);
            }
        }
        var recipes = TechCatalog.recipesForTech(n.id);
        String key = n.id+"|"+n.iconId+"|"+recipes.hashCode();
        var hit = CACHE.get(key);
        if (hit != null) {
            lastNode = n;
            return last = hit;
        }
        lastNode = null;
        last = null;
        if (pending != null) return null;

        var entry = new TechBlueprintAtlas(key);
        if (INDUSTRY.contains(n.id)) {
            entry.source = n.id;
            entry.concept = true;
            ResourceLocation file = new ResourceLocation("radaraddon","textures/gui/tech_blueprints/"+n.id+".png");
            var resource = mc.getResourceManager().getResource(file);
            entry.schedule(null, resource.orElse(null));
        } else {
            // Prefer a featured 3D unlock, then inventory / block models of the remaining recipes.
            var candidates = new LinkedHashMap<String,String>();
            entry.nuclear = NUCLEAR.contains(n.iconId) || recipes.stream().anyMatch(r -> NUCLEAR.contains(r.outputId()));
            String featured = switch (n.id) {
                case "radar_search" -> "radaraddon:radar_feed";
                case "radar_sonar" -> "radaraddon:ww2_contact_mine";
                case "radar_track" -> "radaraddon:antiairmissilelauncherblock";
                case "radar_nfc" -> "radaraddon:cannonscope_2";
                case "radar_cbr" -> "radaraddon:ground_ew";
                // Both default CBC icons are the same cube. Pin their distinct 3D unlocks.
                case "ecm_gun" -> "radaraddon:airmine_ap_item";
                case "ecm_spec" -> "radaraddon:rap_shell";
                case "dev_heli" -> "radaraddon:quad_modular_engine";
                case "ecm_ciws" -> "radaraddon:searam";
                case "dev_heavy" -> "radaraddon:crane_gantry_base";
                default -> n.iconId;
            };
            // Reference models are illustrations only, never extra factory products.
            if ("ecm_esm".equals(n.id) && "radaraddon:esm".equals(n.iconId)) {
                candidates.put("radaraddon:electronic_jaming_pod","参考图  电子干扰吊舱");
            }
            if ("dev_payload".equals(n.id) && "radaraddon:cluster500_bomb".equals(n.iconId)) {
                candidates.put("radaraddon:pbk500","参考图  PBK-500U");
            }
            for (var r : recipes) if (r.outputId().equals(featured)) candidates.put(r.outputId(),r.name());
            if (!n.iconId.isBlank()) candidates.putIfAbsent(n.iconId,"");
            for (var r : recipes) candidates.put(r.outputId(),r.name());
            int attempts = 0;
            TechProjection simple = null;
            String simpleSource = "", simpleProduct = "";
            for (var candidate : candidates.entrySet()) {
                ResourceLocation item = ResourceLocation.tryParse(candidate.getKey());
                if (item == null || !ForgeRegistries.ITEMS.containsKey(item)) continue;
                if ("radaraddon".equals(item.getNamespace()) && TERMINALS.contains(item.getPath())
                        && TechCatalog.isBuiltin(n.id)) continue;
                if (++attempts > MAX_CANDIDATES) break;
                entry.source = item.getPath();
                entry.product = candidate.getValue();
                try {
                    TechProjection p = capture(mc,item);
                    if (p != null && p.faces() > 6) {
                        entry.schedule(p);
                        break;
                    }
                    if (p != null && (simple == null || p.faces() > simple.faces())) {
                        simple = p;
                        simpleSource = entry.source;
                        simpleProduct = entry.product;
                    }
                    if (!"radaraddon".equals(item.getNamespace())) continue;
                    var fleet = TechBlueprintVertices.fleet(mc,entry.source);
                    if (fleet != null) {
                        entry.schedule(fleet);
                        break;
                    }
                    boolean radar = RADARS.contains(entry.source);
                    if (entry.source.equals("searam")) {
                        var resources = mc.getResourceManager();
                        var base = resources.getResource(new ResourceLocation("radaraddon","sam_models/searam_base.json"));
                        var yaw = resources.getResource(new ResourceLocation("radaraddon","sam_models/searam_yaw.json"));
                        var pitch = resources.getResource(new ResourceLocation("radaraddon","sam_models/searam_pitch.json"));
                        if (base.isPresent() && yaw.isPresent() && pitch.isPresent()) {
                            entry.schedule(null,base.get(),yaw.get(),pitch.get());
                            break;
                        }
                    }
                    if (radar || entry.source.equals("fab9000_umpk") || entry.source.equals("kh32")) {
                        String path = radar ? "models/meshes/"+entry.source+".bbmodel"
                                : "sam_models/"+entry.source+".json";
                        var file = new ResourceLocation("radaraddon",path);
                        var resource = mc.getResourceManager().getResource(file);
                        if (resource.isPresent()) {
                            entry.schedule(null,resource.get());
                            break;
                        }
                    }
                } catch (RuntimeException e) {
                    RadarAddonMod.LOGGER.warn("[OKB-07] Cannot sample {} for {}",item,n.id,e);
                }
            }
            if (entry.task == null) {
                entry.source = simpleSource;
                entry.product = simpleProduct;
                entry.schedule(simple);
            }
        }
        pending = entry;
        return null;
    }

    private static TechProjection capture(Minecraft mc, ResourceLocation id) {
        BakedModel inventory = mc.getModelManager().getModel(new ModelResourceLocation(id,"inventory"));
        TechProjection item = inventory != generation && inventory.isGui3d() ? collect(inventory,null) : null;
        if (item != null && item.faces() > 6) return item;
        if (ForgeRegistries.ITEMS.getValue(id) instanceof BlockItem block) {
            BlockState state = block.getBlock().defaultBlockState();
            BakedModel model = mc.getBlockRenderer().getBlockModel(state);
            if (model != generation && model != inventory) {
                var body = collect(model,state);
                if (body != null && (item == null || body.faces() > item.faces())) return body;
            }
        }
        return item;
    }

    private static TechProjection collect(BakedModel model, BlockState state) {
        var p = new TechProjection();
        RandomSource random = RandomSource.create(42);
        float[] coords = new float[12];
        for (int face = -1; face < 6; face++) {
            random.setSeed(42);
            var side = face < 0 ? null : Direction.from3DDataValue(face);
            for (var quad : model.getQuads(state,side,random,ModelData.EMPTY,null)) {
                int[] raw = quad.getVertices();
                int stride = raw.length / 4;
                if (stride < 3) continue;
                for (int i=0; i<4; i++) for (int axis=0; axis<3; axis++) {
                    coords[i*3+axis] = Float.intBitsToFloat(raw[i*stride+axis])*16;
                }
                p.quad(coords);
            }
        }
        return p.faces() < 2 ? null : p;
    }

    private void schedule(TechProjection model, Resource... files) {
        task = CompletableFuture.supplyAsync(() -> {
            try {
                if (model != null) return model.draw(nuclear);
                if (files.length>0 && files[0] != null) {
                    if (concept) return readConcept(files[0]);
                    if (RADARS.contains(source)) return readRadar(files[0]).draw(nuclear);
                    return TechBlueprintVertices.mesh(files).draw(nuclear);
                }
            } catch (IOException | RuntimeException e) {
                RadarAddonMod.LOGGER.warn("[OKB-07] Cannot project {}, drawing reference frame", source, e);
            }
            fallback = true;
            return TechProjection.frame().draw(nuclear);
        }, Util.backgroundExecutor());
    }

    private static TechProjection readRadar(Resource file) throws IOException {
        TechProjection p = new TechProjection();
        try (var reader = file.openAsReader()) {
            var elements = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements");
            float[] vertices = new float[12];
            for (var element : elements) {
                var mesh = element.getAsJsonObject();
                if (!mesh.has("vertices") || (mesh.has("visibility") && !mesh.get("visibility").getAsBoolean())) continue;
                var positions = mesh.getAsJsonObject("vertices");
                for (var raw : mesh.getAsJsonObject("faces").entrySet()) {
                    var ids = raw.getValue().getAsJsonObject().getAsJsonArray("vertices");
                    if (ids.size() != 4) continue;
                    for (int i=0; i<4; i++) {
                        var xyz = positions.getAsJsonArray(ids.get(i).getAsString());
                        for (int j=0; j<3; j++) vertices[i*3+j] = xyz.get(j).getAsFloat();
                    }
                    p.quad(vertices);
                }
            }
        }
        return p;
    }

    private static TechProjection readConcept(Resource file) throws IOException {
        try (var input = file.open()) {
            var image = ImageIO.read(input);
            if (image == null || image.getWidth()!=1024 || image.getHeight()!=640) throw new IOException("Bad atlas");
            var p = new TechProjection();
            p.pixels = image.getRGB(0,0,1024,640,null,0,1024);
            p.u[1] = 768; p.v[2] = 256;
            for (int y=0; y<640; y++) for (int x=0; x<1024; x++) {
                if (p.pixels[y*1024+x] >>> 24 == 0) continue;
                int view = y >= 256 ? 2 : x >= 768 ? 1 : 0;
                p.w[view] = Math.max(p.w[view],x-p.u[view]+1);
                p.h[view] = Math.max(p.h[view],y-p.v[view]+1);
            }
            for (int i=0; i<3; i++) if (p.w[i]==0 || p.h[i]==0) throw new IOException("Incomplete concept");
            return p;
        }
    }

    private void upload(Minecraft mc) {
        drawing = task.join();
        task = null;
        int width = TechProjection.WIDTH, height = TechProjection.HEIGHT;
        var image = new NativeImage(width,height,false);
        for (int y=0; y<height; y++) for (int x=0; x<width; x++) {
            int argb = drawing.pixels[x+y*width];
            image.setPixelRGBA(x,y,(argb&0xff00ff00) | (argb>>16&255) | ((argb&255)<<16));
        }
        drawing.pixels = null;
        ShaderPipelineCompat.aroundTextureUpload(() -> {
            var dynamic = new DynamicTexture(image);
            dynamic.setFilter(true,false);
            texture = mc.getTextureManager().register("okb07",dynamic);
        });
    }
}
