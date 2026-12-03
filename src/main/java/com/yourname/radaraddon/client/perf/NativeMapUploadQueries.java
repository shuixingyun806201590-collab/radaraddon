package com.yourname.radaraddon.client.perf;

import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

final class NativeMapUploadQueries implements MapUploadQueries {
    public int create() { return GL15.glGenQueries(); }
    public void stamp(int query) { GL33.glQueryCounter(query, GL33.GL_TIMESTAMP); }
    public boolean available(int query) {
        return GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT_AVAILABLE) != 0;
    }
    public long result(int query) { return GL33.glGetQueryObjectui64(query, GL15.GL_QUERY_RESULT); }
    public void delete(int query) { GL15.glDeleteQueries(query); }
}
