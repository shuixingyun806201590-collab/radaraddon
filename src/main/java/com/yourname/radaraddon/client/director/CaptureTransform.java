package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;

/** Local pivot, non-uniform scale and world orientation. No references to mutable VS objects. */
record CaptureTransform(double x, double y, double z, double w, double px, double py, double pz,
                        double sx, double sy, double sz) implements CaptureFields {
    @Override public void write(JsonWriter out) throws IOException {
        out.name("quat").beginArray().value(x).value(y).value(z).value(w).endArray();
        CaptureEvent.vector(out, "pivot", px, py, pz);
        CaptureEvent.vector(out, "scale", sx, sy, sz);
    }

    boolean valid() {
        double norm = x*x + y*y + z*z + w*w;
        return norm > 0.99 && norm < 1.01 && sx > 0 && sy > 0 && sz > 0
                && Double.isFinite(px + py + pz + sx + sy + sz);
    }
}
