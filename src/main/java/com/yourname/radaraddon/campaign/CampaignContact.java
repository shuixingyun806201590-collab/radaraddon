package com.yourname.radaraddon.campaign;
import net.minecraft.world.phys.Vec3;
/** Swept virtual-body contact, ordered against actual terrain before committing. */
public record CampaignContact(CampaignUnit unit, Vec3 point) {}
