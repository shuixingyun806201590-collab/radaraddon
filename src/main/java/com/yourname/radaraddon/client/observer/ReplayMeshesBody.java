package com.yourname.radaraddon.client.observer;

import java.util.List;

record ReplayMeshesBody(List<ReplayMeshesPart> parts, int skipped, long bytes) implements AutoCloseable {
    @Override public void close() { for (ReplayMeshesPart part : parts) part.close(); }
}
