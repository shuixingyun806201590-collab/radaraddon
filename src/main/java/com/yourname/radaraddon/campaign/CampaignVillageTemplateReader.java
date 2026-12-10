package com.yourname.radaraddon.campaign;

import java.io.FilterReader;
import java.io.IOException;
import java.io.Reader;

/** A resource-pack override cannot make the far scenery parser consume an unbounded file. */
final class CampaignVillageTemplateReader extends FilterReader {
    private final long limit;
    private long count;
    CampaignVillageTemplateReader(Reader in, long limit) { super(in); this.limit = limit; }
    @Override public int read() throws IOException { int value = super.read(); if (value >= 0) charge(1); return value; }
    @Override public int read(char[] chars, int offset, int length) throws IOException {
        int n = super.read(chars, offset, length); if (n > 0) charge(n); return n;
    }
    private void charge(int n) throws IOException { count += n; if (count > limit) throw new IOException("template input bound"); }
}
