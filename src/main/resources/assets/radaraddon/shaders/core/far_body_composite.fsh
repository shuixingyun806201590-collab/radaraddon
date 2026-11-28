#version 150
#moj_import <radaraddon:far_fx_depth.glsl>
uniform sampler2D Sampler0;
uniform sampler2D Sampler2;
uniform vec2 ModelPlanes;
in vec2 uv;
out vec4 fragColor;
void main() {
    vec4 body = texture(Sampler0,uv);
    if (body.a <= 0.0) discard;
    float z = texture(Sampler2,uv).r;
    float n = ModelPlanes.x, f = ModelPlanes.y;
    float axial = n*f / (f-z*(f-n));
    if (farFxOccluded(axial)) discard;
    fragColor = body;
}
