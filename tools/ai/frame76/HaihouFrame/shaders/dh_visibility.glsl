// Raw DH depth and Minecraft depth use different projection planes.
// Fine geometry takes priority in the overlap, including slab gaps and glass.
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;
uniform float far;
bool coveredByWorld(vec3 relative) {
    float radius = length(relative);
    if (radius < min(32.,far*.38)) return true;
    ivec2 px = ivec2(gl_FragCoord.xy);
    float z = texelFetch(depthtex0,px,0).r;
    if (z >= 1.0) return false;
    vec2 ndc = gl_FragCoord.xy / vec2(textureSize(depthtex0,0))*2.0-1.0;
    vec4 eye = gbufferProjectionInverse*vec4(ndc,z*2.0-1.0,1.0);
    float dist = length(eye.xyz)/max(eye.w,1e-6);
    return dist <= max(radius+2.,far*.8);
}
