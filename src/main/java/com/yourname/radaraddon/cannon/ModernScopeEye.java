package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * SCOPE-M1 (card 3.7 #9c): a modern scope's eyepiece on its gun - {@link CannonScopeAim#sampleModern}'s assembled formula
 * (the gun entity's centre + right × camSide + bore × camFwd + up × 0.12), worked in the gun entity's own frame (shipyard when
 * it lives on a ship). Cross products do not care which frame, so this equals sampleModern's world point after the ship's
 * transform. The server (crew optics) and the client (crew sight, every frame on its own gun entity, review N2) both use it;
 * the block itself is only the binding and the looks. Top-level.
 */
public final class ModernScopeEye {
    private ModernScopeEye() {}

    /** The eyepiece in the gun entity's frame; null if the entity is gone. */
    @Nullable
    public static Vec3 inGunFrame(@Nullable PitchOrientedContraptionEntity poce, int camSide, int camFwd, float pt) {
        if (poce == null || !poce.isAlive()) return null;
        Vec3 look = CannonScopeAim.lookFromPocePublic(poce, pt);
        Vec3 up = CannonScopeAim.upFromPocePublic(poce, pt);
        Vec3 origin = poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), pt);
        Vec3 right = look.cross(up);
        if (right.lengthSqr() < 1e-8) {
            right = CannonScopeAttachments.sideRight(poce.getInitialOrientation());
        } else {
            right = right.normalize();
        }
        int side = Integer.signum(camSide), fwd = Integer.signum(camFwd);
        if (side == 0 && fwd == 0) side = 1;
        Vec3 eye = origin.add(right.scale(side)).add(look.scale(fwd)).add(up.scale(0.12));
        return Double.isFinite(eye.x + eye.y + eye.z) ? eye : null;
    }
}
