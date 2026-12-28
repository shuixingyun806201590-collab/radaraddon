#version 150
#moj_import <radaraddon:far_fx_depth.glsl>
uniform sampler2D Sampler0;
uniform sampler2D Sampler2;
uniform vec2 ModelPlanes;
in vec2 uv;
out vec4 fragColor;
void main() {
    ivec2 size = textureSize(Sampler0,0);
    int samples = clamp(int(round(float(size.x) / FxViewport.x)), 1, 4);
    ivec2 base = clamp(ivec2(floor(uv * FxViewport)) * samples, ivec2(0), size - samples);
    float n = ModelPlanes.x, f = ModelPlanes.y;
    vec4 covered = vec4(0);
    for(int y=0;y<samples;y++) for(int x=0;x<samples;x++) {
        ivec2 at = base + ivec2(x,y);
        vec4 body = texelFetch(Sampler0,at,0);
        if (body.a <= 0.0 || any(isnan(body)) || any(isinf(body))) continue;
        float z = texelFetch(Sampler2,at,0).r;
        if (!(z >= 0.0 && z <= 1.0) || farFxOccluded(n*f / (f*(1.0-z)+n*z))) continue;
        covered += vec4(body.rgb * body.a,body.a);
    }
    if (covered.a <= 0.0) discard;
    fragColor = farFxOutput(vec4(covered.rgb/covered.a,covered.a/float(samples*samples)));
}
