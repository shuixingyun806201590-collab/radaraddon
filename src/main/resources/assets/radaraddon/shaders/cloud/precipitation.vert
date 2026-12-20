#version 330 core
uniform samplerBuffer Surface;
uniform ivec2 GridOrigin,FallCycle;
uniform vec2 GridRelative,FallPhase,RainSlant;
uniform float CameraHeight,ImpactTime;
uniform mat4 ViewProjection,InverseView;
out vec2 tex;
out vec3 relativePoint;
out float strength,snow,storm,axial;
out float impactKind,impactAge,impactSeed;
const vec2 CORNERS[6]=vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
uint cellHash(ivec2 cell){uint v=uint(cell.x)*1973u+uint(cell.y)*9277u+89173u;v=(v^(v>>16u))*2246822507u;return v^(v>>13u);}
uint dropHash(uint value){value^=value>>16u;value*=2246822507u;value^=value>>13u;value*=3266489909u;return value^(value>>16u);}
void main(){
 tex=CORNERS[gl_VertexID];impactKind=impactAge=impactSeed=0.0;snow=storm=0.0;
 if(gl_InstanceID>=2048){
  int event=gl_InstanceID-2048;
  vec4 point=texelFetch(Surface,256+event*2),life=texelFetch(Surface,257+event*2);
  float age=mod(ImpactTime-life.x+4096.0,4096.0);
  impactKind=point.w;impactAge=age/max(life.w,1.0);impactSeed=life.z;
  vec3 centre=vec3(GridRelative.x+point.x,point.y-CameraHeight,GridRelative.y+point.z);
  float t=clamp(impactAge,0.0,1.0);
  if(impactKind<1.5){
   float radius=.035+.32*t;
   relativePoint=centre+vec3(tex.x*radius,0.0,tex.y*radius);
  }else{
   float arc=sin(t*3.14159265);
   vec3 right=normalize(InverseView[0].xyz),up=normalize(InverseView[1].xyz);
   centre.y+=.025+.16*arc;
   relativePoint=centre+right*tex.x*(.045+.13*t)+up*tex.y*(.025+.06*arc);
  }
  strength=life.y*(1.0-t)*(1.0-t)*(1.0-smoothstep(8.0,11.0,length(centre.xz)));
  if(impactKind<.5||age>=life.w||age<0.0)strength=0.0;
  vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
  gl_Position=strength>.002?clip:vec4(2.0,2.0,2.0,1.0);return;
 }
 int column=gl_InstanceID/8,layer=gl_InstanceID&7;ivec2 local=ivec2(column&15,column>>4),cell=GridOrigin+local;
 vec4 surface=texelFetch(Surface,(cell.x&15)+((cell.y&15)<<4));uint hash=cellHash(cell);
 vec2 sampled=.5+vec2(float(hash&1023u),float((hash>>10u)&1023u))*(3.0/1024.0);
 snow=surface.g<0.0?1.0:0.0;storm=surface.a;
 float amount=clamp(abs(surface.g),0.0,1.0),intensity=smoothstep(.08,.90,amount);
 // Rain visibility is independent of its physical amount after a short, continuous
 // onset. Multiplying faint rain by both sparse layers and faint alpha hid drizzle.
 float layers=4.0+4.0*sqrt(intensity);
 int rank=(layer+int((hash>>24u)&7u))&7;
 float presence=smoothstep(0.0,1.0,layers-float(rank));
 if(snow>.5)presence=float(layer)<2.+5.*storm*intensity?1.0:0.0;
 float rainVisibility=smoothstep(.01,.10,amount)*mix(.48,1.0,intensity);
 strength=mix(rainVisibility,amount,snow)*presence;
 uint perLayer=dropHash(hash^(uint(layer)+1u)*2654435769u);
 float offset=fract(float((hash>>20u)&1023u)/1024.0+float(layer)*mix(.125,.5,snow)+float(perLayer&255u)/8192.0)*96.0;
 float phase=mix(FallPhase.x,FallPhase.y,snow);
 float band=floor((CameraHeight+48.0-offset+phase*96.0)/96.0);
 float worldY=band*96.0+offset-phase*96.0;
 // Integer world-height bands compensate phase wrapping. Surviving drops keep their identity
 // across timer wrap and camera motion; only drops entering the faded edge get a new seed.
 uint cycle=uint(snow>.5?FallCycle.y:FallCycle.x)+uint(int(band));
 uint random=dropHash(perLayer^cycle*2246822507u);
 vec2 jitter=.1+vec2(float(random&65535u),float(random>>16u))*(.8/65536.0);
 // Short, staggered wind tracks. Keep the whole slanted quad within the
 // sampled roof cell, including its width and the longest storm streak.
 vec2 slope=vec2(0.0);
 if(snow<.5){
  slope=clamp(RainSlant*.39,vec2(-.075),vec2(.075));
  float lane=fract(worldY/5.0+jitter.x);
  vec2 margin=vec2(.087)+abs(slope)*4.45;
  jitter=mix(margin,1.0-margin,jitter)+slope*((lane-.5)*5.0);
  strength*=smoothstep(0.0,.07,min(lane,1.0-lane));
 }
 if(snow>.5){
  float spin=worldY*.58+6.2831853*jitter.x;
  jitter=.5+(jitter-.5)*.40+vec2(sin(spin),cos(spin))*.19;
 }
 // Layer/cycle variation stays inside the exact block whose roof the CPU sampled.
 vec2 horizontal=GridRelative+vec2(local)*4.0+floor(sampled)+jitter;
 vec3 centre=vec3(horizontal.x,worldY-CameraHeight,horizontal.y);
 float distance=length(centre);
 vec3 fall=normalize(vec3(-slope.x,-1.0,-slope.y));
 vec3 facing=cross(fall,centre);
 vec3 right=dot(facing,facing)>.000001?normalize(facing):normalize(InverseView[0].xyz);
 vec3 up=normalize(InverseView[1].xyz);
 if(snow>.5)right=normalize(InverseView[0].xyz);
 float width=mix(mix(.026,.055,intensity),.065,snow)*(1.0+distance*.008);
 // The long axis follows the same wind track as the descending centre.
 vec3 along=mix(fall*(.55+intensity*1.10+storm*.25),up*(.065+distance*.0004),snow);
 if(snow<.5 && storm>.86 && amount>.72 && layer<3){
  along=up*(.067+distance*.001);
  right=normalize(InverseView[0].xyz);
  width=.052;
  snow=1.;
 }
 relativePoint=centre+right*tex.x*width+along*tex.y;
 strength*=1.0-smoothstep(20.0,32.0,length(horizontal));strength*=1.0-smoothstep(36.0,47.0,abs(worldY-CameraHeight));
 // The longer visible streak must fit above the sampled roof in every camera orientation.
 float roofClearance=max(1.5,abs(along.y)+abs(right.y*width));
 if(strength<=.005||worldY-roofClearance<surface.r||worldY>surface.b)strength=0.0;
 vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
 gl_Position=strength>0.0?clip:vec4(2.0,2.0,2.0,1.0);
}
