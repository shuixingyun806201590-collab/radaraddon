package com.yourname.radaraddon.vs2;

/** No Level, entity, ship wrapper or native reference crosses the thread boundary. */
record NativeShipRayTask(String dimension, NativeShipRayRequest request) {}
