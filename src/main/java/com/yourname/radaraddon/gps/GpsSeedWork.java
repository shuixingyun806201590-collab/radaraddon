package com.yourname.radaraddon.gps;
import java.util.concurrent.atomic.AtomicBoolean;
record GpsSeedWork(GpsSeedKey key,GpsSeedEpoch epoch,AtomicBoolean active) {}
