#version 330 core
#include "depth.glsl"
#include "shared/cloud_prefix.glsl"
in vec3 relativePoint;
in vec2 tex;
in float strength,axial;
uniform vec2 Viewport;
out vec4 color;
void main(){vec2 at=gl_FragCoord.xy/Viewport;
 if(length(relativePoint)>cloudSceneDistance(at,cloudEyeRay(at))+.3)discard;
 float core=exp(-tex.x*tex.x*65.0),halo=exp(-tex.x*tex.x*5.0);
 float alpha=clamp((core+halo*.25)*strength,0.0,1.0);if(alpha<.002)discard;
 vec3 glow=cloudTransparentColor(vec3(.65,.68,.73)*(1.0+core*.28),axial,Viewport);color=vec4(glow*alpha,alpha);
}
