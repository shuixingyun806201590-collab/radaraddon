#version 150
#moj_import <radaraddon:far_fx_depth.glsl>
in vec2 trueClip;
flat in vec4 tint;
noperspective in vec2 edge;
out vec4 fragColor;
void main() {
    float alpha = tint.a*clamp(edge.y+0.5-abs(edge.x),0.0,1.0);
    if (alpha <= 0.0 || farFxOccluded(trueClip.y)) discard;
    // Clamp per fragment, so a cable crossing the native far plane cannot lean through a wall.
    gl_FragDepth = clamp(0.5+0.5*trueClip.x/trueClip.y,0.0,1.0);
    fragColor = farFxOutput(vec4(tint.rgb,alpha));
}
