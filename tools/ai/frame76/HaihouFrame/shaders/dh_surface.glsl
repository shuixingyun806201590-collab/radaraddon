in vec4 tint;
in vec2 lm;
in vec3 relativePos;
uniform sampler2D lightmap;
#include "/dh_visibility.glsl"
void main(){
 if(coveredByWorld(relativePos)) discard;
 vec3 c=tint.rgb*texture(lightmap,lm).rgb;
#ifdef HAIHOU_TRANSLUCENT
 gl_FragData[0]=vec4(c,tint.a);
#else
 gl_FragData[0]=vec4(c,1.);
#endif
}
