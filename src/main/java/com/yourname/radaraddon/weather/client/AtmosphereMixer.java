package com.yourname.radaraddon.weather.client;

/** Single, reusable set of atmospheric coefficients for both Forge fog events and the cloud compositor. */
public final class AtmosphereMixer {
    public float red, green, blue, saturation, brightness, weight, rainWeight, near, far;
    public float ashWeight, sunWeight;
    // Blocks along the view ray. The fallback midpoint approximates the
    // combined 3D dust column and the near-field scattering path.
    public static final float ASH_NEAR = 5, ASH_SCALE = 40;
    private static final float ASH_FAR = ASH_NEAR + 1.66511f * ASH_SCALE;

    private static float unit(float x) { return Math.max(0, Math.min(1, x)); }
    private static float fade(float a, float b, float x) {
        float t = unit((x-a)/(b-a));
        return t*t*(3-2*t);
    }
    private static float mix(float a, float b, float t) { return a + (b-a)*t; }

    /** Near-ground scattering is independent of short-range rain/fallout culling. */
    static float valleyLight(float solarAngle) {
        float sun = unit(.5f + 1.1f * (float)Math.cos(solarAngle));
        return .32f + .68f*sun;
    }

    // Blend across the boundaries instead of switching shaders, draw distance or colour on a threshold.
    public void set(float rain, float storm, float mist, float daylight, float shelter, float haze) {
        set(rain, storm, mist, daylight, shelter, haze, 1);
    }

    void set(float rain, float storm, float mist, float daylight, float shelter, float haze, float envelope) {
        float middle = fade(.26f, .44f, rain), heavy = fade(.60f, .80f, rain);
        float light = 1-middle, medium = middle-heavy;
        float wet = Math.min(fade(.01f, .13f, rain), unit(envelope));
        rainWeight = wet * (1 - .34f*unit(shelter));
        float ash = ashWeight = unit(haze);
        sunWeight = unit(daylight);
        weight = 1 - (1-rainWeight)*(1-ash);
        float tint = weight == 0 ? 0 : ash*(1-.20f*rainWeight)/weight;
        float sun = (.29f + .71f*sunWeight) / 255;
        // Fog, the sky light in the march and the surface pass use this same
        // source radiance. A fixed daytime yellow made snow glow at midnight.
        red   = mix((178*light + 124*medium + 88*heavy)*sun, mix(.097f,.448f,sunWeight), tint);
        green = mix((184*light + 139*medium + 105*heavy)*sun, mix(.095f,.440f,sunWeight), tint);
        blue  = mix((190*light + 153*medium + 124*heavy)*sun, mix(.088f,.383f,sunWeight), tint);
        saturation = mix(1, .72f*light + .56f*medium + .43f*heavy, rainWeight)*(1-.16f*ash);
        brightness = mix(1, .86f*light + .75f*medium + .65f*heavy, rainWeight)*(1-.20f*ash);
        // Use a smooth optical depth at drizzle onset. No sudden wall when the first drops appear.
        float reach = (1 - .09f*unit(mist)*(1-heavy) - .04f*unit(storm)*heavy)
                * (1 + .32f*unit(shelter)) / Math.max(.001f, wet);
        near = (90*light + 48*medium + 30*heavy)*reach;
        far = (180*light + 128*medium + 100*heavy)*reach;
    }

    public float fogEnd(float original, float ash) {
        float ashEnd = mix(original, Math.min(ASH_FAR, original), unit(ash));
        return rainWeight == 0 ? ashEnd : Math.min(ashEnd, far);
    }

    public float fogStart(float original, float end, float ash) {
        float start = mix(original, Math.min(ASH_NEAR, original), unit(ash));
        return Math.min(end*.94f, rainWeight == 0 ? start : Math.min(start, near));
    }
}
