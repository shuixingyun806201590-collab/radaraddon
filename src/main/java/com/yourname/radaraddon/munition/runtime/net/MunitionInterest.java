package com.yourname.radaraddon.munition.runtime.net;
/** Main-thread presentation subscription state. */
final class MunitionInterest {
    long tick, generation;
    boolean virtual,powered;
    int entityId;
}
