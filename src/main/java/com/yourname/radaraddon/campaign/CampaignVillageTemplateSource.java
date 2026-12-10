package com.yourname.radaraddon.campaign;

/** Resource boundary for the bounded template cursor. Implementations must return a fresh closeable reader. */
@FunctionalInterface
interface CampaignVillageTemplateSource {
    CampaignVillageTemplateLoad open(String id) throws java.io.IOException;
}
