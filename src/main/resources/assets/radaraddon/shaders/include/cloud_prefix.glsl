uniform sampler2D CloudSceneDepth;
uniform sampler2D CloudPrefix;
uniform int CloudPrefixReady;
uniform vec2 CloudPrefixSize;
uniform float CloudPrefixRange;
uniform mat4 CloudInverseProjection;
vec4 cloudPrefixAt(vec2 screenUV,float axial) {
    if(CloudPrefixReady==0)return vec4(0,0,0,1);
    vec4 eye=CloudInverseProjection*vec4(screenUV*2.0-1.0,0,1);
    // A singular inverse projection cannot locate the ray in the prefix.
    // Fall back to the identity medium, keeping native material and opacity.
    if(any(isnan(eye)) || any(isinf(eye)) || abs(eye.w)<1e-8) return vec4(0,0,0,1);
    vec3 ray=eye.xyz/eye.w;
    float distance=axial/max(-ray.z/max(length(ray),1e-5),0.0001);
    float layer=clamp(log(1.0+max(distance,0.0)/16.0)/log(1.0+max(CloudPrefixRange,1.0)/16.0)*63.0,0.0,63.0);
    float lo=floor(layer),hi=min(63.0,lo+1.0);
    vec2 at=clamp(screenUV,0.5/CloudPrefixSize,1.0-0.5/CloudPrefixSize);
    vec4 a=texture(CloudPrefix,vec2(at.x,(at.y+lo)/64.0));
    vec4 b=texture(CloudPrefix,vec2(at.x,(at.y+hi)/64.0));
    return mix(a,b,layer-lo);
}
vec3 cloudTransparentColor(vec3 material,float axial,vec2 viewport) {
    vec4 prefix=cloudPrefixAt(gl_FragCoord.xy/viewport,axial);
    return prefix.rgb+clamp(prefix.a,0.0,1.0)*material;
}

bool cloudSceneOccluded(float axial,vec2 viewport) {
    if(CloudPrefixReady==0)return false;
    vec2 at=gl_FragCoord.xy/viewport;
    ivec2 size=textureSize(CloudSceneDepth,0);
    float encoded=texelFetch(CloudSceneDepth,clamp(ivec2(at*vec2(size)),ivec2(0),size-1),0).r;
    if(encoded>=0.9999999)return false;
    vec4 eye=CloudInverseProjection*vec4(at*2.0-1.0,encoded*2.0-1.0,1.0);
    if(any(isnan(eye)) || any(isinf(eye)) || abs(eye.w)<1e-8)return false;
    return axial > (-eye.z/eye.w)*1.001+0.25;
}
