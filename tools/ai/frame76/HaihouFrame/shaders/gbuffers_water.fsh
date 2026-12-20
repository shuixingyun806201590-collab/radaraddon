#version 330 compatibility
/* DRAWBUFFERS:0 */
in vec4 tint;
in vec2 uv,lm;
uniform sampler2D gtexture,lightmap;
uniform float alphaTestRef;
in vec3 relativePos;
flat in int fluid;
uniform vec3 cameraPosition, fogColor, skyColor;
uniform float rainStrength, sunAngle;
uniform int isEyeInWater;
#include "/sea.glsl"
void main(){
 vec4 c=tint;
 c*=texture(gtexture,uv);
 c*=texture(lightmap,lm);
 if(c.a<alphaTestRef) discard;
 if(fluid==1 && isEyeInWater==0){
  float d=length(relativePos.xz);
  float level=1.-smoothstep(.25,1.,abs(cameraPosition.y+relativePos.y-63.));
  float t=level*smoothstep(11.,57.,d);
  float day=.16+.84*smoothstep(-.16,.24,sin(6.283185*sunAngle));
  vec3 air=mix(fogColor,skyColor,.28);
  vec3 sea=seaSurface(relativePos.xz+cameraPosition.xz,d,air,day,rainStrength);
  // Open water is viewed at a grazing angle from shore. Reduce
  // transmission before the opaque depth switches between LOD layers.
  float grazing=smoothstep(.20,.92,d/max(.01,length(relativePos)));
  float cover=level*(.42+.48*grazing)*smoothstep(2.,17.,d);
  c.rgb=mix(c.rgb,sea,.48*cover);
  c.a=mix(c.a,1.,cover);
  c=mix(c,vec4(sea,1.),t);
 }
 gl_FragData[0]=c;
}
