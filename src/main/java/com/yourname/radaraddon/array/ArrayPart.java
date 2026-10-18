package com.yourname.radaraddon.array;

public interface ArrayPart {
    ArrayPose pose();
    boolean deployed();
    void configure(ArrayPose pose, boolean deployed);
}
