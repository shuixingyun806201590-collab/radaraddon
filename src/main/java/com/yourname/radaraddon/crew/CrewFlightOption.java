package com.yourname.radaraddon.crew;

import net.minecraft.network.chat.Component;
import java.util.UUID;

/** Real own-munition telemetry. Status 0 allows native follow, 1 is beyond range, 2 has no native chase camera. */
public record CrewFlightOption(UUID id,Component name,double distance,double speed,int status) {
    public CrewFlightOption {
        if(id==null||name==null||!Double.isFinite(distance)||distance<0||!Double.isFinite(speed)||speed<0||status<0||status>2)
            throw new IllegalArgumentException("Invalid flight option");
    }
}
