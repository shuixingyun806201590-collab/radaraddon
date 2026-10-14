package com.yourname.radaraddon.client.thermal;
import net.minecraft.client.renderer.block.model.BakedQuad;
/** Positions are relative to a 16-block section, preserving VS shipyard precision. */
public record ThermalSurfaceQuad(float x,float y,float z,BakedQuad quad,int heat) {}
