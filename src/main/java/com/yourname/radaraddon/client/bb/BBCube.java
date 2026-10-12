package com.yourname.radaraddon.client.bb;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

public class BBCube extends BBObject implements BBFaceContainer {
    private static final String[] SIDES = {"north", "east", "south", "west", "up", "down"};
    private static final Vector3f[] NORMALS = {
            new Vector3f(0.0F, 0.0F, -1.0F),
            new Vector3f(1.0F, 0.0F, 0.0F),
            new Vector3f(0.0F, 0.0F, 1.0F),
            new Vector3f(-1.0F, 0.0F, 0.0F),
            new Vector3f(0.0F, 1.0F, 0.0F),
            new Vector3f(0.0F, -1.0F, 0.0F)
    };
    private static final int[][] VERTEX_ORDER = {{1, 4, 6, 3}, {0, 1, 3, 2}, {5, 0, 2, 7}, {4, 5, 7, 6}, {4, 1, 0, 5}, {7, 2, 3, 6}};
    public final Vector3f from;
    public final Vector3f to;
    public final int inflate;
    public final List<BBFace> faces;
    private final boolean backfaceCulling;

    public BBCube(JsonObject element, BBModel model) {
        super(element);
        this.from = Utils.parseVector(element, "from");
        this.to = Utils.parseVector(element, "to");
        this.inflate = Utils.getIntElement(element, "inflate");
        this.faces = new LinkedList<>();

        for (int i = 0; i < 6; i++) {
            BBFace.BBVertex[] vertices = new BBFace.BBVertex[4];
            for (int j = 0; j < 4; j++) {
                vertices[j] = new BBFace.BBVertex();
            }
            this.faces.add(new BBFace(vertices));
        }

        Vector3f[] positions = getPositions();

        for (int i = 0; i < 6; i++) {
            int[] order = VERTEX_ORDER[i];
            for (int j = 0; j < 4; j++) {
                BBFace f = this.faces.get(i);
                f.vertices[j].x = positions[order[3 - j]].x();
                f.vertices[j].y = positions[order[3 - j]].y();
                f.vertices[j].z = positions[order[3 - j]].z();
            }
        }

        for (int i = 0; i < 6; i++) {
            for (int j = 0; j < 4; j++) {
                BBFace f = this.faces.get(i);
                f.vertices[j].nx = NORMALS[i].x();
                f.vertices[j].ny = NORMALS[i].y();
                f.vertices[j].nz = NORMALS[i].z();
            }
        }

        double[] u = new double[24];
        double[] v = new double[24];

        for (int i = 0; i < 6; i++) {
            JsonObject faceObject = element.getAsJsonObject("faces").getAsJsonObject(SIDES[i]);
            if (!Utils.isNull(faceObject, "texture")) {
                int id = Utils.getIntElement(faceObject, "texture");
                BBTexture texture = model.getTexture(id);
                BBFace f = this.faces.get(i);
                f.texture = texture;
                float[] uv = new float[4];
                Iterator<JsonElement> uvArray = faceObject.getAsJsonArray("uv").iterator();
                for (int j = 0; j < 4; j++) {
                    uv[j] = uvArray.next().getAsFloat();
                }

                for (int rot = Utils.getIntElement(faceObject, "rotation"); rot > 0; rot -= 90) {
                    roll(u, i);
                    roll(v, i);
                }

                float textureWidth = model.getTextureWidth(texture);
                float textureHeight = model.getTextureHeight(texture);
                f.vertices[0].u = uv[0] / textureWidth;
                f.vertices[0].v = uv[3] / textureHeight;
                f.vertices[1].u = uv[2] / textureWidth;
                f.vertices[1].v = uv[3] / textureHeight;
                f.vertices[2].u = uv[2] / textureWidth;
                f.vertices[2].v = uv[1] / textureHeight;
                f.vertices[3].u = uv[0] / textureWidth;
                f.vertices[3].v = uv[1] / textureHeight;
            }
        }

        for (int ix = this.faces.size() - 1; ix >= 0; ix--) {
            BBFace f = this.faces.get(ix);
            float v0x = f.vertices[1].x - f.vertices[0].x;
            float v0y = f.vertices[1].y - f.vertices[0].y;
            float v0z = f.vertices[1].z - f.vertices[0].z;
            float v1x = f.vertices[2].x - f.vertices[0].x;
            float v1y = f.vertices[2].y - f.vertices[0].y;
            float v1z = f.vertices[2].z - f.vertices[0].z;
            if (f.texture == null || v0x * v1y - v0y * v1x == 0.0F && v0x * v1z - v0z * v1x == 0.0F && v0y * v1z - v0z * v1y == 0.0F) {
                this.faces.remove(ix);
            }
        }

        boolean flat = getVolume() < 0.01F;
        this.backfaceCulling = flat && this.faces.size() > 1;
    }

    private float getVolume() {
        float x2 = Float.MIN_VALUE;
        float y2 = Float.MIN_VALUE;
        float z2 = Float.MIN_VALUE;
        float x1 = Float.MAX_VALUE;
        float y1 = Float.MAX_VALUE;
        float z1 = Float.MAX_VALUE;

        for (BBFace f : this.faces) {
            for (BBFace.BBVertex vert : f.vertices) {
                x1 = Math.min(x1, vert.x);
                y1 = Math.min(y1, vert.y);
                z1 = Math.min(z1, vert.z);
                x2 = Math.max(x2, vert.x);
                y2 = Math.max(y2, vert.y);
                z2 = Math.max(z2, vert.z);
            }
        }

        return (x2 - x1) * (y2 - y1) * (z2 - z1);
    }

    private Vector3f[] getPositions() {
        Vector3f adjustedFrom = new Vector3f(this.from);
        Vector3f adjustedTo = new Vector3f(this.to);
        Vector3f inflateVec = new Vector3f((float) this.inflate, (float) this.inflate, (float) this.inflate);
        adjustedFrom.sub(inflateVec);
        adjustedTo.add(inflateVec);
        adjustedFrom.mul(0.0625F);
        adjustedTo.mul(0.0625F);
        adjustedFrom.sub(this.origin);
        adjustedTo.sub(this.origin);
        return new Vector3f[]{
                new Vector3f(adjustedTo.x(), adjustedTo.y(), adjustedTo.z()),
                new Vector3f(adjustedTo.x(), adjustedTo.y(), adjustedFrom.z()),
                new Vector3f(adjustedTo.x(), adjustedFrom.y(), adjustedTo.z()),
                new Vector3f(adjustedTo.x(), adjustedFrom.y(), adjustedFrom.z()),
                new Vector3f(adjustedFrom.x(), adjustedTo.y(), adjustedFrom.z()),
                new Vector3f(adjustedFrom.x(), adjustedTo.y(), adjustedTo.z()),
                new Vector3f(adjustedFrom.x(), adjustedFrom.y(), adjustedFrom.z()),
                new Vector3f(adjustedFrom.x(), adjustedFrom.y(), adjustedTo.z())
        };
    }

    private void roll(double[] u, int i) {
        double lastU = u[i * 4 + 3];
        for (int j = 3; j > 0; j--) {
            u[i * 4 + j] = u[i * 4 + j - 1];
        }
        u[i * 4] = lastU;
    }

    @Override
    public Iterable<BBFace> getFaces() {
        return this.faces;
    }

    @Override
    public boolean enableCulling() {
        return this.backfaceCulling;
    }
}
