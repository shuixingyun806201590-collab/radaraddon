package com.yourname.radaraddon.client.director;

import java.util.Map;

record DirectorFrame(int tick, long dayTime, float rain, float thunder, Map<String, DirectorActor> actors) {}
