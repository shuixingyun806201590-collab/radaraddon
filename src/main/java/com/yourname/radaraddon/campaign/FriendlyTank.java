package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** One player support order. Restore automatic escort only when requested. Never reuse a stale route. */
final class FriendlyTank {
    final UUID owner, token;
    final ServerLevel level;
    final String team;
    GroundTankBuild build;
    String model="n90m";
    RadioRide ride;
    long ship, nextDrive, seen, laneUntil;
    net.minecraft.core.BlockPos corePos;
    Vec3 laneOrigin, laneDirection;
    String mode = "hold", driveStatus = "驻守";
    int retries;
    long nextNotice;
    Vec3 goal, routed, home;
    boolean returning;
    final FrontService service;
    final ArmorApproach approach = new ArmorApproach();
    long regroup;
    int escort = Integer.MIN_VALUE;
    boolean cease, airDelivery, logistics, exercise, custom;
    com.yourname.radaraddon.logistics.AirliftStock airlift;
    // The FOB ledger owns this tag. Referenced only while the async builder allocates a hull.
    net.minecraft.nbt.CompoundTag assembling;
    UUID orderKey() { return logistics || exercise ? token : owner; }
    FriendlyTank(ServerLevel level, UUID owner, UUID token, String team) {
        this(level,owner,token,team,new FrontService());
    }
    FriendlyTank(ServerLevel level,UUID owner,UUID token,String team,FrontService service) {
        this.service=service;
        this.level = level;
        this.owner = owner;
        this.token = token;
        this.team = team;
        seen = level.getGameTime();
    }
}
