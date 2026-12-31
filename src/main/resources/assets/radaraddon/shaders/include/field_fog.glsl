#moj_import <fog.glsl>
in float fieldDistance;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform vec4 RainFog;
uniform vec4 RainGrade;
uniform float FieldHorizon;

vec4 fieldFog(vec4 color, bool solid) {
    // Extend the clear terrain cutoff only. Underwater, blindness and true short fog retain their limits.
    float end = max(FieldHorizon, FogEnd);
    float begin = min(FogStart, end - 0.001);
    vec4 lit = linear_fog(color, fieldDistance, begin, end, FogColor);
    float veil = RainFog.a * smoothstep(RainGrade.x, max(RainGrade.x + .01, RainGrade.y), fieldDistance);
    float gray = dot(lit.rgb, vec3(.2126,.7152,.0722));
    lit.rgb = mix(vec3(gray),lit.rgb,RainGrade.z)*RainGrade.w;
    lit.rgb = mix(lit.rgb, RainFog.rgb, veil);
    float visible = (1.0 - smoothstep(begin,end,fieldDistance)) * (1.0-veil);
    if (visible <= .005) discard;
    // Opaque proxies still write depth. Transparent light and sparks must lose energy in fog.
    if (!solid) lit.a *= visible;
    return lit;
}
