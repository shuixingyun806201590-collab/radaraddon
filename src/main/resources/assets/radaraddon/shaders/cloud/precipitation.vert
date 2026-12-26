#version 330 core
uniform samplerBuffer Surface;
uniform ivec2 GridOrigin,FarOrigin,RainBands,FallCycle;
uniform vec2 GridRelative,FarRelative,FallPhase,RainSlant;
uniform float CameraHeight,ImpactTime;
uniform mat4 ViewProjection,InverseView;
out vec2 tex;
out vec3 relativePoint;
out float strength,snow,storm,axial,veil;
out float impactKind,impactAge,impactSeed,rainOpacity;
flat out float curtainSlope;
const vec2 CORNERS[6]=vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
uint cellHash(ivec2 cell){uint v=uint(cell.x)*1973u+uint(cell.y)*9277u+89173u;v=(v^(v>>16u))*2246822507u;return v^(v>>13u);}
uint dropHash(uint value){value^=value>>16u;value*=2246822507u;value^=value>>13u;value*=3266489909u;return value^(value>>16u);}
// A column's identity never depends on the number of layers drawn this frame.
void main(){
 tex=CORNERS[gl_VertexID];impactKind=impactAge=impactSeed=0.0;snow=storm=veil=rainOpacity=curtainSlope=0.0;
 int nearCount=RainBands.x*256,dropCount=nearCount+RainBands.y*256;
 if(gl_InstanceID>=dropCount){
  int id=gl_InstanceID-dropCount,event=id&255;
  vec4 point=texelFetch(Surface,512+event*2),life=texelFetch(Surface,513+event*2);
  bool foam=id>=256;
  float age=mod(ImpactTime-life.x+4096.0,4096.0);
  if(point.w<.5||age>=life.w||(foam&&(point.w>1.5||life.y<=.65))){
   strength=0.0;gl_Position=vec4(2.0,2.0,2.0,1.0);return;
  }
  impactKind=foam?3.0:point.w;impactAge=age/life.w;impactSeed=life.z;
  vec3 centre=vec3(GridRelative.x+point.x,point.y-CameraHeight,GridRelative.y+point.z);
  float t=impactAge,medium=smoothstep(.30,.56,life.y);
  storm=smoothstep(.65,.91,life.y);
  float reach=18.0+8.0*medium+6.0*storm;
  if(impactKind<1.5){
   float radius=.035+(.30+.12*medium+.12*storm)*t;
   relativePoint=centre+vec3(tex.x*radius,0.0,tex.y*radius);
  }else{
   float arc=sin(t*3.14159265);
   vec3 right=normalize(InverseView[0].xyz),up=normalize(InverseView[1].xyz);
   centre.y+=foam?.045+.10*arc:.025+.16*arc;
   vec2 size=foam?vec2(.12+.24*t,.04+.075*arc):vec2(.045+.13*t,.025+.06*arc);
   relativePoint=centre+right*tex.x*size.x+up*tex.y*size.y;
  }
  // Event frequency already tracks the rain rate. Keep individual ripples visible.
  strength=max(.36,life.y)*(1.0-t)*(1.0-t)*(1.0-smoothstep(.76*reach,reach,length(centre.xz)));
  if(foam)strength*=storm;
  vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
  gl_Position=strength>.002?clip:vec4(2.0,2.0,2.0,1.0);return;
 }
 bool distant=gl_InstanceID>=nearCount;
 int id=distant?gl_InstanceID-nearCount:gl_InstanceID;
 int bands=distant?RainBands.y:RainBands.x;
 int column=id/bands,layer=id-column*bands;
 ivec2 local=ivec2(column&15,column>>4),cell=(distant?FarOrigin:GridOrigin)+local;
 int slot=(distant?256:0)+(cell.x&15)+((cell.y&15)<<4);
 vec4 surface=texelFetch(Surface,slot);
 uint hash=cellHash(cell);
 float stepSize=distant?12.0:4.0;
 vec2 sampled=.5+vec2(float(hash&1023u),float((hash>>10u)&1023u))*((stepSize-1.0)/1024.0);
 vec2 base=(distant?FarRelative:GridRelative)+vec2(local)*stepSize+floor(sampled);
 snow=surface.g<0.0?1.0:0.0;
 float amount=clamp(abs(surface.g),0.0,1.0);
 float medium=smoothstep(.30,.56,amount);
 storm=smoothstep(.65,.91,amount);
 // Match the CPU's 8/12/16 layer ceilings without shifting existing drops.
 rainOpacity=.40-.06*medium-.02*storm;
 float layers=8.0+4.0*smoothstep(.35,.70,amount)+4.0*smoothstep(.70,1.0,amount);
 float presence=smoothstep(0.0,1.0,layers-float(layer));
 if(snow>.5)presence=!distant&&layer<2?1.0:0.0;
 float d=length(base+.5);
 float blend=smoothstep(20.0,28.0,d);
 float range=distant?blend*(1.0-smoothstep(28.0+12.0*medium+8.0*storm,44.0+20.0*medium+16.0*storm,d))
                     :1.0-(snow>.5?smoothstep(20.0,32.0,d):blend);
 strength=mix(smoothstep(.01,.02,amount),amount,snow)*presence*range;
 if(strength<=.002){strength=0.0;gl_Position=vec4(2.0,2.0,2.0,1.0);return;}
 uint perLayer=dropHash(hash^(uint(layer)+1u)*2654435769u);
 // Distribute each group of four new drops over the same 96 m band. Adding a
 // layer never shifts existing rain or changes a cell's sampled roof.
 float group=float(layer&3)*.25+float((layer>>2)&1)*.125+float(layer>>3)*.0625;
 float offset=fract(float((hash>>20u)&1023u)/1024.0+mix(group,float(layer)*.5,snow)+float(perLayer&255u)/8192.0)*96.0;
 float phase=mix(FallPhase.x,FallPhase.y,snow);
 float band=floor((CameraHeight+48.0-offset+phase*96.0)/96.0);
 float worldY=band*96.0+offset-phase*96.0;
 uint cycle=uint(snow>.5?FallCycle.y:FallCycle.x)+uint(int(band));
 uint random=dropHash(perLayer^cycle*2246822507u);
 vec2 jitter=.1+vec2(float(random&65535u),float(random>>16u))*(.8/65536.0);
 vec2 slope=vec2(0.0);
 float coreWidth=mix(.010,.018,amount);
 float width=mix(coreWidth*min(1.8,1.0+d*.003),.065,snow);
 float halfLength=.26+.36*amount+.14*storm;
 // A soft vertical rain sheet inside one surveyed block. Its wind lines
 // are animated in the fragment shader, with no unsampled neighbouring roof.
 bool curtain=snow<.5&&(distant?layer==3:layer==15);
 float tilt=mix(.025,.08,smoothstep(.01,.35,amount))+.10*medium+.16*storm;
 vec2 wind=RainSlant*(tilt/max(.14,length(RainSlant)));
 if(curtain){
  // World anchored, not a 22 m streak racing through the player's field of view.
  // Fade out before switching bands when the camera changes altitude.
  worldY=floor((CameraHeight+24.0-offset)/48.0)*48.0+offset;
  veil=1.0;
  strength*=(distant?.26*medium+.74*storm:storm)*smoothstep(9.0,19.0,d)
            *(1.0-smoothstep(18.0,24.0,abs(worldY-CameraHeight)));
  width=.455;halfLength=distant?16.0:9.0;
  jitter=vec2(.5);
  impactSeed=float(perLayer&255u)/256.0;
 }else if(snow<.5){
  slope=wind;
  // Reserve the full swept width, shortening only the very steep streaks.
  // Bounce-free sub-cell drift is continuous and never wraps across a roof.
  float speed=max(abs(slope.x),abs(slope.y));
  // The landing position and length cannot depend on the camera distance.
  // Reserve the largest possible width at the edge of this ring.
  float bound=coreWidth*(1.0+(distant?80.0:28.0)*.003);
  halfLength=min(halfLength,(.375-bound)/max(.001,speed));
  vec2 drift=slope*.18;
  vec2 margin=vec2(bound+.003)+abs(slope)*halfLength+abs(drift);
  jitter=mix(margin,1.0-margin,jitter)+drift*sin(worldY*.74+jitter.y*6.283185);
 }
 vec2 horizontal=base+jitter;
 vec3 centre=vec3(horizontal.x,worldY-CameraHeight,horizontal.y);
 if(!curtain&&snow<.5)strength*=smoothstep(1.2,2.8,length(centre));
 vec3 fall=normalize(vec3(-slope.x,-1.0,-slope.y));
 vec3 facing=cross(fall,centre);
 vec3 right=dot(facing,facing)>.000001?normalize(facing):normalize(InverseView[0].xyz);
 vec3 up=normalize(InverseView[1].xyz);
 if(snow>.5)right=normalize(InverseView[0].xyz);
 vec3 along=mix(fall*halfLength,up*(.065+length(centre)*.0004),snow);
 float clearance=abs(along.y)+abs(right.y*width);
 if(curtain){
  curtainSlope=dot(wind,right.xz);
  float bottom=max(worldY-clearance,surface.r),top=min(worldY+clearance,surface.b);
  centre.y=(top+bottom)*.5-CameraHeight;along.y=(bottom-top)*.5;
  strength*=smoothstep(.05,2.0,top-bottom);
 }else if(worldY-max(1.5,clearance)<surface.r||worldY>surface.b)strength=0.0;
 relativePoint=centre+right*tex.x*width+along*tex.y;
 strength*=1.0-smoothstep(36.0,47.0,abs(worldY-CameraHeight));
 vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
 gl_Position=strength>.002?clip:vec4(2.0,2.0,2.0,1.0);
}
