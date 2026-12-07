package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoQuad;

/** Renderer-owned scratch. Uses GeckoLib 4.7's exact transform and vertex attributes. */
public final class GearVertexWriter {
    private final Vector4f point = new Vector4f();

    public void write(GeoQuad quad, Matrix4f pose, Vector3f normal, VertexConsumer buffer,
                      int light, int overlay, float red, float green, float blue, float alpha) {
        for (var vertex : quad.vertices()) {
            var position = vertex.position();
            pose.transform(point.set(position.x(), position.y(), position.z(), 1f));
            buffer.vertex(point.x(), point.y(), point.z(), red, green, blue, alpha,
                    vertex.texU(), vertex.texV(), overlay, light, normal.x(), normal.y(), normal.z());
        }
    }
}
