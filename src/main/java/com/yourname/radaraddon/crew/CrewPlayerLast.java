package com.yourname.radaraddon.crew;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** CREW-P1: a seated player's last world point ({@link CrewPlayerRescue}). Top-level. */
public record CrewPlayerLast(ResourceKey<Level> dim, Vec3 at) {}
