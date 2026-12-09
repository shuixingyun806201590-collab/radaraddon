package com.yourname.radaraddon.campaign;

/** Result consumed by the city tick writer; top-level under the project's data-type rule. */
record CampaignCityPondStep(boolean ready, int writes) {}
