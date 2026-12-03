#version 330 core
#include "depth.glsl"
#include "shared/cloud_prefix.glsl"
in vec2 tex;
in vec3 relativePoint;
in float strength,snow,storm,axial;
uniform vec2 Viewport;
uniform float Daylight;
out vec4 color;
void main(){
 vec2 at=gl_FragCoord.xy/Viewport;
 if(length(relativePoint)>cloudSceneDistance(at,cloudEyeRay(at))+.08)discard;
 float rain=exp(-tex.x*tex.x*7.0)*(1.0-smoothstep(.3,1.0,abs(tex.y)));
 float flake=exp(-dot(tex,tex)*3.5)*(1.0-smoothstep(.7,1.0,length(tex)));
 float alpha=mix(rain*.48,flake*.8,snow)*strength;
 if(alpha<.002)discard;
 vec3 tint=mix(vec3(.53,.66,.78),vec3(.92,.95,1.0),snow)*Daylight;
 tint=cloudTransparentColor(tint,axial,Viewport);
 color=vec4(tint*alpha,alpha);
}
