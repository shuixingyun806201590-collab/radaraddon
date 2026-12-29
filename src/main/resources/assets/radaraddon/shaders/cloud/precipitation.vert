#version 330 core
#include "ship_roof.glsl"
uniform samplerBuffer Surface;
uniform ivec2 GridOrigin,FarOrigin,RainBands,FallCycle;
uniform vec2 GridRelative,FarRelative,FallPhase,RainSlant,Viewport;
uniform float CameraHeight,ImpactTime;
uniform vec3 CameraMotion;
uniform int PackRain,Sheltered;
uniform mat4 ViewProjection,InverseView;
out vec2 tex;
out vec3 relativePoint;
out float strength,snow,storm,axial;
out float impactKind,impactAge,impactSeed,rainOpacity;
const vec2 CORNERS[6]=vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
uint cellHash(ivec2 cell){uint v=uint(cell.x)*1973u+uint(cell.y)*9277u+89173u;v=(v^(v>>16u))*2246822507u;return v^(v>>13u);}
uint dropHash(uint value){value^=value>>16u;value*=2246822507u;value^=value>>13u;value*=3266489909u;return value^(value>>16u);}
// Looking along a falling drop foreshortens it to a point. Use the outer
// grid's unused rim for a short wind-driven exposure above the observer.
// Positions wrap on whole world cells, not in screen coordinates.
void overheadDrop(int index,float lift){
 strength=axial=0.;relativePoint=vec3(0.);
 gl_Position=vec4(2.,2.,2.,1.);
 if(lift<=.001||Sheltered!=0)return;
 uint h=dropHash(uint(index)+7163u),v=dropHash(h);
 vec2 eye=vec2(GridOrigin&ivec2(3))*4.-GridRelative;
 vec2 start=vec2(float(h&65535u),float(h>>16u))/4096.;
 vec2 xz=mod(start-eye+8.,16.)-8.;
 // Integer periods over the 4096-tick wrap, independent of camera travel.
 float velocity=2.25+float(int(h%577u)-288)/512.;
 float y=2.+mod(8.*float(v&65535u)/65536.-CameraHeight-velocity*ImpactTime,8.);
 float fade=(1.-smoothstep(5.8,8.,max(abs(xz.x),abs(xz.y))))*
            smoothstep(2.,3.3,y)*(1.-smoothstep(8.4,10.,y));
 if(fade<.005)return;
 ivec2 cell=GridOrigin+ivec2(floor((xz-GridRelative)*.25));
 vec4 site=texelFetch(Surface,(cell.x&15)+((cell.y&15)<<4));
 float wet=smoothstep(.06,.9,site.g);
 if(site.g<=.01 || CameraHeight+y<=max(site.r,shipRoof(xz))+.36 || CameraHeight+y>=site.b-.36)return;
 vec3 p=vec3(xz.x,y,xz.y);
 vec3 side=InverseView[0].xyz,top=InverseView[1].xyz;
 float d=-dot(InverseView[2].xyz,p);
 if(d<1.)return;
 vec3 wind=vec3(-RainSlant.x,0.,-RainSlant.y)-CameraMotion*(1.-smoothstep(6.,10.,d))*.14;
 vec2 axis=vec2(dot(wind,side),dot(wind,top));
 axis=dot(axis,axis)>.00001?normalize(axis):vec2(.7,-.714);
 float tilt=(float((v>>16u)&255u)/255.-.5)*.57;
 axis=normalize(axis+vec2(-axis.y,axis.x)*tilt);
 float span=(.014+.013*float(v>>24u)/255.)*min(d,10.);
 vec2 delta=axis*span*tex.y+vec2(-axis.y,axis.x)*max(.009,1.56*d/Viewport.y)*tex.x;
 relativePoint=p+delta.x*side+delta.y*top;
 vec4 clip=ViewProjection*vec4(relativePoint,1.);
 float edge=max(abs(clip.x),abs(clip.y))/d;
 strength=lift*fade*(1.-.36*smoothstep(.67,1.1,edge))*smoothstep(.01,.09,site.g);
 storm=smoothstep(.65,.91,site.g);
 rainOpacity=mix(.115,.29,wet);
 if(PackRain!=0)strength*=.62*smoothstep(.35,.72,site.g);
 axial=clip.w;gl_Position=clip;
}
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
  if(point.w>0.){
   float deck=shipRoof(GridRelative+point.xz);
   if(point.w>2.5){
    // A moving deck must not leave suspended spray over the water.
    if(abs(deck-point.y)>.5)point.w=0.;
    else {point.w=2.;point.y=deck+.012;}
   }else if(point.y<deck)point.w=0.;
  }
  float age=mod(ImpactTime-life.x+4096.0,4096.0);
  // Reuse the second quad of a ground event for a delayed spray puff.
  // Water keeps its thin ring and the original short asymmetrical fan.
  bool spray=foam&&point.w>1.5;
  if(point.w<.5||age>=life.w||(spray?life.y<.53:(foam&&age>=.44*life.w))){
   strength=0.0;gl_Position=vec4(2.0,2.0,2.0,1.0);return;
  }
  impactKind=spray?4.0:(foam?3.0:point.w);impactAge=age/life.w;impactSeed=life.z;
  vec3 centre=vec3(GridRelative.x+point.x,point.y-CameraHeight,GridRelative.y+point.z);
  float t=impactAge,medium=smoothstep(.30,.56,life.y);
  storm=smoothstep(.65,.91,life.y);
  float reach=18.0+8.0*medium+6.0*storm;
  if(impactKind<1.5){
   float radius=.026+(.25+.026*medium+.035*storm)*(.82+.32*impactSeed)*t;
   relativePoint=centre+vec3(tex.x*radius,0.0,tex.y*radius);
  }else{
   vec3 right=normalize(InverseView[0].xyz),up=normalize(InverseView[1].xyz);
   if(foam&&!spray)impactAge=t/.44;
   float kick=foam?1.:1.+.26*medium+.67*storm;
   vec2 size=vec2(.134+.035*storm*float(!foam),.081*kick);
   if(spray){
    centre.xz-=RainSlant*(.15+1.6*t);
    centre.y+=.025+.125*t;
    size=vec2(.092+.23*t,.045+.102*t);
   }else centre.y+=.073*kick;
   relativePoint=centre+right*tex.x*size.x+up*tex.y*size.y;
  }
  strength=mix(.78,1.0,life.y)*(1.0-smoothstep(.76*reach,reach,length(centre.xz)));
  if(spray)strength*=smoothstep(.53,.89,life.y);
  if(PackRain!=0)strength*=.84*smoothstep(.35,.72,life.y);
  vec4 clip=ViewProjection*vec4(relativePoint,1.0);axial=clip.w;
  gl_Position=strength>.002?clip:vec4(2.0,2.0,2.0,1.0);return;
 }
 bool distant=gl_InstanceID>=nearCount;
 int id=distant?gl_InstanceID-nearCount:gl_InstanceID;
 int bands=distant?RainBands.y:RainBands.x;
 int column=id/bands,layer=id-column*bands;
 ivec2 local=ivec2(column&15,column>>4),cell=(distant?FarOrigin:GridOrigin)+local;
 float lift=smoothstep(.48,.94,-InverseView[2].y);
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
 if(distant)rainOpacity*=mix(.22,.68,smoothstep(.22,.78,amount));
 float layers=8.0+4.0*smoothstep(.35,.70,amount)+4.0*smoothstep(.70,1.0,amount);
 float presence=smoothstep(0.0,1.0,layers-float(layer));
 if(snow>.5)presence=!distant&&layer<2?1.0:0.0;
 float d=length(base+.5);
 // Minimum separation for any two points in the eye cell and this
 // 12 m cell. Only reuse slots that can never enter the 80 m fade.
 if(distant&&lift>.001){
  vec2 gap=12.*max(abs(vec2(local)-8.)-1.,vec2(0.));
  if(dot(gap,gap)>6400.){overheadDrop(id,lift);return;}
 }
 float blend=smoothstep(20.0,28.0,d);
 float range=distant?blend*(1.0-smoothstep(28.0+12.0*medium+8.0*storm,44.0+20.0*medium+16.0*storm,d))
                     :1.0-(snow>.5?smoothstep(20.0,32.0,d):blend);
 strength=mix(smoothstep(.01,.02,amount),amount,snow)*presence*range;
 // Packs keep their own snow and drizzle and supply the base in a storm.
 if(PackRain!=0)strength*=smoothstep(.35,.72,surface.g)*(distant?.26:.62);
 if(strength<=.002){strength=0.0;gl_Position=vec4(2.0,2.0,2.0,1.0);return;}
 uint perLayer=dropHash(hash^(uint(layer)+1u)*2654435769u);
 // Keep three times as many close drops in the visible band at the
 // same draw budget and fall speed. Snow and the outer ring retain 96 m.
 float repeats=(!distant&&snow<.5)?(layer>=12?4.0:3.0):1.0;
 float span=96.0/repeats;
 float group=float(layer&3)*.25+float((layer>>2)&1)*.125+float(layer>>3)*.0625;
 float offset=fract(float((hash>>20u)&1023u)/1024.0+mix(group,float(layer)*.5,snow)+float(perLayer&255u)/8192.0)*span;
 float phase=mix(FallPhase.x,FallPhase.y,snow);
 uint turns=uint(snow>.5?FallCycle.y:FallCycle.x);
 float rate=1.;
 if(snow<.5){
  // The low six turns and the fractional phase suffice for 1/64 rates.
  // Preserve the full cycle for the hash even when the clock wraps.
  uint steps=48u+(perLayer%33u);
  rate=float(steps)/64.;
  float local=(float(turns&63u)+phase)*rate;
  turns=(turns>>6u)*steps+uint(floor(local));
  phase=fract(local);
  offset=float((perLayer>>8u)&65535u)*(span/65536.);
 }
 float band=floor((CameraHeight+.5*span-offset+phase*96.0)/span);
 float worldY=band*span+offset-phase*96.0;
 uint cycle=turns*uint(repeats)+uint(int(band));
 uint random=dropHash(perLayer^cycle*2246822507u);
 vec2 jitter=.1+vec2(float(random&65535u),float(random>>16u))*(.8/65536.0);
 vec2 slope=vec2(0.0);
 float coreWidth=mix(.010,.018,amount);
 float width=mix(coreWidth*min(1.8,1.0+d*.003),.065,snow);
 float halfLength=.26+.36*amount+.14*storm;
 float nearEye=1.-smoothstep(4.,10.,length(vec3(base+.5,worldY-CameraHeight)));
 vec3 fall=vec3(0.,-1.,0.);
 // Long, striped sheets projected as spokes when looking up. Use all
 // bands for independent drops. The volume still owns distant extinction.
 if(snow<.5){
  float tilt=.235+.14*medium+.117*storm;
  slope=RainSlant*(tilt/max(.07,length(RainSlant)));
  float flight=1.-smoothstep(6.,18.,length(vec3(base+.5,worldY-CameraHeight)));
  vec3 motion=vec3(-slope.x,-1.,-slope.y)-CameraMotion*(flight/(2.25*rate));
  float speed=length(motion);
  fall=motion/max(.04,speed);
  halfLength=min(.81,halfLength*mix(.72,1.31,smoothstep(.2,2.4,speed))
                 *(.76+.44*float(perLayer>>24u)/255.));
  rainOpacity*=.64+.46*float(dropHash(random)>>24u)/255.;
  // The toroidal grid is only an address for rain and roof data. Spread
  // centres over the whole surveyed cell instead of its one sampled block.
  base-=floor(sampled);
  jitter=.06+(jitter-.1)*((stepSize-.12)/.8);
  jitter+=slope*.18*sin(.7*worldY+jitter.y*6.283185);
  rainOpacity*=1.+.17*nearEye;
 }
 vec2 horizontal=base+jitter;
 vec3 centre=vec3(horizontal.x,worldY-CameraHeight,horizontal.y);
 if(snow<.5)strength*=smoothstep(1.2,2.8,length(centre));
 // Shorten the vertical component of the *exposure* as it lines up
 // with the eye. Keep the wind vector and true falling centres intact.
 // This removes the radial vanishing point from the wide-angle corners.
 float windward=lift*medium*smoothstep(.025,.14,length(fall.xz));
 fall.y*=1.-.915*windward;
 vec3 facing=cross(fall,centre);
 vec3 right=dot(facing,facing)>.000001?normalize(facing):normalize(InverseView[0].xyz);
 vec3 up=normalize(InverseView[1].xyz);
 if(snow>.5)right=normalize(InverseView[0].xyz);
 vec3 along=mix(fall*halfLength,up*(.065+length(centre)*.0004),snow);
 float clearance=abs(along.y)+abs(right.y*width);
 if(worldY-max(mix(.04,1.5,snow),clearance)<max(surface.r,shipRoof(horizontal))||worldY>surface.b)strength=0.0;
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
  // Fade the radially projected component and its corner fragments while
  // the upper volume takes over. Keep the original trajectories for snow.
  rainOpacity*=1.-lift*medium*(.075+.22*smoothstep(.52,1.,max(abs(clip.x),abs(clip.y))/clip.w));
  // Limit angular streak length, particularly when looking into the wind.
  float overhead=smoothstep(.48,.96,abs(InverseView[2].y));
  float depth=max(1.0,-dot(centre,InverseView[2].xyz));
  float exposure=mix(.056,.032+.019*windward,overhead)*(.80+.40*float(random&255u)/255.0);
  tex.y*=max(1.0,halfLength/(depth*exposure));
 }
 gl_Position=strength>.002?clip:vec4(2.0,2.0,2.0,1.0);
}
