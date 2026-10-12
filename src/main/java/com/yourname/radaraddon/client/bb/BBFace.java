package com.yourname.radaraddon.client.bb;

public class BBFace {
    public final BBVertex[] vertices;
    public BBTexture texture;

    public BBFace(BBVertex[] vertices) {
        this.vertices = vertices;
    }

    public static class BBVertex {
        public float x;
        public float y;
        public float z;
        public float nx;
        public float ny;
        public float nz;
        public float u;
        public float v;
    }
}
