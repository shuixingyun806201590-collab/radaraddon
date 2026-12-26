package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;

/** World coordinates, degrees (Minecraft yaw/pitch), velocity in blocks per second. */
record CaptureActor(String id, String kind, String type, double x, double y, double z,
                    double yaw, double pitch, double roll, double vx, double vy, double vz,
                    CaptureTransform transform) implements CaptureFields {
    @Override public void write(JsonWriter out) throws IOException {
        out.beginObject().name("id").value(id).name("kind").value(kind).name("type").value(type);
        CaptureEvent.vector(out, "pos", x, y, z);
        out.name("yaw").value(yaw).name("pitch").value(pitch).name("roll").value(roll);
        CaptureEvent.vector(out, "vel", vx, vy, vz);
        if (transform != null) transform.write(out);
        out.endObject();
    }

    boolean valid() {
        return Double.isFinite(x + y + z + vx + vy + vz + yaw + pitch + roll)
                && (transform == null || transform.valid());
    }
}
