package com.yourname.radaraddon.client.observer;

import java.util.List;

record ReplayMeshesBody(List<ReplayMeshesPart> parts, int skipped, long bytes, int approximate) implements AutoCloseable {
    ReplayMeshesBody(List<ReplayMeshesPart> parts, int skipped, long bytes) { this(parts, skipped, bytes, 0); }
    @Override public void close() { for (ReplayMeshesPart part : parts) part.close(); }
}
