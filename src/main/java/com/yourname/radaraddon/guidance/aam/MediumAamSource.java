package com.yourname.radaraddon.guidance.aam;

/** The three medium rounds share a projectile class. The registered type survives save/load and client spawn. */
public interface MediumAamSource {
    AamKind mediumKind();
}
