package com.yourname.radaraddon.client;

import java.util.HashMap;
import java.util.IdentityHashMap;
import net.minecraft.client.Minecraft;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

/** Geometry is baked per bone. No per-instance animation, tint or wheel damage is cached. */
final class GearBoneCache {
    private final BakedGeoModel model;
    private final HashMap<String, GeoBone> lookups = new HashMap<>();
    private final IdentityHashMap<GeoBone, TrackRigidMesh> meshes = new IdentityHashMap<>();
    private int cubes;
    final boolean opaque;

    GearBoneCache(BakedGeoModel model) {
        this.model = model;
        opaque = originalTexture();
    }

    // Only the shipped, fully opaque PNG permits dropping interior and back faces.
    // Bound the read even if a pack supplies a large texture. Once per baked model.
    private static boolean originalTexture() {
        try (var input = Minecraft.getInstance().getResourceManager().open(LandingGearGeoModel.TEXTURE)) {
            byte[] png = input.readNBytes(1076);
            if (png.length != 1075) return false;
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(png);
            return java.util.HexFormat.of().formatHex(digest).equals("c1fd1ce4537bd5a91a5f456bacaafcf914fc1ea77584dbf91ba93801b3309cc0");
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException unavailable) {
            return false;
        }
    }

    GeoBone bone(String name) {
        GeoBone found = lookups.get(name);
        if (found == null && !lookups.containsKey(name)) {
            found = model.getBone(name).orElse(null);
            lookups.put(name, found);
        }
        return found;
    }

    TrackRigidMesh mesh(GeoBone bone) {
        TrackRigidMesh mesh = meshes.get(bone);
        if (mesh != null || meshes.containsKey(bone)) return mesh;
        var parts = bone.getCubes();
        // Shipped models use at most 90 cubes total and 28 on one bone. Do not
        // schedule an unbounded quadratic bake for large replacement models.
        if (parts.isEmpty() || parts.size() > 64 || cubes + parts.size() > 256) return null;
        for (var cube : parts) {
            var size = cube.size();
            if (size.x() == 0 || size.y() == 0 || size.z() == 0) {
                // GeckoLib corrects normals of flat faces after the final transform.
                meshes.put(bone, null);
                return null;
            }
        }
        mesh = new TrackRigidMesh(parts, opaque);
        cubes += parts.size();
        meshes.put(bone, mesh);
        return mesh;
    }
}
