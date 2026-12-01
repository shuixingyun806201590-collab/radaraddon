package com.yourname.radaraddon;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** A native chase lifetime owns its tickets in exactly one world. Top-level tick data. */
final class MissileChaseSession {
    final ServerLevel level;
    int entityId;
    java.util.UUID exactId,originGeneration;
    long crewShip,flightRequest;
    ChunkPos ticketPos;
    long lastClientPulse,lastStateSend;
    int missTicks;
    boolean hasPose,hasAim;
    double lastX,lastY,lastZ,aimDx,aimDy,aimDz;
    float lastYaw,lastPitch;
    MissileChaseSession(ServerLevel level,int entityId,long now,double x,double y,double z) {
        this.level=level;this.entityId=entityId;lastClientPulse=now;lastX=x;lastY=y;lastZ=z;
    }
}
