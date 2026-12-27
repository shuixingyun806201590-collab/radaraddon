#version 330 core
uniform samplerBuffer Surface;
uniform ivec2 GridOrigin,FarOrigin,RainBands,FallCycle;
uniform vec2 GridRelative,FarRelative,FallPhase,RainSlant,Viewport;
uniform float CameraHeight,ImpactTime;
uniform mat4 ViewProjection,InverseView;
out vec2 tex;
out vec3 relativePoint;
out float strength,snow,storm,axial;
out float impactKind,impactAge,impactSeed,rainOpacity;
const vec2 CORNERS[6]=vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
uint cellHash(ivec2 cell){uint v=uint(cell.x)*1973u+uint(cell.y)*9277u+89173u;v=(v^(v>>16u))*2246822507u;return v^(v>>13u);}
uint dropHash(uint value){value^=value>>16u;value*=2246822507u;value^=value>>13u;value*=3266489909u;return value^(value>>16u);}
// A column's identity never depends on the number of layers drawn this frame.
void main(){
 tex=CORNERS[gl_VertexID];impactKind=impactAge=impactSeed=0.0;snow=storm=rainOpacity=0.0;
 int nearCount=RainBands.x*256,dropCount=nearCount+RainBands.y*256;
 // The outer grid's (-8,-8) corner is at least 84*sqrt(2) metres
 // from the eye, beyond the 80 m cutoff. Reuse one culled instance.
 if(gl_InstanceID==nearCount && RainBands.y>0){
  impactKind=-1.0;strength=axial=0.0;relativePoint=vec3(0.0);
  gl_Position=vec4(tex,0.0,1.0);return;
 }
 if(gl_InstanceID>=dropCount){
  int id=gl_InstanceID-dropCount,event=id&255;
  vec4 point=texelFetch(Surface,512+event*2),life=texelFetch(Surface,513+event*2);
  bool foam=id>=256;
  float age=mod(ImpactTime-life.x+4096.0,4096.0);
  if(point.w<.5||age>=life.w||(foam&&(point.w>1.5||age>=.44*life.w))){
   strength=0.0;gl_Position=vec4(2.0,2.0,2.0,1.0);return;
  }
  impactKind=foam?3.0:point.w;impactAge=age/life.w;impactSeed=life.z;
  vec3 centre=vec3(GridRelative.x+point.x,point.y-CameraHeight,GridRelative.y+point.z);
  float t=impactAge,medium=smoothstep(.30,.56,life.y);
  storm=smoothstep(.65,.91,life.y);
  float reach=18.0+8.0*medium+6.0*storm;
  if(impactKind<1.5){
   float radius=.026+(.25+.026*medium+.035*storm)*(.82+.32*impactSeed)*t;
   relativePoint=centre+vec3(tex.x*radius,0.0,tex.y*radius);
  }else{
   vec3 right=normalize(InverseView[0].xyz),up=normalize(InverseView[1].xyz);
   if(foam)impactAge=t/.44;
   centre.y+=.073;
   vec2 size=vec2(.134,.081);
   relativePoint=centre+right*tex.x*size.x+up*tex.y*size.y;
  }
  strength=mix(.78,1.0,life.y)*(1.0-smoothstep(.76*reach,reach,length(centre.xz)));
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
 rainOpacity=.415-.055*medium-.015*storm;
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
 // Keep three times as many close drops in the visible band at the
 // same draw budget and fall speed. Snow and the outer ring retain 96 m.
 float repeats=(!distant&&snow<.5)?3.0:1.0;
 float span=96.0/repeats;
 float group=float(layer&3)*.25+float((layer>>2)&1)*.125+float(layer>>3)*.0625;
 float offset=fract(float((hash>>20u)&1023u)/1024.0+mix(group,float(layer)*.5,snow)+float(perLayer&255u)/8192.0)*span;
 float phase=mix(FallPhase.x,FallPhase.y,snow);
 float band=floor((CameraHeight+.5*span-offset+phase*96.0)/span);
 float worldY=band*span+offset-phase*96.0;
 uint cycle=uint(snow>.5?FallCycle.y:FallCycle.x)*uint(repeats)+uint(int(band));
 uint random=dropHash(perLayer^cycle*2246822507u);
 vec2 jitter=.1+vec2(float(random&65535u),float(random>>16u))*(.8/65536.0);
 vec2 slope=vec2(0.0);
 float coreWidth=mix(.010,.018,amount);
 float width=mix(coreWidth*min(1.8,1.0+d*.003),.065,snow);
 float halfLength=.26+.36*amount+.14*storm;
 // Long, striped sheets projected as spokes when looking up. Use all
 // bands for independent drops. The volume still owns distant extinction.
 if(snow<.5){
  float tilt=.235+.025*medium+.08*storm;
  slope=RainSlant*(tilt/max(.07,length(RainSlant)));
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
 if(snow<.5)strength*=smoothstep(1.2,2.8,length(centre));
 vec3 fall=normalize(vec3(-slope.x,-1.0,-slope.y));
 vec3 facing=cross(fall,centre);
 vec3 right=dot(facing,facing)>.000001?normalize(facing):normalize(InverseView[0].xyz);
 vec3 up=normalize(InverseView[1].xyz);
 if(snow>.5)right=normalize(InverseView[0].xyz);
 vec3 along=mix(fall*halfLength,up*(.065+length(centre)*.0004),snow);
 float clearance=abs(along.y)+abs(right.y*width);
 if(worldY-max(mix(.04,1.5,snow),clearance)<surface.r||worldY>surface.b)strength=0.0;
 relativePoint=centre+right*tex.x*width+along*tex.y;
 strength*=1.0-smoothstep(.375*span,.49*span,abs(worldY-CameraHeight));
 vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
 if(snow<.5&&strength>.002&&clip.w>.01){
  // A subpixel quad can miss the pixel centre completely, leaving a dotted line.
  // Pad only the raster footprint. Keep the actual drop, roof and depth tests in world space.
  vec4 lateral=ViewProjection*vec4(right,0.0);
  vec2 axis=(lateral.xy-clip.xy*(lateral.w/clip.w))*Viewport;
  float pixels=max(length(axis),.001);
  float halfPixels=width*pixels/(2.0*clip.w);
  float support=mix(1.34,1.02,medium);
  clip.xy+=axis*(max(0.0,support-halfPixels)*2.0*clip.w*tex.x/pixels)/Viewport;
  rainOpacity*=mix(.57,1.0,smoothstep(.05,.66*support,halfPixels));
  // Limit angular streak length, particularly when looking into the wind.
  float overhead=smoothstep(.48,.96,abs(InverseView[2].y));
  float depth=max(1.0,-dot(centre,InverseView[2].xyz));
  float exposure=mix(.056,.032,overhead)*(.80+.40*float(random&255u)/255.0);
  tex.y*=max(1.0,halfLength/(depth*exposure));
 }
 gl_Position=strength>.002?clip:vec4(2.0,2.0,2.0,1.0);
}
