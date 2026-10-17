package com.yourname.radaraddon.bench;

import java.util.HashSet;
import java.util.Set;

/** PL-008 A0：一枚被跟踪的基准空空弹（每轮新建，BenchAcmTally 独占）。 */
public final class BenchAcmMissile {
    final String id;
    final long launcher;
    final String side;
    final String entityType;
    final double lx;
    final double ly;
    final double lz;
    final int launchTick;
    long target;
    double launchRange = -1.0;
    boolean ended;
    int endTick = -1;
    boolean finalized;
    /** 被判为来袭的那一方（"blue"/"red"），null = 没有构成来袭。 */
    String inboundSide;
    long inboundTarget;
    boolean hitEnemy;
    boolean hitFriend;
    final Set<Long> damaged = new HashSet<>();

    BenchAcmMissile(String id, long launcher, String side, String entityType,
                    double lx, double ly, double lz, int launchTick, long target) {
        this.id = id;
        this.launcher = launcher;
        this.side = side;
        this.entityType = entityType == null ? "" : entityType;
        this.lx = lx;
        this.ly = ly;
        this.lz = lz;
        this.launchTick = launchTick;
        this.target = target;
    }
}
