#version 330 core
#include "storm_light.glsl"
uniform mat4 ViewProjection,InverseView;
uniform float CameraHeight;
uniform vec2 Viewport;
out vec3 relativePoint;
out vec2 tex;
out float strength,axial;
const vec2 CORNERS[6]=vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
uint hash(uint n){n=(n^(n>>16u))*2246822519u;n=(n^(n>>13u))*3266489917u;return n^(n>>16u);}
vec3 spine(float t,int node,int seed,float span){uint a=hash(uint(node+seed)),b=hash(a);float taper=sin(t*3.14159265);
 return vec3((float(a&65535u)/65535.0-.5)*90.0*taper,-t*span,(float(b&65535u)/65535.0-.5)*90.0*taper);}
void main(){
 int bolt=gl_InstanceID/24,segment=gl_InstanceID%24,seed=int(StormShape[bolt].y);float span=StormShape[bolt].x;
 vec3 a,b;if(segment<16){a=spine(float(segment)/16.0,segment,seed,span);b=spine(float(segment+1)/16.0,segment+1,seed,span);}
 else{int branch=(segment-16)/4,k=(segment-16)%4;float t=float(k)/4.0,u=float(k+1)/4.0;
  int anchor=branch==0?6:10;vec3 start=spine(float(anchor)/16.0,anchor,seed,span);
  vec3 end=vec3(branch==0?-250.0:220.0,-span*.25,branch==0?120.0:-190.0);
  a=start+end*t+spine(t,k,seed+branch+77,30.0);b=start+end*u+spine(u,k+1,seed+branch+77,30.0);}
 vec3 origin=StormOrigin[bolt].xyz-vec3(0,CameraHeight,0);a+=origin;b+=origin;
 vec3 right=normalize(cross(b-a,-(a+b)*.5));if(any(isnan(right))||dot(right,right)<.5)right=normalize(InverseView[0].xyz);
 tex=CORNERS[gl_VertexID];float width=max(1.5,length((a+b)*.5)/max(Viewport.y,1.0)*.55);
 relativePoint=mix(a,b,tex.y*.5+.5)+right*tex.x*width*3.0;
 strength=StormOrigin[bolt].w*(segment<16?1.0:.55);
 vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
 // Terrain visibility is resolved from scene/mesh/DH depth in the fragment shader.
 // Do not let vanilla's short far plane remove distant regional lightning first.
 clip.z=min(clip.z,clip.w);gl_Position=clip;
}
