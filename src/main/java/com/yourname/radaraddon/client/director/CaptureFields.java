package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;

/** Immutable values only, evaluated by the one take writer. */
@FunctionalInterface
interface CaptureFields {
    void write(JsonWriter out) throws IOException;
}
