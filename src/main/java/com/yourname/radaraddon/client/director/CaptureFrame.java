package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.util.List;

record CaptureFrame(int t, String sourceId, long dayTime, float rain, float thunder,
                    List<CaptureActor> actors) implements CaptureFields {
    @Override public void write(JsonWriter out) throws IOException {
        out.beginObject().name("t").value(t).name("sourceId").value(sourceId).name("dayTime").value(dayTime)
                .name("rain").value(rain).name("thunder").value(thunder).name("actors").beginArray();
        for (var actor : actors) actor.write(out);
        out.endArray().endObject();
    }
}
