package com.yourname.radaraddon.gps;
import java.util.ArrayList;
import java.util.List;
final class GpsSeedPending {
    final GpsSeedWork work;final List<GpsSeedWaiter> waiters=new ArrayList<>();
    GpsSeedPending(GpsSeedWork work){this.work=work;}
}
