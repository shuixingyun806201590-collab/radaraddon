package com.yourname.radaraddon.campaign;

import com.google.gson.stream.JsonReader;
import java.io.IOException;

/** Discards only non-construction metadata, one JSON token per call; never skips an entire nested value at once. */
final class CampaignVillageTemplateMetadata {
    static final int MAX_DEPTH = 32, MAX_TOKENS = 65_536, MAX_STRING_CHARS = 4096;
    private int depth, tokens;
    private boolean active;

    void begin() {
        if (active) throw new IllegalStateException("unfinished template metadata");
        depth = 0; active = true;
    }

    /** The token limit is cumulative across every metadata field in this template. */
    boolean step(JsonReader reader) throws IOException {
        if (!active) throw new IllegalStateException("no template metadata");
        if (++tokens > MAX_TOKENS) throw new IOException("template metadata token bound");
        switch (reader.peek()) {
            case BEGIN_ARRAY -> { enter(); reader.beginArray(); }
            case BEGIN_OBJECT -> { enter(); reader.beginObject(); }
            case END_ARRAY -> { reader.endArray(); leave(); }
            case END_OBJECT -> { reader.endObject(); leave(); }
            case NAME -> bounded(reader.nextName());
            case STRING, NUMBER -> { bounded(reader.nextString()); scalar(); }
            case BOOLEAN -> { reader.nextBoolean(); scalar(); }
            case NULL -> { reader.nextNull(); scalar(); }
            default -> throw new IOException("incomplete template metadata");
        }
        return !active;
    }

    private void enter() throws IOException { if (++depth > MAX_DEPTH) throw new IOException("template metadata depth bound"); }
    private void leave() throws IOException {
        if (depth < 1) throw new IOException("unbalanced template metadata");
        if (--depth == 0) active = false;
    }
    private void scalar() { if (depth == 0) active = false; }
    private static void bounded(String value) throws IOException {
        if (value.length() > MAX_STRING_CHARS) throw new IOException("template metadata string bound");
    }
}
