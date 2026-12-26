package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;

record CaptureEvent(int t, String type, CaptureFields fields) implements CaptureFields {
    @Override public void write(JsonWriter out) throws IOException {
        out.beginObject().name("t").value(t).name("type").value(type);
        fields.write(out);
        out.endObject();
    }

    static void vector(JsonWriter out, String key, double x, double y, double z) throws IOException {
        out.name(key).beginArray().value(x).value(y).value(z).endArray();
    }

    static CaptureEvent projectile(int t, String type, String source, String id, double x, double y, double z) {
        return new CaptureEvent(t, type, out -> {
            out.name("sourceId").value(source).name("projectileId").value(id);
            vector(out, "pos", x, y, z);
        });
    }
}
