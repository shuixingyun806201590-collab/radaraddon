#version 330 core
#include "depth.glsl"
#include "shared/cloud_prefix.glsl"
in vec2 tex;
in vec3 relativePoint;
in float strength,snow,storm,axial,veil;
in float impactKind,impactAge,impactSeed,rainOpacity;
uniform vec2 Viewport;
flat in float curtainSlope;
uniform float Daylight,ImpactTime,CameraHeight;
out vec4 color;
void main(){
 vec2 at=gl_FragCoord.xy/Viewport;
 if(length(relativePoint)>cloudSceneDistance(at,cloudEyeRay(at))+.08)discard;
 if(impactKind>.5){
  float mask;
  if(impactKind<1.5){
   float radius=length(tex),ring=(radius-.76)/.11;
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
  float alpha=mask*strength*mix(.34,.55,step(1.5,impactKind));
  if(alpha<.002)discard;
  vec3 tint=mix(vec3(.70,.82,.93),vec3(.88,.94,1.0),storm)*max(.32,Daylight);
  tint=cloudTransparentColor(tint,axial,Viewport);color=vec4(tint*alpha,alpha);return;
 }
 float rain=exp(-tex.x*tex.x*7.0)*(1.0-smoothstep(.3,1.0,abs(tex.y)));
 float flake=exp(-dot(tex,tex)*3.5)*(1.0-smoothstep(.7,1.0,length(tex)));
 float alpha=mix(rain*rainOpacity,flake*.8,snow)*strength;
 if(veil>.5){
  float strand=(tex.x*.455-(relativePoint.y+CameraHeight)*curtainSlope)*5.0+impactSeed+ImpactTime*.0625;
  float streak=smoothstep(.18,.5,abs(fract(strand)-.5));
  // Converge to the mean transmittance once threads are smaller than a pixel.
  streak=mix(streak,.32,smoothstep(.20,.55,fwidth(strand)));
  alpha=(.075+.19*streak)*strength
        *(1.0-smoothstep(.17,1.0,abs(tex.x)))*(1.0-smoothstep(.43,1.0,abs(tex.y)));
 }
 if(alpha<.002)discard;
 // Keep the wider rain field readable, with softer strokes than the visibility pass.
 float light=mix(max(.38,Daylight),Daylight,snow);
 vec3 tint=mix(vec3(.53,.66,.78),vec3(.92,.95,1.0),snow)*light;
 tint=cloudTransparentColor(tint,axial,Viewport);
 color=vec4(tint*alpha,alpha);
}
