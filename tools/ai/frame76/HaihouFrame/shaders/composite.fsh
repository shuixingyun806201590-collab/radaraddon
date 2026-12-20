#version 330 compatibility
/* DRAWBUFFERS:124 */
in vec2 uv;
uniform sampler2D depthtex0,colortex0;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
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
 float z=texture(depthtex0,at).r;
 vec4 p=gbufferProjectionInverse*vec4(at*2.-1.,z*2.-1.,1.);
#ifdef DISTANT_HORIZONS
 if(z>=1.){
  float dh=texture(dhDepthTex0,at).r;
  if(dh<1.){
   p=dhProjectionInverse*vec4(at*2.-1.,dh*2.-1.,1.);
   z=clamp(.5+.5*(gbufferProjection[2].z+gbufferProjection[3].z*p.w/p.z)*-1.,0.,.999999);
  }
 }
#endif
 vec3 w=mat3(gbufferModelViewInverse)*p.xyz;
 if(z<1.)w+=(cameraPosition-previousCameraPosition)*p.w;
 vec4 q=gbufferPreviousProjection*vec4(mat3(gbufferPreviousModelView)*w,p.w);
 vec2 motion=q.w>0.?(.5+.5*q.xy/q.w-at):vec2(0.);
 gl_FragData[0]=vec4(clamp(motion,-1.,1.),0.,1.);
 gl_FragData[2]=texture(colortex0,at);
 gl_FragData[1]=vec4(z,0.,0.,1.);
}
