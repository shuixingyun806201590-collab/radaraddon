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
    private CompletableFuture<NativeImage> task;
    String source = "", product = "";
    boolean concept, fallback, nuclear;
    TechProjection drawing;
    ResourceLocation texture;

    private TechBlueprintAtlas(String key) { this.key = key; }

    private static Minecraft prepare() {
        Minecraft mc = Minecraft.getInstance();
        BakedModel missing = mc.getModelManager().getMissingModel();
        if (generation != missing) {
            for (var cached : CACHE.values()) mc.getTextureManager().release(cached.texture);
            CACHE.clear();
            generation = missing;
            lastNode = null;
            if (pending!=null) pending.task.thenAccept(NativeImage::close);
            last = pending = null;
        }
        if (pending != null && pending.task.isDone()) {
            pending.upload(mc);
            CACHE.put(pending.key, pending);
            pending = null;
            if (CACHE.size() > 5) {
                var oldest = CACHE.remove(CACHE.keySet().iterator().next());
                if (last==oldest) { lastNode=null; last=null; }
                mc.getTextureManager().release(oldest.texture);
            }
        }
        return mc;
    }

    static TechBlueprintAtlas get(TechSnapshot.NodeView n) {
        Minecraft mc=prepare();
        if (n==lastNode && last!=null) return last;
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
                    if (entry.special(mc)) break;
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

    private boolean special(Minecraft mc) {
        var fleet = TechBlueprintVertices.fleet(mc,source);
        if (fleet != null) {
            schedule(fleet);
            return true;
        }
        boolean radar = RADARS.contains(source);
        if (source.equals("searam")) {
            var resources = mc.getResourceManager();
            var base = resources.getResource(new ResourceLocation("radaraddon","sam_models/searam_base.json"));
            var yaw = resources.getResource(new ResourceLocation("radaraddon","sam_models/searam_yaw.json"));
            var pitch = resources.getResource(new ResourceLocation("radaraddon","sam_models/searam_pitch.json"));
            if (base.isPresent() && yaw.isPresent() && pitch.isPresent()) {
                schedule(null,base.get(),yaw.get(),pitch.get());
                return true;
            }
        }
        String path = radar ? "models/meshes/"+source+".bbmodel" : "sam_models/"+source+".json";
        var resource = mc.getResourceManager().getResource(new ResourceLocation("radaraddon",path));
        if (resource.isEmpty()) return false;
        schedule(null,resource.get());
        return true;
    }

    // Product cache keys never include ticks, stack size, hover position, labels or player identity.
    static TechBlueprintAtlas product(String subject) {
        Minecraft mc=prepare();
        String key="product|"+subject;
        var hit=CACHE.get(key);
        if (hit!=null || pending!=null) return hit;
        var entry=new TechBlueprintAtlas(key);
        entry.source=subject;
        try {
            if (subject.startsWith("unit/")) {
                String unit=subject.substring(5);
                if (unit.equals("infantry")) entry.schedule(TechBlueprintVertices.infantry(mc));
                else entry.geometry(()->TechBlueprintAssembly.vehicle(unit));
            } else if (subject.startsWith("site/")) {
                String[] parts=subject.split("/");
                int site=Integer.parseInt(parts[1]);
                int x=Integer.parseInt(parts[2]), z=Integer.parseInt(parts[3]), y=Integer.parseInt(parts[4]);
                TechProjection gear=switch(site) {
                    case 1 -> capture(mc,new ResourceLocation("radaraddon","industrial_materials"));
                    case 3 -> capture(mc,new ResourceLocation("radaraddon","barracks_core"));
                    default -> null;
                };
                entry.geometry(()->TechBlueprintAssembly.site(site,x,z,y,gear));
            } else {
                ResourceLocation id=ResourceLocation.tryParse(subject);
                if (id!=null && ForgeRegistries.ITEMS.containsKey(id)) {
                    entry.source=id.getPath();
                    entry.nuclear=NUCLEAR.contains(subject);
                    var model=capture(mc,id);
                    if (model!=null && model.faces()>6) entry.schedule(model);
                    else if (!"radaraddon".equals(id.getNamespace()) || !entry.special(mc)) entry.schedule(model);
                }
            }
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[OKB-07] Cannot sample production model {}",subject,e);
        }
        if (entry.task==null) entry.schedule(null);
        pending=entry;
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
        if (concept && files.length>0 && files[0]!=null) {
            geometry(()->readConcept(files[0]));
            return;
        }
        geometry(()->{
            if (model!=null || files.length==0 || files[0]==null) return model;
            if (RADARS.contains(source)) return readRadar(files[0]);
            return TechBlueprintVertices.mesh(files);
        });
    }

    private void geometry(java.util.concurrent.Callable<TechProjection> sourceModel) {
        task = CompletableFuture.supplyAsync(() -> {
            try {
                var model=sourceModel.call();
                if (model!=null) drawing=model.pixels==null ? model.draw(nuclear) : model;
            } catch (Exception e) {
                RadarAddonMod.LOGGER.warn("[OKB-07] Cannot project {}, drawing reference frame", source, e);
            }
            if (drawing==null) {
                fallback=true;
                drawing=TechProjection.frame().draw(nuclear);
            }
            return pixels(drawing);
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

    // Convert all 655,360 texels off the render thread; GL upload still belongs to Minecraft.
    private static NativeImage pixels(TechProjection drawing) {
        int width = TechProjection.WIDTH, height = TechProjection.HEIGHT;
        var image = new NativeImage(width,height,false);
        for (int y=0; y<height; y++) for (int x=0; x<width; x++) {
            int argb = drawing.pixels[x+y*width];
            image.setPixelRGBA(x,y,(argb&0xff00ff00) | (argb>>16&255) | ((argb&255)<<16));
        }
        drawing.pixels = null;
        return image;
    }

    private void upload(Minecraft mc) {
        var image=task.join();
        task=null;
        ShaderPipelineCompat.aroundTextureUpload(() -> {
            var dynamic = new DynamicTexture(image);
            dynamic.setFilter(true,false);
            texture = mc.getTextureManager().register("okb07",dynamic);
        });
    }
}
