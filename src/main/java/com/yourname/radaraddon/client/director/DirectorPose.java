package com.yourname.radaraddon.client.director;

import net.minecraft.world.phys.Vec3;

record DirectorPose(Vec3 pos, float yaw, float pitch, float roll, float fov) {}
