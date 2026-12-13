package com.yourname.radaraddon.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.inventory.InventoryMenu;

import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * 按精修大纲转：底座不动，可水平旋转只偏航，它里面的可俯仰再俯仰。
 * 重机炮炮管接在炮口上，跟俯仰走。方块模型坐标到不了那一截，所以在这里平移着画。
 */
public final class RcwsGroupedModel {

    private static final String YAW_NAME = "可水平旋转";
    private static final String PITCH_NAME = "可俯仰";
    /** 炮口 (8,23,-16)，炮管尾 (8,7,16)，差 (0,16,-32) 像素。 */
    private static final float BARREL_X = 0.0F;
    private static final float BARREL_Y = 1.0F;
    private static final float BARREL_Z = -2.0F;

    private static RcwsGroupedModel mg;
    private static RcwsGroupedModel heavy;
    private static RcwsGroupedModel pod;
    private static RcwsGroupedModel legacy;
    private static boolean mgFailed;
    private static boolean heavyFailed;
    private static boolean podFailed;
    private static boolean legacyFailed;

    private final BakedModel fixed;
    private final BakedModel yawParts;
    private final BakedModel pitchParts;
    private final BakedModel barrel;
    private final float yawX;
    private final float yawY;
    private final float yawZ;
    private final float pitchX;
    private final float pitchY;
    private final float pitchZ;

    private RcwsGroupedModel(BakedModel fixed, BakedModel yawParts, BakedModel pitchParts, BakedModel barrel,
                             float yawX, float yawY, float yawZ, float pitchX, float pitchY, float pitchZ) {
        this.fixed = fixed;
        this.yawParts = yawParts;
        this.pitchParts = pitchParts;
        this.barrel = barrel;
        this.yawX = yawX;
        this.yawY = yawY;
        this.yawZ = yawZ;
        this.pitchX = pitchX;
        this.pitchY = pitchY;
        this.pitchZ = pitchZ;
    }

    public static RcwsGroupedModel get(boolean heavyStation) {
        if (heavyStation) {
            if (heavy == null && !heavyFailed) {
                heavy = load("models/custom/rcws_heavy.bbmodel",
                        "radaraddon:block/zhong_xing_ji_pao_wu_qi_zhan_", true);
                heavyFailed = heavy == null;
            }
            return heavy;
        }
        if (mg == null && !mgFailed) {
            mg = load("models/custom/rcws_mg.bbmodel",
                    "radaraddon:block/yao_kong_wu_qi_zhan_zhong_zhi_lu_se_", false);
            mgFailed = mg == null;
        }
        return mg;
    }

    /** 吊舱：底座不动，YAW 只偏航，里面的机炮和炮管一起俯仰。 */
    public static RcwsGroupedModel gunPod() {
        if (pod == null && !podFailed) {
            pod = loadPod();
            podFailed = pod == null;
        }
        return pod;
    }

    /** Keep the existing type-1 green model, including its own gun trunnion and texture. */
    public static RcwsGroupedModel legacyGreen() {
        if (legacy == null && !legacyFailed) {
            legacy = loadLegacy();
            legacyFailed = legacy == null;
        }
        return legacy;
    }

