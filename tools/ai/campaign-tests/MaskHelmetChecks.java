package com.yourname.radaraddon.fleet.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierOutfit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Mapped game classpath, source root. Compare emitted UVs, vertices, normals and final poses. */
public final class MaskHelmetChecks implements VertexConsumer {
    private static final Gson GSON = new Gson();
    private static final PoseStack POSE = new PoseStack();
    private static int cases, clearances;
    private static final List<List<float[]>> masks = new ArrayList<>();
    private final List<float[]> points = new ArrayList<>();

    private static JsonObject load(String id) throws Exception {
        var path = Path.of("src/main/resources/assets/radaraddon/sam_models/" + id + ".json");
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonArray("nodes").get(0).getAsJsonObject();
    }

    private static JsonObject bone(JsonObject node, String name) {
        if (node.get("name").getAsString().equals(name)) return node;
        for (var child : node.getAsJsonArray("children")) {
            var found = bone(child.getAsJsonObject(), name);
            if (found != null) return found;
        }
        return null;
    }

    private static SamNode prepared(JsonObject data, boolean fit) {
        var node = new SamNode(data);
        node.indexSoldier(0);
        node.soldierLod(SoldierLod.EDGE, fit ? SamMaskedHelmet::fit : null);
        return node;
    }

    private void compare(MaskHelmetChecks reference, String label) {
        if (!POSE.clear() || reference.points.isEmpty() || points.size() != reference.points.size())
            throw new AssertionError(label + " vertices " + points.size() + " expected " + reference.points.size());
        for (int i = 0; i < points.size(); i++)
            for (int j = 0; j < 8; j++)
                if (Math.abs(points.get(i)[j] - reference.points.get(i)[j]) > 1e-6)
                    throw new AssertionError(label + " vertex " + i + " field " + j);
        cases++;
    }

    // The wardrobe exports closed axis-aligned boxes. Test each mask quad against each whole box.
    private static List<float[]> bounds(JsonArray quads, int facesPerBox, float offsetY) {
        List<float[]> boxes = new ArrayList<>();
        for (int i = 0; i < quads.size(); i += facesPerBox) {
            float[] box = {100,100,100,-100,-100,-100};
            for (int j = i; j < i+facesPerBox; j++) {
                var face = quads.get(j).getAsJsonArray();
                for (int k = 0; k < 32; k += 8) for (int a = 0; a < 3; a++) {
                    float px = 16 * face.get(k+a).getAsFloat() + (a == 1 ? offsetY : 0);
                    box[a] = Math.min(box[a], px);
                    box[3+a] = Math.max(box[3+a], px);
                }
            }
            boxes.add(box);
        }
        return boxes;
    }

    private static void clearance(String id, int lod, JsonObject data) {
        var hat = bounds(bone(data,"hat").getAsJsonArray("q"), 6, -24);
        for (float[] box : hat) for (float[] face : masks.get(lod)) {
            boolean clear = false;
            for (int a = 0; a < 3; a++)
                if (box[3+a] + .001f < face[a] || face[3+a] + .001f < box[a]) clear = true;
            if (!clear) throw new AssertionError(id + " at LOD " + lod + " intersects " + Arrays.toString(face));
            clearances++;
        }
    }

    private static void face(String id, boolean legacy) throws Exception {
        // Rig action files contain tracks only: the hold model supplies the actual mesh.
        var data = load(id.replace("_rigs_aim", "_rigs_hold"));
        var clip = prepared(load(id), false);
        var shared = prepared(data, false);
        var normal = prepared(data, false);
        var nose = bone(data, "nose");
        if (nose.getAsJsonArray("q").size() != 6) throw new AssertionError(id + " missing nose");
        nose.add("q", new JsonArray());
        var covered = prepared(data, false);
        for (int lod = 0; lod < 3; lod++) clearance(id, lod, data);
        float[] from = new float[shared.soldierCount() * 9];
        clip.sampleSoldier(.12f, new float[3], from);
        // Body-only fallback including throws, original face + weapon pass, and legacy clip blend.
        int[] uncoveredSize = new int[3];
        for (int lod = 0; lod < 3; lod++) for (boolean on : new boolean[]{false, true, false}) {
            var ref = on ? covered : normal;
            float[] a = new float[from.length], b = new float[from.length];
            clip.sampleSoldier(.42f, new float[3], a);
            clip.sampleSoldier(.42f, new float[3], b);
            for (int first : new int[]{0, shared.findSoldier("weapon")}) {
                if (first < 0) throw new AssertionError(id + " weapon");
                var actual = new MaskHelmetChecks();
                var expected = new MaskHelmetChecks();
                shared.drawSoldierArray(POSE, actual, 0, 0, lod, a, shared, first, on);
                ref.drawSoldierArray(POSE, expected, 0, 0, lod, b, ref, first);
                actual.compare(expected, id);
                if (first == 0) {
                    if (!on) uncoveredSize[lod] = actual.points.size();
                    else if (uncoveredSize[lod] - actual.points.size() != 24)
                        throw new AssertionError(id + " expected exactly six nose faces");
                }
            }
            if (legacy) {
                var actual = new MaskHelmetChecks();
                var expected = new MaskHelmetChecks();
                shared.drawSoldierBlend(POSE, actual, 0, 0, .42f, lod, new float[3], from, .35f, a, true, on);
                ref.drawSoldierBlend(POSE, expected, 0, 0, .42f, lod, new float[3], from, .35f, b, true, false);
                actual.compare(expected, id + " blend");
            }
            if (!Arrays.equals(a,b)) throw new AssertionError(id + " changed pose");
        }
    }

