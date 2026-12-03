#version 330 core
uniform sampler2D Surface;
uniform ivec2 GridOrigin;
uniform vec2 GridRelative,FallPhase;
uniform float CameraHeight;
uniform mat4 ViewProjection,InverseView;
out vec2 tex;
out vec3 relativePoint;
out float strength,snow,storm,axial;
const vec2 CORNERS[6]=vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
uint cellHash(ivec2 cell){uint v=uint(cell.x)*1973u+uint(cell.y)*9277u+89173u;v=(v^(v>>16u))*2246822507u;return v^(v>>13u);}
void main(){
 int column=gl_InstanceID/2,layer=gl_InstanceID&1;ivec2 local=ivec2(column&15,column>>4),cell=GridOrigin+local;
 vec4 surface=texelFetch(Surface,cell&ivec2(15),0);uint hash=cellHash(cell);
 vec2 jitter=.5+vec2(float(hash&1023u),float((hash>>10u)&1023u))*(3.0/1024.0);
 vec2 horizontal=GridRelative+vec2(local)*4.0+jitter;
 snow=surface.g<0.0?1.0:0.0;storm=surface.a;strength=abs(surface.g);
 float seed=float((hash>>20u)&1023u)/1024.0;
 float worldY=floor(CameraHeight/96.0)*96.0+fract(seed+float(layer)*.5-mix(FallPhase.x,FallPhase.y,snow))*96.0;
 if(worldY<CameraHeight-48.0)worldY+=96.0;if(worldY>CameraHeight+48.0)worldY-=96.0;
 float distance=length(vec3(horizontal.x,worldY-CameraHeight,horizontal.y));
 tex=CORNERS[gl_VertexID];
 vec3 centre=vec3(horizontal.x,worldY-CameraHeight,horizontal.y);
 vec3 right=normalize(InverseView[0].xyz),up=normalize(InverseView[1].xyz);
 float width=mix(.025,.065,snow)*(1.0+distance*.008);
 vec3 fall=normalize(vec3(-.12,-1.0,-.036));
 vec3 along=mix(fall*(.75+storm*.6),up*(.065+distance*.0004),snow);
 relativePoint=centre+right*tex.x*width+along*tex.y;
 strength*=1.0-smoothstep(20.0,32.0,length(horizontal));strength*=1.0-smoothstep(36.0,47.0,abs(worldY-CameraHeight));
 // The same exact column position is sampled by the CPU: no diagonal streak reaches below its roof.
 if(strength<=.005 || worldY-1.5<surface.r || worldY>surface.b)strength=0.0;
 vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
 gl_Position=strength>0.0?clip:vec4(2.0,2.0,2.0,1.0);
}
