#version 330 compatibility
/* DRAWBUFFERS:124 */
in vec2 uv;
uniform sampler2D depthtex0,colortex0;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
uniform vec3 fogColor,skyColor;
uniform float rainStrength,sunAngle;
uniform int isEyeInWater;
#include "/sea.glsl"
#include "/dh_ambient.glsl"
#endif
uniform mat4 gbufferProjection,gbufferProjectionInverse,gbufferModelViewInverse,gbufferPreviousModelView,gbufferPreviousProjection;
uniform vec3 cameraPosition,previousCameraPosition;
/*
const int colortex1Format = RG16F;
const int colortex2Format = R32F;
const int colortex3Format = RGBA16F;
*/
void main(){
 vec2 at=uv;
#if defined SR_ENABLE && SR_ENABLE == 1
 vec2 size=vec2(textureSize(colortex0,0));
 at=gl_FragCoord.xy/max(vec2(1.),floor(size/SR_UPSCALE_RATIO));
 if(any(greaterThan(at,vec2(1.)))) discard;
#endif
 vec4 scene=texture(colortex0,at);
 float z=texture(depthtex0,at).r;
 vec4 p=gbufferProjectionInverse*vec4(at*2.-1.,z*2.-1.,1.);
#ifdef DISTANT_HORIZONS
 if(z>=1.){
  float dh=texture(dhDepthTex0,at).r;
  if(dh<1.){
   p=dhProjectionInverse*vec4(at*2.-1.,dh*2.-1.,1.);
   vec3 view=p.xyz/max(p.w,1.e-6);
   vec3 relative=mat3(gbufferModelViewInverse)*view;
   float altitude=relative.y+cameraPosition.y;
   // A mesh or atmosphere pass may have drawn over the underwater DH
   // face. Resolve only water-coloured pixels with no vanilla owner.
   if(altitude<=63.2 && cameraPosition.y>63. && isEyeInWater==0){
       float blue=scene.b-max(scene.r,scene.g);
       float sea=smoothstep(.006,.050,blue)*smoothstep(52.,95.,-view.z);
       vec2 plane=relative.xz*clamp((cameraPosition.y-63.)/max(.01,-relative.y),0.,1.);
       float day=.16+.84*smoothstep(-.16,.24,sin(6.283185*sunAngle));
       vec3 air=mix(fogColor,skyColor,.28);
       float distanceXZ=length(plane);
       vec3 marine=seaSurface(plane+cameraPosition.xz,distanceXZ,air,day,rainStrength);
       // Ease into the low-contrast far horizon as the angular size of
       // each section shrinks. Preserve atmospheric extinction in storms.
       float haze=smoothstep(430.,1350.,distanceXZ);
       scene.rgb=mix(scene.rgb,mix(marine,air*vec3(.68,.80,.94),haze*.58),sea);
   } else if(altitude>63.5 || cameraPosition.y<62.){
       scene.rgb*=dhShade(at,-view.z);
   }
   z=clamp(.5+.5*(gbufferProjection[2].z+gbufferProjection[3].z*p.w/p.z)*-1.,0.,.999999);
  } else if(cameraPosition.y>63. && isEyeInWater==0){
   // Beyond a DH page only the mesh has colour. Bridge across dark-blue
   // ocean patches below the horizon. Keep sky, mountains and clouds intact.
   vec3 ray=mat3(gbufferModelViewInverse)*p.xyz;
   float blue=scene.b-max(scene.r,scene.g);
   if(ray.y<-.025*length(ray) && blue>.042 && scene.r<.49){
       vec2 plane=ray.xz*((cameraPosition.y-63.)/-ray.y);
       float d=length(plane);
       float weight=smoothstep(110.,240.,d)*(1.-smoothstep(1200.,2900.,d));
       weight*=smoothstep(.042,.085,blue)*(1.-smoothstep(.32,.49,scene.r));
       float day=.16+.84*smoothstep(-.16,.24,sin(6.283185*sunAngle));
       vec3 air=mix(fogColor,skyColor,.28);
       vec3 marine=seaSurface(plane+cameraPosition.xz,d,air,day,rainStrength);
       float haze=smoothstep(430.,1350.,d);
       scene.rgb=mix(scene.rgb,mix(marine,air*vec3(.68,.80,.94),haze*.58),weight);
   }
  }
 }
#endif
 vec3 w=mat3(gbufferModelViewInverse)*p.xyz;
 if(z<1.)w+=(cameraPosition-previousCameraPosition)*p.w;
 vec4 q=gbufferPreviousProjection*vec4(mat3(gbufferPreviousModelView)*w,p.w);
 vec2 motion=q.w>0.?(.5+.5*q.xy/q.w-at):vec2(0.);
 gl_FragData[0]=vec4(clamp(motion,-1.,1.),0.,1.);
 gl_FragData[2]=scene;
 gl_FragData[1]=vec4(z,0.,0.,1.);
}
