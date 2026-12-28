#version 330 core
#include "pack_depth.glsl"

in vec3 relativePoint;
in vec2 tex;
in float strength, axial;
uniform vec2 Viewport;
out vec4 color;

void main() {
    // At kilometre distances the physical core can be narrower than a pixel.
    // Filter across the projected ribbon normal before divergent depth rejection.
    float radius = clamp(.58 * length(vec2(dFdx(tex.x), dFdy(tex.x))), .124, .59);
    if (!(axial > 0.0 && axial < packDepth(gl_FragCoord.xy / Viewport))) discard;
    float core = exp(-tex.x * tex.x / (radius * radius));
    float halo = exp(-tex.x * tex.x * 5.0);
    float visibility = exp(-length(relativePoint) / 18000.0);
    vec3 glow = vec3(.68, .78, .99) * (.80 + 2.2 * core);
    color = packColour(glow, (core + .24 * halo) * strength * visibility);
}
