#version 330 core
uniform samplerBuffer Surface;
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
 int column=gl_InstanceID/8,layer=gl_InstanceID&7;ivec2 local=ivec2(column&15,column>>4),cell=GridOrigin+local;
 vec4 surface=texelFetch(Surface,(cell.x&15)+((cell.y&15)<<4));uint hash=cellHash(cell);
 vec2 jitter=.5+vec2(float(hash&1023u),float((hash>>10u)&1023u))*(3.0/1024.0);
 vec2 horizontal=GridRelative+vec2(local)*4.0+jitter;
 snow=surface.g<0.0?1.0:0.0;storm=surface.a;
 float amount=clamp(abs(surface.g),0.0,1.0);
 // Continuous drizzle -> moderate -> heavy rain. A fixed eight layers/column
 // is the worst-case budget; spatially stable ranks fade extra layers in.
 float intensity=smoothstep(.08,.90,amount);
 float layers=1.0+7.0*intensity;
 int rank=(layer+int((hash>>24u)&7u))&7;
 float presence=smoothstep(0.0,1.0,layers-float(rank));
 if(snow>.5)presence=layer<2?1.0:0.0;
 strength=amount*presence;
 float seed=float((hash>>20u)&1023u)/1024.0;
 float worldY=floor(CameraHeight/96.0)*96.0+fract(seed+float(layer)*mix(.125,.5,snow)-mix(FallPhase.x,FallPhase.y,snow))*96.0;
 if(worldY<CameraHeight-48.0)worldY+=96.0;if(worldY>CameraHeight+48.0)worldY-=96.0;
 float distance=length(vec3(horizontal.x,worldY-CameraHeight,horizontal.y));
 tex=CORNERS[gl_VertexID];
 vec3 centre=vec3(horizontal.x,worldY-CameraHeight,horizontal.y);
 vec3 right=normalize(InverseView[0].xyz),up=normalize(InverseView[1].xyz);
 float width=mix(mix(.012,.035,intensity),.065,snow)*(1.0+distance*.008);
 vec3 fall=normalize(vec3(-mix(.035,.20,intensity)-storm*.04,-1.0,-mix(.0105,.060,intensity)));
 vec3 along=mix(fall*(.25+intensity*.9+storm*.25),up*(.065+distance*.0004),snow);
 relativePoint=centre+right*tex.x*width+along*tex.y;
 strength*=1.0-smoothstep(20.0,32.0,length(horizontal));strength*=1.0-smoothstep(36.0,47.0,abs(worldY-CameraHeight));
 // The same exact column position is sampled by the CPU: no diagonal streak reaches below its roof.
 if(strength<=.005 || worldY-1.5<surface.r || worldY>surface.b)strength=0.0;
 vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
 gl_Position=strength>0.0?clip:vec4(2.0,2.0,2.0,1.0);
}
