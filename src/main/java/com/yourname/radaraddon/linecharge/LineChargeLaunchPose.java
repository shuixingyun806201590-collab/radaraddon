package com.yourname.radaraddon.linecharge;

import net.minecraft.world.phys.Vec3;

/** The native bay's measured world launch pose; shared by the real fire command and AI corridor planning. */
public record LineChargeLaunchPose(Vec3 base,Vec3 exit,Vec3 axis,long shipId,double climb,double range) {}
