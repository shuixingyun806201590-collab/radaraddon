package com.yourname.radaraddon.gps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
record GpsAtlasPending(ServerPlayer player,ServerLevel level,GpsAtlasRequestPacket request,long tick){}
