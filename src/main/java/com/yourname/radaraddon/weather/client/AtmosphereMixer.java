package com.yourname.radaraddon.weather.client;

/** Single, reusable set of atmospheric coefficients for both Forge fog events and the cloud compositor. */
public final class AtmosphereMixer {
    public float red, green, blue, saturation, brightness, weight, rainWeight, near, far;

    private static float unit(float x) { return Math.max(0, Math.min(1, x)); }
    private static float fade(float a, float b, float x) {
        float t = unit((x-a)/(b-a));
        return t*t*(3-2*t);
    }
    private static float mix(float a, float b, float t) { return a + (b-a)*t; }

    // Blend across the boundaries instead of switching shaders, draw distance or colour on a threshold.
    public void set(float rain, float storm, float mist, float daylight, float shelter, float haze) {
        float middle = fade(.26f, .44f, rain), heavy = fade(.60f, .80f, rain);
        float light = 1-middle, medium = middle-heavy;
        float wet = fade(.01f, .13f, rain);
        rainWeight = wet * (1 - .34f*unit(shelter));
        float ash = unit(haze);
        weight = 1 - (1-rainWeight)*(1-ash);
        float tint = weight == 0 ? 0 : ash*(1-.40f*rainWeight)/weight;
        float sun = (.29f + .71f*unit(daylight)) / 255;
        red   = mix((178*light + 124*medium + 88*heavy)*sun, .540f, tint);
        green = mix((184*light + 139*medium + 105*heavy)*sun, .404f, tint);
        blue  = mix((190*light + 153*medium + 124*heavy)*sun, .208f, tint);
        saturation = mix(1, .72f*light + .56f*medium + .43f*heavy, rainWeight)*(1-.16f*ash);
        brightness = mix(1, .86f*light + .75f*medium + .65f*heavy, rainWeight)*(1-.20f*ash);
        // Use a smooth optical depth at drizzle onset. No sudden wall when the first drops appear.
        float reach = (1 - .09f*unit(mist)*(1-heavy) - .04f*unit(storm)*heavy)
                * (1 + .32f*unit(shelter)) / Math.max(.001f, wet);
        near = (90*light + 48*medium + 30*heavy)*reach;
        far = (180*light + 128*medium + 100*heavy)*reach;
    }

    // Only the sky / distant LOD pass needs its own range. Native pixels already
    // use RenderFog. Keep the atmospheric range independent of vanilla view distance
    // outside fallout, then converge on the native ash limit inside the plume.
    public void limitDistantFog(float viewDistance, float ash) {
        if (ash <= 0 || rainWeight <= 0) return;
        float range = Math.max(54, Math.max(far, viewDistance));
        far = fogEnd(range, ash);
        near = fogStart(.75f * range, far, ash);
    }

    public float fogEnd(float original, float ash) {
        float ashEnd = mix(original, Math.min(54, original), unit(ash));
        return rainWeight == 0 ? ashEnd : Math.min(ashEnd, far);
    }

    public float fogStart(float original, float end, float ash) {
        float start = mix(original, Math.min(-5, original), unit(ash));
        return Math.min(end*.94f, rainWeight == 0 ? start : Math.min(start, near));
    }
}
