package com.yourname.radaraddon.crew;

/** A bounded display row computed from a measured return; no target names from unseen world entities. */
public record CrewRadarOption(long id,float distance,float bearing,float altitude,float speed,int age,boolean friend) {
    public CrewRadarOption {
        if(id==0 || !Float.isFinite(distance) || distance<0 || !Float.isFinite(bearing)
            || !Float.isFinite(altitude) || !Float.isFinite(speed) || speed<0 || age<0 || age>CrewRadarMemory.DISPLAY_AGE)
            throw new IllegalArgumentException("Invalid radar observation");
    }
}