    private static RcwsGroupedModel loadLegacy() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getResourceManager() == null) return null;
        try {
            JsonObject root = readJson("models/custom/yao_kong_wu_qi_zhan__xing_lu_se_.json");
            JsonArray[] parts = legacyParts(root);
            if (parts == null) return null;
            Function<Material, TextureAtlasSprite> sprites = mat -> mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                    .apply(mat.texture());
            RcwsPartBaker baker = new RcwsPartBaker(sprites);
            String texture = "radaraddon:block/yao_kong_wu_qi_zhan__xing_lu_se_";
            BakedModel fixed = bake(baker, sprites, texture, parts[0], "legacy_rcws_fixed");
            BakedModel yaw = bake(baker, sprites, texture, parts[1], "legacy_rcws_yaw");
            BakedModel pitch = bake(baker, sprites, texture, parts[2], "legacy_rcws_pitch");
            if (fixed == null || yaw == null || pitch == null) return null;
            float[] yp = com.yourname.radaraddon.rcws.RcwsMountPose.yawPivot(false);
            float[] pp = com.yourname.radaraddon.rcws.RcwsMountPose.legacyPitchPivot();
            return new RcwsGroupedModel(fixed, yaw, pitch, null, yp[0], yp[1], yp[2], pp[0], pp[1], pp[2]);
        } catch (RuntimeException failure) {
            RadarAddonMod.LOGGER.warn("[rcws] Type-1 green grouped model could not be loaded", failure);
            return null;
        }
    }

    /** Each original element occurs exactly once; preserve geometry, rotations and UVs verbatim. */
    static JsonArray[] legacyParts(JsonObject root) {
        if (root == null) return null;
        JsonArray elements = root.getAsJsonArray("elements");
        JsonArray groups = root.getAsJsonArray("groups");
        if (elements == null || groups == null) return null;
        JsonArray[] parts = {new JsonArray(), new JsonArray(), new JsonArray()};
        boolean[] seen = new boolean[elements.size()];
        for (JsonElement node : groups) {
            if (!walkLegacy(node, elements, parts, seen, 0)) return null;
        }
        for (boolean present : seen) if (!present) return null;
        return parts;
    }

    private static boolean walkLegacy(JsonElement node, JsonArray elements, JsonArray[] parts, boolean[] seen, int bucket) {
        if (node == null || node.isJsonNull()) return false;
        if (node.isJsonPrimitive() && node.getAsJsonPrimitive().isNumber()) {
            int index = node.getAsInt();
            if (index < 0 || index >= elements.size() || seen[index] || !elements.get(index).isJsonObject()) return false;
            seen[index] = true;
            JsonObject cube = elements.get(index).getAsJsonObject().deepCopy();
            JsonObject faces = cube.getAsJsonObject("faces");
            if (faces == null) return false;
            for (Map.Entry<String, JsonElement> face : faces.entrySet()) {
                if (!face.getValue().isJsonObject()) return false;
                face.getValue().getAsJsonObject().addProperty("texture", "#0");
            }
            parts[bucket].add(cube);
            return true;
        }
        if (!node.isJsonObject()) return false;
        JsonObject group = node.getAsJsonObject();
        if (group.has("name")) {
            String name = group.get("name").getAsString();
            if ("底部".equals(name)) bucket = 0;
            else if ("支座".equals(name)) bucket = 1;
            else if ("枪".equals(name)) bucket = 2;
        }
        JsonArray children = group.getAsJsonArray("children");
        if (children == null) return false;
        for (JsonElement child : children) {
            if (!walkLegacy(child, elements, parts, seen, bucket)) return false;
        }
        return true;
    }

    public void render(PoseStack pose, MultiBufferSource buffer, int light, float yawDelta, float pitch) {
        draw(fixed, pose, buffer, light);
        pose.pushPose();
        pose.translate(yawX, yawY, yawZ);
        pose.mulPose(Axis.YP.rotationDegrees(-yawDelta));
        pose.translate(-yawX, -yawY, -yawZ);
        draw(yawParts, pose, buffer, light);
        pose.pushPose();
        pose.translate(pitchX, pitchY, pitchZ);
        pose.mulPose(Axis.XP.rotationDegrees(-pitch));
        pose.translate(-pitchX, -pitchY, -pitchZ);
        draw(pitchParts, pose, buffer, light);
        if (barrel != null) {
            pose.translate(BARREL_X, BARREL_Y, BARREL_Z);
            draw(barrel, pose, buffer, light);
        }
        pose.popPose();
        pose.popPose();
    }

    private static void draw(BakedModel model, PoseStack pose, MultiBufferSource buffer, int light) {
        if (model == null) return;
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(
                pose.last(), buffer.getBuffer(RenderType.cutout()), null, model,
                1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY);
    }

    private static RcwsGroupedModel load(String modelPath, String texture, boolean withBarrel) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getResourceManager() == null) return null;
        try {
            JsonObject root = readJson(modelPath);
            if (root == null) return null;
            JsonArray elements = root.getAsJsonArray("elements");
            JsonArray groups = root.getAsJsonArray("groups");
            JsonArray outliner = root.getAsJsonArray("outliner");
            if (elements == null || groups == null || outliner == null) return null;
            float uvWidth = 128.0F;
            float uvHeight = 128.0F;
            JsonArray textures = root.getAsJsonArray("textures");
            if (textures != null && textures.size() > 0 && textures.get(0).isJsonObject()) {
                JsonObject tex = textures.get(0).getAsJsonObject();
                if (tex.has("uv_width")) uvWidth = tex.get("uv_width").getAsFloat();
                if (tex.has("uv_height")) uvHeight = tex.get("uv_height").getAsFloat();
            }
            Map<String, JsonObject> elementsById = new HashMap<>();
            for (JsonElement element : elements) {
                if (!element.isJsonObject()) continue;
                JsonObject cube = element.getAsJsonObject();
                if (cube.has("uuid")) elementsById.put(cube.get("uuid").getAsString(), cube);
            }
            Map<String, JsonObject> groupsById = new HashMap<>();
            for (JsonElement element : groups) {
                if (!element.isJsonObject()) continue;
                JsonObject group = element.getAsJsonObject();
                if (group.has("uuid")) groupsById.put(group.get("uuid").getAsString(), group);
            }
            JsonArray fixed = new JsonArray();
            JsonArray yaw = new JsonArray();
            JsonArray pitch = new JsonArray();
            for (JsonElement node : outliner) {
                walk(node, elementsById, groupsById, fixed, yaw, pitch, 0, uvWidth, uvHeight);
            }
            float[] yawPivot = com.yourname.radaraddon.rcws.RcwsMountPose.yawPivot(withBarrel);
            float[] pitchPivot = com.yourname.radaraddon.rcws.RcwsMountPose.pitchPivot(withBarrel);
            Function<Material, TextureAtlasSprite> sprites = mat -> mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                    .apply(mat.texture());
            RcwsPartBaker baker = new RcwsPartBaker(sprites);
            BakedModel fixedModel = bake(baker, sprites, texture, fixed, "rcws_fixed");
            BakedModel yawModel = bake(baker, sprites, texture, yaw, "rcws_yaw");
            BakedModel pitchModel = bake(baker, sprites, texture, pitch, "rcws_pitch");
            if (fixedModel == null && yawModel == null && pitchModel == null) return null;
            BakedModel barrel = null;
            if (withBarrel) {
                barrel = loadBarrel(baker, sprites);
            }
            return new RcwsGroupedModel(fixedModel, yawModel, pitchModel, barrel,
                    yawPivot[0], yawPivot[1], yawPivot[2], pitchPivot[0], pitchPivot[1], pitchPivot[2]);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[rcws] 分组模型没载入，改画整块静态模型: {}", t.toString());
            return null;
        }
    }

    /** 方块模型已经分好组。组原点不是转轴，转轴用转台中心和炮管耳轴。 */
    private static RcwsGroupedModel loadPod() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getResourceManager() == null) return null;
        try {
            JsonObject root = readJson("models/custom/ji_pao_diao_cang_.json");
            if (root == null) return null;
            JsonArray elements = root.getAsJsonArray("elements");
            JsonArray groups = root.getAsJsonArray("groups");
            if (elements == null || groups == null) return null;
            JsonArray fixed = new JsonArray();
            JsonArray yaw = new JsonArray();
            JsonArray pitch = new JsonArray();
            for (JsonElement node : groups) {
                walkJava(node, elements, fixed, yaw, pitch, 0);
            }
            if (yaw.size() == 0 || pitch.size() == 0) return null;
            float[] yawPivot = com.yourname.radaraddon.rcws.RcwsMountPose.podYawPivot();
            float[] pitchPivot = com.yourname.radaraddon.rcws.RcwsMountPose.podPitchPivot();
            Function<Material, TextureAtlasSprite> sprites = mat -> mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                    .apply(mat.texture());
            RcwsPartBaker baker = new RcwsPartBaker(sprites);
            String texture = "radaraddon:block/ji_pao_diao_cang_";
            BakedModel fixedModel = bake(baker, sprites, texture, fixed, "pod_fixed");
            BakedModel yawModel = bake(baker, sprites, texture, yaw, "pod_yaw");
            BakedModel pitchModel = bake(baker, sprites, texture, pitch, "pod_pitch");
            if (yawModel == null || pitchModel == null) return null;
            return new RcwsGroupedModel(fixedModel, yawModel, pitchModel, null,
                    yawPivot[0], yawPivot[1], yawPivot[2], pitchPivot[0], pitchPivot[1], pitchPivot[2]);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[rcws] 吊舱分组模型没载入，改画整块静态模型: {}", t.toString());
            return null;
        }
    }

    private static void walkJava(JsonElement node, JsonArray elements,
                                 JsonArray fixed, JsonArray yaw, JsonArray pitch, int bucket) {
        if (node == null || node.isJsonNull()) return;
        if (node.isJsonPrimitive() && node.getAsJsonPrimitive().isNumber()) {
            int index = node.getAsInt();
            if (index < 0 || index >= elements.size() || !elements.get(index).isJsonObject()) return;
            JsonObject cube = elements.get(index).getAsJsonObject().deepCopy();
            if (bucket == 2) pitch.add(cube);
            else if (bucket == 1) yaw.add(cube);
            else fixed.add(cube);
            return;
        }
        if (!node.isJsonObject()) return;
        JsonObject group = node.getAsJsonObject();
        int next = bucket;
        if (group.has("name")) {
            String name = group.get("name").getAsString();
            if ("YAW".equals(name)) next = 1;
            else if (name.contains("PITCH") || "炮管".equals(name)) next = 2;
            else if ("底座".equals(name)) next = 0;
        }
        JsonArray children = group.getAsJsonArray("children");
        if (children == null) return;
        for (JsonElement child : children) {
            walkJava(child, elements, fixed, yaw, pitch, next);
        }
    }

    private static void walk(JsonElement node, Map<String, JsonObject> elementsById, Map<String, JsonObject> groupsById,
                             JsonArray fixed, JsonArray yaw, JsonArray pitch,
                             int bucket, float uvWidth, float uvHeight) {
        if (node == null || node.isJsonNull()) return;
        if (node.isJsonPrimitive()) {
            JsonObject cube = elementsById.get(node.getAsString());
            if (cube == null) return;
            JsonObject converted = convertCube(cube, uvWidth, uvHeight);
            if (converted == null) return;
            if (bucket == 2) pitch.add(converted);
            else if (bucket == 1) yaw.add(converted);
            else fixed.add(converted);
            return;
        }
        if (!node.isJsonObject()) return;
        JsonObject outline = node.getAsJsonObject();
        int next = bucket;
        if (outline.has("uuid")) {
            JsonObject group = groupsById.get(outline.get("uuid").getAsString());
            if (group != null && group.has("name")) {
                String name = group.get("name").getAsString();
                if (YAW_NAME.equals(name)) {
                    next = 1;
                } else if (PITCH_NAME.equals(name)) {
                    next = 2;
                }
            }
        }
        JsonArray children = outline.getAsJsonArray("children");
        if (children == null) return;
        for (JsonElement child : children) {
            walk(child, elementsById, groupsById, fixed, yaw, pitch, next, uvWidth, uvHeight);
        }
    }

    private static JsonObject convertCube(JsonObject cube, float uvWidth, float uvHeight) {
        if (!cube.has("from") || !cube.has("to") || !cube.has("faces")) return null;
        JsonObject out = new JsonObject();
        out.add("from", cube.get("from"));
        out.add("to", cube.get("to"));
        if (cube.has("rotation") && cube.get("rotation").isJsonArray() && cube.has("origin")) {
            JsonArray rot = cube.getAsJsonArray("rotation");
            if (rot.size() >= 3) {
                int axis = -1;
                float angle = 0.0F;
                for (int i = 0; i < 3; i++) {
                    float value = rot.get(i).getAsFloat();
                    if (Math.abs(value) > 0.01F) {
                        if (axis >= 0) return null;
                        axis = i;
                        angle = value;
                    }
                }
                if (axis >= 0) {
                    JsonObject rotation = new JsonObject();
                    rotation.addProperty("angle", angle);
                    rotation.addProperty("axis", axis == 0 ? "x" : (axis == 1 ? "y" : "z"));
                    rotation.add("origin", cube.get("origin"));
                    out.add("rotation", rotation);
                }
            }
        }
        JsonObject facesIn = cube.getAsJsonObject("faces");
        JsonObject facesOut = new JsonObject();
        String[] names = {"north", "east", "south", "west", "up", "down"};
        for (String name : names) {
            if (!facesIn.has(name) || !facesIn.get(name).isJsonObject()) continue;
            JsonObject face = facesIn.getAsJsonObject(name);
            if (!face.has("uv") || !face.get("uv").isJsonArray()) continue;
            JsonArray uv = face.getAsJsonArray("uv");
            if (uv.size() < 4) continue;
            JsonArray scaled = new JsonArray();
            scaled.add(uv.get(0).getAsFloat() * 16.0F / uvWidth);
            scaled.add(uv.get(1).getAsFloat() * 16.0F / uvHeight);
            scaled.add(uv.get(2).getAsFloat() * 16.0F / uvWidth);
            scaled.add(uv.get(3).getAsFloat() * 16.0F / uvHeight);
            JsonObject faceOut = new JsonObject();
            faceOut.add("uv", scaled);
            faceOut.addProperty("texture", "#0");
            facesOut.add(name, faceOut);
        }
        if (facesOut.size() == 0) return null;
        out.add("faces", facesOut);
        return out;
    }

    private static BakedModel loadBarrel(RcwsPartBaker baker, Function<Material, TextureAtlasSprite> sprites) {
        JsonObject root = readJson("models/custom/zhong_xing_ji_pao_wu_qi_zhan_pao_guan_.json");
        if (root == null || !root.has("elements")) return null;
        return bake(baker, sprites, "radaraddon:block/zhong_xing_ji_pao_wu_qi_zhan_pao_guan_",
                root.getAsJsonArray("elements"), "rcws_barrel");
    }

    private static BakedModel bake(RcwsPartBaker baker, Function<Material, TextureAtlasSprite> sprites,
                                   String texture, JsonArray elements, String name) {
        if (elements == null || elements.size() == 0) return null;
        JsonObject model = new JsonObject();
        JsonObject tex = new JsonObject();
        tex.addProperty("particle", texture);
        tex.addProperty("0", texture);
        model.add("textures", tex);
        model.add("elements", elements);
        BlockModel parsed = BlockModel.fromStream(new StringReader(model.toString()));
        return parsed.bake(baker, sprites, BlockModelRotation.X0_Y0,
                new ResourceLocation(RadarAddonMod.MOD_ID, name));
    }

    private static JsonObject readJson(String path) {
        Minecraft mc = Minecraft.getInstance();
        Optional<Resource> found = mc.getResourceManager().getResource(new ResourceLocation(RadarAddonMod.MOD_ID, path));
        if (found.isEmpty()) return null;
        try (InputStreamReader reader = new InputStreamReader(found.get().open(), StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Throwable t) {
            return null;
        }
    }
}

