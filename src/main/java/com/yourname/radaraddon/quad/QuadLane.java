package com.yourname.radaraddon.quad;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A freshly scanned physical lane, not an ammunition copy. */
public record QuadLane(List<QuadMount> frames,List<QuadPart> parts,int slot) {
    public QuadLane { frames=List.copyOf(frames);parts=List.copyOf(parts); }
    public boolean complete() { return QuadAssembly.valid(parts); }
    public QuadMount guidance() { return complete()?frames.get(frames.size()-2):null; }
    public Vec3 target() { var mount=guidance();var frame=mount==null?null:mount.frame();return frame==null?null:frame.target(slot); }
}
