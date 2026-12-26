#version 330 core
#include "depth.glsl"
#include "shared/cloud_prefix.glsl"
in vec2 tex;
in vec3 relativePoint;
in float strength,snow,storm,axial;
in float impactKind,impactAge,impactSeed,rainOpacity;
uniform vec2 Viewport;
uniform float Daylight,RainFallout;
out vec4 color;
void main(){
 // Approximate a pixel box filter on the narrow Gaussian before depth discard.
 float footprint=min(1.0,fwidth(tex.x));
 vec2 at=gl_FragCoord.xy/Viewport;
 if(length(relativePoint)>cloudSceneDistance(at,cloudEyeRay(at))+.08)discard;
 if(impactKind>.5){
  float mask;
  if(impactKind<1.5){
   float radius=length(tex),ring=(radius-.76)/.14;
   float inner=(radius-.44)/.09;
   mask=(exp(-ring*ring)+smoothstep(.32,.68,strength+storm)*.52*exp(-inner*inner))
        *(1.0-smoothstep(.91,1.0,radius));
  }else if(impactKind>2.5){
   float mist=exp(-dot(tex,tex)*3.6);
   vec2 splash=vec2(abs(tex.x)-.36,tex.y+.08);
   mask=.34*mist+exp(-dot(splash*splash,vec2(58.0,7.0)));
  }else{
   mask=0.0;
   for(int i=0;i<4;i++){
    float turn=float(i)*2.399963+impactSeed*6.2831853;
    vec2 centre=vec2(cos(turn)*(.2+.4*impactAge),sin(turn)*.42);
    vec2 delta=(tex-centre)/vec2(.13,.27);
    mask=max(mask,exp(-dot(delta,delta)*2.0));
   }
  }
  float alpha=mask*strength*mix(.49,.62,step(1.5,impactKind));
  if(alpha<.002)discard;
  vec3 tint=mix(vec3(.70,.82,.93),vec3(.88,.94,1.0),storm)*max(.32,Daylight);
  tint=cloudTransparentColor(tint,axial,Viewport);color=vec4(tint*alpha,alpha);return;
 }
 float scale=inversesqrt(1.0+4.0*footprint*footprint);
 float rain=max(.88,scale)*exp(-tex.x*tex.x*12.0*scale*scale)*(1.0-smoothstep(.3,1.0,abs(tex.y)));
 float flake=exp(-dot(tex,tex)*3.5)*(1.0-smoothstep(.7,1.0,length(tex)));
 float alpha=mix(rain*rainOpacity,flake*.8,snow)*strength;
 if(alpha<.002)discard;
 // A slate body remains legible over bright cloud, with a silver glint on one edge.
 // Keep a dark core against pale sky even when the glint is sub-pixel.
 vec3 silver=mix(vec3(.105,.19,.255),vec3(.86,.91,.96),smoothstep(.14,.38,tex.x));
 vec3 dim=vec3(.58,.70,.80)*max(.18,Daylight*.72);
 vec3 rainTint=mix(dim,silver,(1.0-storm)*smoothstep(.24,.64,Daylight));
 if(RainFallout>0.0){
  float luma=dot(rainTint,vec3(.2126,.7152,.0722));
  rainTint=mix(rainTint,vec3(.99,.82,.68)*luma,.72*clamp(RainFallout,0.0,1.0));
 }
 vec3 tint=mix(rainTint,vec3(.92,.95,1.0)*Daylight,snow);
 tint=cloudTransparentColor(tint,axial,Viewport);
 color=vec4(tint*alpha,alpha);
}
