package com.yourname.radaraddon.campaign;

import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only this loader's own bounded resource-read future; cancellation retires a queued task without spawning another worker. */
final class CampaignVillageTemplateRead implements AutoCloseable {
    final FutureTask<String> future;
    private final AtomicBoolean cancelled;
    CampaignVillageTemplateRead(FutureTask<String> future, AtomicBoolean cancelled) { this.future = future; this.cancelled = cancelled; }
    @Override public void close() { cancelled.set(true); future.cancel(false); CampaignVillageTemplateIo.remove(future); }
}