    // Fixed fixture indices are intentionally independent of the runtime spatial classifier.
    private static void fittedReference(JsonObject data, String id) {
        Set<Integer> stowed = switch (id) {
            case "grove", "cloud", "frost" -> Set.of(7,8,10,12);
            case "clay" -> Set.of(7,8,9,11,13);
            case "drift" -> Set.of(5,10,14,15,16);
            case "dusk" -> Set.of(7,8,15,20,24,25,26);
            case "echo" -> Set.of(19,24,28,29,30);
            case "moss" -> Set.of(19,24);
            case "ridge" -> Set.of(14,16);
            case "grove_lite", "cloud_lite", "frost_lite", "clay_lite", "dusk_lite", "far" -> Set.of(5,6);
            default -> Set.of();
        };
        var hat = bone(data, "hat");
        var raw = hat.getAsJsonArray("q");
        var expected = new JsonArray();
        for (int i = 0; i < raw.size(); i++) {
            if (stowed.contains(i / 6)) continue;
            float[] face = GSON.fromJson(raw.get(i), float[].class);
            if ((id.equals("moss") && Set.of(9,12,15).contains(i / 6)) ||
                    (id.equals("ridge") && Set.of(4,7,10).contains(i / 6))) {
                for (int k = 1; k < 32; k += 8) face[k] += .27f / 16;
            }
            float[] original = face.clone();
            for (int k = 0; k < 32; k += 8) {
                float x = Math.abs(original[k]) * 16;
                if (Math.abs(x - 3.9775f) > .0001f && Math.abs(x - 3.8925f) > .0001f) continue;
                int other = k == 0 || k == 16 ? k + 8 : k - 8;
                float span = Math.abs(original[other]) * 16 - x;
                if (span > 0) face[k+3] += (original[other+3] - face[k+3]) * (4.105f - x) / span;
                face[k] = Math.copySign(4.105f / 16, face[k]);
            }
            if (id.startsWith("soldier_para") && i < 6) {
                for (int k = 0; k < 32; k += 8) {
                    if (face[k + 1] > 1.5f) continue;
                    face[k + 1] = (24 + 6.42f) / 16;
                    if (i < 4) face[k + 4] = 8f / 64 + (10f / 64) * ((2.195f - face[k + 1]) / (2.195f - 1.48f));
                }
            }
            expected.add(GSON.toJsonTree(face));
        }
        hat.add("q", expected);
    }

    private static void outfit(String id, int lod) throws Exception {
        var data = load(id.startsWith("soldier_") ? id : "dress_" + id);
        var shared = prepared(data, true);
        var normal = prepared(data, false);
        fittedReference(data, id);
        clearance(id, lod, data);
        var covered = prepared(data, false);
        var rig = prepared(load(id.equals("soldier_para_uniform") ? "soldier_rifle_hold" : "soldier_rifle_rigs_hold"),false);
        if (!rig.sameSkeleton(shared)) throw new AssertionError(id + " skeleton");
        float[] frame = new float[rig.soldierCount() * 9];
        rig.sampleSoldier(.37f, new float[3], frame);
        for (boolean on : new boolean[]{false, true, false}) {
            var actual = new MaskHelmetChecks();
            var expected = new MaskHelmetChecks();
            rig.drawSoldierArray(POSE, actual, 0, 0, lod, frame, shared, 0, on);
            rig.drawSoldierArray(POSE, expected, 0, 0, lod, frame, on ? covered : normal, 0);
            actual.compare(expected, id);
        }
    }

    public static void main(String[] args) throws Exception {
        var all = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/radaraddon/sam_models/gas_mask.json")));
        var layers = all.getAsJsonObject().getAsJsonArray("nodes");
        for (int i = 0; i < 3; i++) masks.add(bounds(layers.get(i).getAsJsonObject().getAsJsonArray("q"), 1, 0));
        for (String kind : List.of("lmg","rifle","sniper","rpg","verba"))
            for (String anim : List.of("_rigs_hold","_hold","_rigs_aim","_aim"))
                face("soldier_" + kind + anim, !anim.startsWith("_rigs"));
        for (int i = 0; i < SoldierOutfit.COUNT; i++) {
            outfit(SoldierOutfit.name(i), 0);
            outfit(SoldierOutfit.name(i) + "_lite", 1);
        }
        outfit("far", 2);
        for (int lod = 0; lod <= 1; lod++) {
            outfit("soldier_para_uniform", lod);
            outfit("soldier_para_uniform_rig", lod);
        }
        System.out.println("MaskHelmetChecks PASS " + cases + " off/on/off comparisons, " + clearances + " face/helmet clearances");
    }

    @Override public void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int overlay,int light,float nx,float ny,float nz) {
        if (!Float.isFinite(x+y+z+u+v+nx+ny+nz) || u<0 || u>1 || v<0 || v>1)
            throw new AssertionError("invalid vertex");
        points.add(new float[]{x,y,z,u,v,nx,ny,nz});
    }
    @Override public VertexConsumer vertex(double x,double y,double z){throw new AssertionError();}
    @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
    @Override public VertexConsumer uv(float u,float v){return this;}
    @Override public VertexConsumer overlayCoords(int u,int v){return this;}
    @Override public VertexConsumer uv2(int u,int v){return this;}
    @Override public VertexConsumer normal(float x,float y,float z){return this;}
    @Override public void endVertex(){}
    @Override public void defaultColor(int r,int g,int b,int a){}
    @Override public void unsetDefaultColor(){}
}
