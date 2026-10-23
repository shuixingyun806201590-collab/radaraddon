precision highp float;
precision highp sampler3D;
in vec3 vLocal;
out vec4 outColor;
uniform sampler3D uNoise;
uniform sampler2D uDepth,uArt;
uniform vec2 uAtlasDims;
uniform float uFrame;
uniform mat4 uInvModel,uWorld,uInvViewProj;
uniform vec2 uResolution;
uniform float uTime,uAge,uOpacity,uDensity,uIntensity,uMode,uSteps;
uniform bool uBake;
float n(vec3 p){return texture(uNoise,p).r;}
float fbm(vec3 p){return n(p)*.57+n(p*2.03+vec3(.17,.3,.43))*.28+n(p*4.13)*.15;}
vec2 boxHit(vec3 ro,vec3 rd){vec3 a=(-.5-ro)/rd,b=(.5-ro)/rd;vec3 mn=min(a,b),mx=max(a,b);return vec2(max(max(mn.x,mn.y),mn.z),min(min(mx.x,mx.y),mx.z));}
vec4 art(vec2 uv){vec2 cell=vec2(mod(uFrame,uAtlasDims.x),floor(uFrame/uAtlasDims.x));return texture(uArt,vec2((cell.x+clamp(uv.x,.03,.97))/uAtlasDims.x,1.-(cell.y+clamp(uv.y,.03,.97))/uAtlasDims.y));}
float field(vec3 p){
 vec3 flow=p*1.85+vec3(uTime*.014,-uTime*.042,uTime*.009);
 vec3 warp=vec3(n(flow*.65),n(flow*.65+.31),n(flow*.65+.63))-.5;
 vec3 q=p+warp*.12;
 float f=fbm(flow+warp*.28);
 float shape;
 if(uMode<.5){
  // Several interpenetrating density lobes, then turbulent erosion: no hard sphere surfaces.
  shape=length(q*vec3(1.04,1.38,1.05))-.375;
  shape=min(shape,length((q-vec3(.20,-.04,.06))*vec3(1.3,1.7,1.3))-.27);
  shape=min(shape,length((q-vec3(-.20,.01,-.08))*vec3(1.3,1.7,1.3))-.28);
  shape+=.11*(f-.52);
 }else if(uMode<1.5){
  float theta=atan(q.z,q.x),r=length(q.xz);
  shape=length(q)-(.365+.035*sin(theta*7.0+q.y*13.0+uTime*.7));
  shape+=.28*(f-.50);
 }else{
  // Column narrows at the foot and rolls out into an irregular upper plume.
  float h=clamp((q.y+.45)/.9,0.,1.);
  float rad=.11+.23*smoothstep(.05,.7,h)-.14*smoothstep(.83,1.,h);
  vec2 drift=vec2(.06*sin(q.y*9.+uTime*.14),.04*cos(q.y*7.));
  shape=max(length(q.xz-drift)-rad,abs(q.y)-.43);
  shape=min(shape,length((q-vec3(.08,.18,-.04))*vec3(1.,1.5,1.1))-.31);
  shape=min(shape,length((q-vec3(-.12,.23,.05))*vec3(1.1,1.4,1.1))-.29);
  shape+=.20*(f-.50);
 }
 float originalMask=(art(fract(p.xy*1.9+vec2(.2,uTime*.035))).a+art(fract(p.zy*1.8+vec2(.6,uTime*.025))).a)*.5;
 return max(0.,-shape)*10.0*smoothstep(.25,.60,f+.22)*(.78+.44*originalMask);
}
void main(){
 vec3 ro=(uInvModel*vec4(cameraPosition,1)).xyz;vec3 rd=normalize(vLocal-ro);
 vec2 hit=boxHit(ro,rd);float lo=max(hit.x,0.),hi=hit.y;
 if(!uBake){
  float z=texture(uDepth,gl_FragCoord.xy/uResolution).r;
  vec4 wp=uInvViewProj*vec4(gl_FragCoord.xy/uResolution*2.-1.,z*2.-1.,1.);
  float tScene=length(wp.xyz/wp.w-cameraPosition)/length((uWorld*vec4(rd,0)).xyz);
  hi=min(hi,tScene);
 }
 if(hi<=lo)discard;
 float dt=(hi-lo)/uSteps;
 // Screen-stable dither breaks banding; timeline remains deterministic.
 float jitter=.5;
 vec4 acc=vec4(0.);
 for(int i=0;i<80;i++){
  if(float(i)>=uSteps||acc.a>.992)break;
  vec3 p=ro+rd*(lo+(float(i)+jitter)*dt);
  vec3 world=(uWorld*vec4(p,1)).xyz;
  if(!uBake&&world.y<.08)continue;
  float den=field(p)*uDensity;
  if(den<.01)continue;
  float light=clamp((den-field(p+vec3(-.06,.09,.045))*uDensity)*.72+.65,.18,1.25);
  vec3 color;
  if(uMode<.5)color=mix(vec3(.29,.33,.34),vec3(.79,.83,.80),light)*.92;
  else if(uMode<1.5){
   float v=fbm(p*2.6+vec3(0,-uTime*.11,0));
   float hot=clamp(1.-length(p)*2.25+(v-.50)*1.6-uAge*.65,0.,1.);
   vec3 fire=mix(vec3(.24,.012,.002),vec3(1.8,.23,.012),smoothstep(.08,.48,hot));
   fire=mix(fire,vec3(3.4,1.8,.28),smoothstep(.45,.75,hot));
   fire=mix(fire,vec3(5.5,4.8,3.1),smoothstep(.76,.98,hot));
   float dark=smoothstep(.30,.85,uAge)*smoothstep(.55,.78,v);
   vec4 sourceFire=art(fract(p.xy*1.7+.5));fire=mix(fire,sourceFire.rgb*3.2,sourceFire.a*.18);
   color=mix(fire*uIntensity,vec3(.045,.039,.035)*light,dark);
  }else color=mix(vec3(.008,.010,.013),vec3(.070,.078,.080),light)*(.75+.25*uAge);
  float alpha=(1.-exp(-den*dt*(uMode>.5&&uMode<1.5?9.:13.)))*uOpacity;
  acc.rgb+=(1.-acc.a)*color*alpha;acc.a+=(1.-acc.a)*alpha;
 }
 if(acc.a<.002)discard;
 outColor=vec4(acc.rgb/max(acc.a,.001),acc.a);
}
