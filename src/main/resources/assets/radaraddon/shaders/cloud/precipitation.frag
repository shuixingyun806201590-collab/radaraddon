#version 330 core
#include "depth.glsl"
#include "ship_roof.glsl"
#include "shared/cloud_prefix.glsl"
in vec2 tex;
in vec3 relativePoint;
in float strength,snow,storm,axial;
in float impactKind,impactAge,impactSeed,rainOpacity;
uniform vec2 Viewport;
uniform float Daylight,RainFallout;
#include "rain_veil.glsl"
out vec4 color;
void main(){
 // Approximate a pixel box filter on the narrow Gaussian before depth discard.
 float footprint=min(1.0,fwidth(tex.x));
 float radialPixel=fwidth(length(tex));
 vec2 at=gl_FragCoord.xy/Viewport;
 vec3 eye=cloudEyeRay(at);
 bool nativeHit;
 float limit=cloudSceneDistance(at,eye,nativeHit);
 if(impactKind<-.5){
  color=rainLayers(normalize(mat3(InverseView)*eye),limit,-eye.z,nativeHit);
  if(!(color.a>=.002)||any(isnan(color))||any(isinf(color)))discard;
  return;
 }
 if(!(axial>.01 && length(relativePoint)<=limit+.08))discard;
 // A slanted streak or a drifting splash can cross a doorway after its
 // centre passed the vertex test. Clip just the covered part.
 if(HasShipRoof!=0 && CameraHeight+relativePoint.y<shipRoof(relativePoint.xz)-.015)discard;
 if(impactKind>.5){
  float mask;
  if(impactKind<1.5){
   // One thin crest. Filter across the foreshortened axis without
   // turning a distant, subpixel ripple into a white disc.
   float width=clamp(.48*radialPixel,.032,.134);
   float ring=(length(tex)-.78)/width;
   float glint=.78+.20*dot(tex,vec2(cos(6.283*impactSeed),sin(6.283*impactSeed)));
   mask=(.30+.033*storm)*glint*exp(-ring*ring)*(1.0-smoothstep(.16,1.0,impactAge*mix(1.,.95,storm)));
  }else if(impactKind>3.5){
   // A small, seeded, wind-drifting aerosol fan. No second ring on water.
   vec2 cloud=tex+vec2((impactSeed-.5)*.48,tex.x*(impactSeed-.5)*.56);
   mask=.26*exp(-dot(cloud,cloud)*3.75)*smoothstep(.03,.20,impactAge)*(1.-smoothstep(.23,.95,impactAge));
  }else{
   // A short ballistic fan with independent launch angle, size and
   // lifetime per bead. No mirrored pair, glow or persistent foam.
   mask=0.0;
   float land=impactKind<2.5?storm:0.;
   int beads=1+int(3.0*fract(impactSeed*13.67))+int(2.8*land);
   for(int i=0;i<beads;i++){
    vec3 v=fract((impactSeed+.371*float(i))*vec3(79.31,23.49,59.47));
    float secondary=i==0?0.:land;
    v.z*=1.-.58*secondary;
    float t=min(1.0,impactAge*(1.0+.42*v.x+.36*land));
    vec2 p=vec2((v.y-.46)*(.29+1.29*t),-.77+4.0*t*(1.0-t)*(.56+.94*v.z));
    vec2 delta=(tex-p)/((.70+.61*v.x)*vec2(.102+.029*land,.213-.03*land));
    mask=max(mask,(.36+.24*land-.15*secondary)*exp(-dot(delta,delta))*(1.0-smoothstep(.45,1.0,t)));
   }
   if(land>.0){
    // Low, fleeting contact spray directly below the airborne flecks.
    vec2 foot=(tex-vec2(0.,-.78))/vec2(.20+.45*impactAge,.105);
    mask=max(mask,.16*land*exp(-dot(foot,foot))*(1.-smoothstep(.03,.56,impactAge)));
   }
  }
  float alpha=mask*strength;
  if(alpha<.002)discard;
  vec3 tint=mix(vec3(.63,.75,.83),vec3(.65,.60,.53),RainFallout)*max(.22,Daylight);
  if(impactKind>3.5||impactKind>1.5&&impactKind<2.5)
   tint+=vec3(.25,.19,.14)*(1.-.63*RainFallout)*Daylight*storm;
  tint=cloudTransparentColor(tint,axial,Viewport);color=vec4(tint*alpha,alpha);return;
 }
 float scale=inversesqrt(1.0+4.0*footprint*footprint);
 float tail=(1.0-smoothstep(.42,1.0,tex.y))*smoothstep(-1.0,.22,tex.y);
 float rain=max(.88,scale)*exp(-tex.x*tex.x*12.0*scale*scale)*tail;
 float flake=exp(-dot(tex,tex)*3.5)*(1.0-smoothstep(.7,1.0,length(tex)));
 float alpha=mix(rain*rainOpacity,flake*.8,snow)*strength;
 if(!(alpha>=.002))discard;
 // A soft shaded side against the sky, reflected highlights against terrain.
 float brightSky=(1.0-storm)*smoothstep(.24,.64,Daylight)*smoothstep(28.,90.,limit);
 vec3 silver=mix(vec3(.34,.44,.53),vec3(.93,.96,1.),smoothstep(.08,.35,tex.x));
 vec3 dim=vec3(.79,.86,.92)*mix(.130,.93,smoothstep(.23,.84,Daylight));
 vec3 rainTint=mix(dim,silver,brightSky);
 float closeGlint=(1.-smoothstep(3.,8.,length(relativePoint)))*smoothstep(.06,.24,tex.x);
 rainTint=mix(rainTint,vec3(.98,.99,1.)*max(.16,Daylight),.72*closeGlint);
 if(RainFallout>0.0){
  float luma=dot(rainTint,vec3(.2126,.7152,.0722));
  rainTint=mix(rainTint,vec3(.99,.82,.68)*luma,.72*clamp(RainFallout,0.0,1.0));
 }
 vec3 tint=mix(rainTint,vec3(.92,.95,1.0)*Daylight,snow);
 tint=cloudTransparentColor(tint,axial,Viewport);
 color=vec4(tint*alpha,alpha);
}
