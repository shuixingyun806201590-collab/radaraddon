package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.tac.TacV;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.UUID;

/** Capture exact passengers at acceptance, never add late spawns to a return journey. */
record ShuttleOrder(String action, TacV target, Map<UUID,Vec3> people) {}
