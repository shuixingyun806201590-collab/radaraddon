#version 330 core
#include "light_terrain.glsl"
in vec3 wavePosition,waveShape;
uniform vec2 LayerSize;
uniform int WavePass,WaterMesh;
vec2 uv;
out vec4 colour;
uniform sampler2D Scene,Depth,Material,Light;
uniform mat4 InverseVP,VP;
uniform vec3 Eye,Sun;
uniform vec4 Climate; // daylight, precipitation, humidity haze, sky exposure
uniform vec2 Surface; // recent wetness, longer ocean response
uniform float Clock;
uniform int Mapped,Quality;

float sat(float x){return clamp(x,0.,1.);}
float hash(vec2 p){
    vec3 h=fract(p.xyx*vec3(.1031,.1099,.1137));
    h+=dot(h,h.yzx+31.7);
    return fract((h.x+h.y)*h.z);
}
// The lattice and the cell tags repeat together. Sampling either side of a
// 1024-block origin change therefore gives the same world-space pattern.
float field(vec2 p,float frequency){
    vec2 t=p*frequency;
    vec2 a=floor(t),b=fract(t);
    b=b*b*(3.-2.*b);
    vec4 ij=mod(a.xyxy+vec4(0,0,1,1),1024.*frequency);
    return mix(mix(hash(ij.xy),hash(ij.zy),b.x),mix(hash(ij.xw),hash(ij.zw),b.x),b.y);
}
vec3 unproject(vec2 q,float d){
    vec4 h=InverseVP*vec4(q*2.-1.,d*2.-1.,1.);
    return h.xyz/max(.000001,h.w);
}
vec3 reflection(vec3 p,vec3 r,vec3 fallback){
    if(Quality==0 || r.y<-.07)return fallback;
    // Fixed upper limit and no history. Reject near-plane, off-screen and
    // discontinuous hits instead of stretching the last column of the screen.
    vec4 origin=VP*vec4(p+vec3(0,.055,0),1.);
    vec4 delta=VP*vec4(r,0.);
    float prev=0.;
    int n=Quality==2?10:5;
    for(int k=1;k<=n;k++){
        float t=float(k)/float(n);
        float stepDist=.14+t*t*(Quality==2?25.:17.);
        vec4 v=origin+delta*stepDist;
        if(v.w<=.05)break;
        vec2 q=.5+.5*v.xy/v.w;
        vec2 edge=.5-abs(q-.5);
        if(min(edge.x,edge.y)<.003)break;
        float z=texture(Depth,q).r;
        if(z<.999999 && z*2.-1.<v.z/v.w){
            float lo=prev,hi=stepDist;
            for(int m=0;m<3;m++){
                float mid=.5*(lo+hi);
                vec4 h=origin+delta*mid;
                vec2 test=.5+.5*h.xy/h.w;
                if(texture(Depth,test).r*2.-1.<h.z/h.w)hi=mid;
                else lo=mid;
            }
            vec4 hit=origin+delta*hi;
            vec2 coord=.5+.5*hit.xy/hit.w;
            vec3 target=unproject(coord,texture(Depth,coord).r);
            vec3 error=target-(p+r*hi);
            float weight=smoothstep(0.,.08,min(edge.x,edge.y))*
                    (1.-smoothstep(.18,1.35+hi*.035,length(error)));
            weight*=smoothstep(.015,.16,target.y-p.y);
            return mix(fallback,texture(Scene,coord).rgb,weight*.93);
        }
        prev=stepDist;
    }
    return fallback;
}
vec3 surfaceLight(vec3 base,vec3 p,vec3 ray,vec3 sky,float dist,float sunPower){
    vec3 wp=Eye+p;
    ivec2 tag=ivec2(floor(wp.xz))&1023;
    vec4 cell=texelFetch(Material,tag&63,0);
    float dy=abs(wp.y-cell.x);
    if(cell.y<.5 || any(notEqual(tag,ivec2(cell.zw))) || dy>.105){if(WavePass!=0)discard;return base;}
    bool water=cell.y>2.5;
    if(water && WavePass==0 && WaterMesh!=0)return base;
    if(WavePass!=0 && !water)discard;
    float cover=(1.-smoothstep(21.,31.,dist))*(1.-smoothstep(.035,.105,dy));
    // Reject upright pixels touching the foot of a building or a player.
    vec2 pixel=1./vec2(textureSize(Depth,0));
    vec2 q=uv+vec2(0.,pixel.y);
    float adjacent=unproject(q,texture(Depth,q).r).y;
    if(abs(adjacent-p.y)>.046+dist*.0015){if(WavePass!=0)discard;return base;}
    float wet=Surface.x,wind=Surface.y;
    vec2 pos=wp.xz;
    if(WavePass!=0){p=wavePosition;pos=Eye.xz+p.xz;}
    float basin=field(pos,.5)*.63+field(pos,1.)*.37;
    if(Quality==2)basin=mix(basin,field(pos,4.),.16);
    float pool=smoothstep(.31,.60,basin+(wet-1.)*.4)*wet;
    bool earth=cell.y>1.5;
    if(!water){
        base*=1.-cover*wet*(earth?.26:.17);
        cover*=pool*(earth?.76:1.);
        if(cover<.01)return base;
    }
    // Phase periods close exactly after one game day. Cross-swell directions
    // use integer lattice wave numbers to keep crests continuous across rebases.
    float phase=Clock*.00523598776;
    float wave=sin(dot(pos,vec2(103,63))*.006135923+phase*185.);
    float crossWave=sin(dot(pos,vec2(-78,215))*.006135923-phase*271.);
    float ripples=field(pos+vec2(sin(phase*234.),cos(phase*234.))*.12,8.)-.5;
    vec2 slope=vec2(wave+.55*crossWave,.64*wave-crossWave)*(.017+.055*wind);
    slope+=vec2(ripples,basin-.5)*(.055+.14*wind);
    if(WavePass!=0)slope=slope*.57+waveShape.xy;
    if(!water)slope*=.09;
    slope+=vec2(ripples,basin-.5)*Climate.y*.045;
    vec3 normal=normalize(vec3(slope.x,1.,slope.y));
    vec3 reflected=reflect(ray,normal);
    float fresnel=pow(1.-sat(-dot(ray,normal)),4.);
    float highlight=pow(sat(dot(reflected,Sun)),water?96.:135.);
    vec3 env=sky*(.91-.27*sat(reflected.y));
    vec4 projected=VP*vec4(reflected,0.);
    vec2 lookup=.5+.5*projected.xy/max(projected.w,.01);
    if(projected.w>.01 && all(lessThan(abs(lookup-.5),vec2(.49))) && texture(Depth,lookup).r>.999999)
        env=mix(env,texture(Scene,lookup).rgb,.66);
    vec3 mirror=reflection(p,reflected,env);
    // Rough wet stone and soil scatter a part of the incoming skylight even
    // when a dark blade of grass fills the reflected ray.
    if(!water)mirror=mix(mirror,env,earth?.26:.15);
    float gain=water?.41+.49*fresnel:.46+.46*fresnel;
    vec3 result=mix(water?base*vec3(.56,.78,.83):base,mirror,gain);
    result+=vec3(1.,.87,.64)*highlight*sunPower*(water?.83:1.18);
    if(!water)result+=vec3(1.,.88,.63)*sunPower*.26*pow(sat(dot(reflected,Sun)),28.);
    if(water && wind>.25){
        float lace=field(pos+vec2(sin(phase*92.),cos(phase*92.))*.24,4.);
        float crest=.37*wave+.22*crossWave+.45*basin+.34*lace+.96*waveShape.z;
        float foam=smoothstep(1.01,1.28,crest)*smoothstep(.25,.94,wind);
        result=mix(result,sky*.64+vec3(.12,.16,.18)*Climate.x,foam*.78);
    }
    return mix(base,result,cover);
}
// Short directional contact shadow. Limit to near receivers and clamp the
// depth gap so distant silhouettes cannot project a screen-wide shadow.
float contact(vec3 p,float dist){
    if(Quality==0 || dist>26. || Sun.y<.015 || Climate.w<.04)return 0.;
    vec4 start=VP*vec4(p,1.),dir=VP*vec4(Sun,0.);
    float shade=0.;
    for(int j=1;j<=(Quality==2?4:2);j++){
        float t=.095*float(j*j);
        vec4 test=start+dir*t;
        vec2 q=.5+.5*test.xy/max(test.w,.01);
        if(test.w<=.1 || any(greaterThan(abs(q-.5),vec2(.497))))break;
        float z=texture(Depth,q).r;
        if(z*2.-1.<test.z/test.w){
            vec3 delta=unproject(q,z)-(p+Sun*t);
            float gap=length(delta);
            shade=max(shade,smoothstep(.026,.12,gap)*(1.-smoothstep(.45,1.65,gap))*(1.-.12*float(j)));
        }
    }
    return shade*(1.-smoothstep(24.,48.,dist));
}
void main(){
    uv=gl_FragCoord.xy/LayerSize;
    vec4 original=texture(Scene,uv);
    float z=texture(Depth,uv).r;
    bool skyPixel=z>=.999999;
    vec3 p=unproject(uv,skyPixel?.5:z);
    vec3 ray=normalize(p);
    float dist=skyPixel?900.:length(p);
    if(WavePass!=0 && (skyPixel || dist>31. || ray.y>-.015))discard;
    float day=Climate.x,rain=Climate.y,haze=Climate.z,openSky=Climate.w;
    float forwardSun=sat(dot(ray,Sun));
    float dusk=(1.-smoothstep(.02,.46,abs(Sun.y)))*smoothstep(-.21,.02,Sun.y);
    float direct=smoothstep(-.14,.14,Sun.y)*(1.-rain*.72)*openSky;
    float low=1.-smoothstep(0.,.45,abs(ray.y));
    float warmth=sat(dusk*(.46+.60*forwardSun)+rain*.09);
    vec3 air=mix(vec3(.68,.79,.91),vec3(1.,.842,.58),warmth);
    air=mix(air,vec3(.53,.61,.68),rain*.55);
    air*=mix(vec3(.16,.205,.29),vec3(1.),day);
    vec4 light=texture(Light,uv);
    vec3 c=original.rgb;
    float shade=Mapped!=0 && dist<32. && direct>.01?
        roofShadow(Eye+p)*(1.-smoothstep(24.,32.,dist)):0.;
    if(Mapped!=0 && dist<31. && ray.y<-.015)
        c=surfaceLight(c,p,ray,air,dist,direct*(1.-shade));
    // Terrain may already carry vanilla or DH fog. A low sun changes the
    // spectrum, but it cannot turn clear air into a bank of ground mist.
    float humidity=smoothstep(.035,.55,max(haze,rain));
    float groundHaze=low*low*dusk*(.32+.68*forwardSun)*humidity;
    float fogDensity=.00030+.00018*dusk+.0037*haze+.0056*rain
        +groundHaze*(.008+.009*max(rain,Surface.x));
    if(!skyPixel && direct>.06){
        shade=max(shade,contact(p,dist)*.74);
        c*=mix(vec3(1.),vec3(.44,.51,.65),shade*direct);
        c+=vec3(.15,.062,.006)*dusk*direct*(1.-shade)*c;
    }
    // Integrate exponential haze analytically along the slanted ray.
    // The layer falls away above the valley instead of following the camera.
    float interval=min(dist,700.);
    float dh=clamp(ray.y*interval*.012,-6.,6.);
    float profile=abs(dh)<.02?1.-.5*dh:(1.-exp(-dh))/dh;
    float column=clamp(exp(-max(0.,Eye.y-80.)*.012)*profile,.13,1.48);
    float onset=mix(42.,4.,humidity);
    float opticalDepth=max(0.,dist-onset)*fogDensity*(.44+.56*low)*column;
    // Bound the extra dry contribution even at the far plane. The sky
    // already integrates aerial perspective in the cloud pass.
    float clearFog=skyPixel?0.:.105*(1.-exp(-opticalDepth*5.));
    float weatherFog=(1.-exp(-opticalDepth))*(skyPixel?.06+.23*low+.21*groundHaze:.74+.12*groundHaze);
    float fog=openSky*mix(clearFog,weatherFog,humidity);
    air=mix(air,vec3(.99,.875,.62)*day,groundHaze*.38);
    vec3 sunTint=mix(vec3(.98,.965,.88),vec3(1.,.773,.435),dusk);
    float glare=(.13*pow(forwardSun,8.)+.29*pow(forwardSun,46.))*direct;
    vec3 shafts=sunTint*light.a*direct*pow(forwardSun,4.)*(.12+.39*dusk+.18*haze);
    float luma=dot(c,vec3(.26,.64,.10));
    c=mix(c,vec3(luma),(.07+.17*rain)*openSky);
    c*=mix(vec3(1.),mix(vec3(.89,.935,1.),vec3(1.06,1.,.86),smoothstep(.19,.83,luma)),openSky*.74);
    c=mix(c,air+sunTint*glare,fog);
    c+=shafts*(skyPixel?.66:smoothstep(4.,65.,dist));
    c+=light.rgb*((skyPixel?.043:.09)+.075*dusk)*(.38+.62*openSky);
    c+=sunTint*glare*(skyPixel?.78:.23*fog);
    c*=1.-dusk*openSky*.12*(1.-luma);
    // Soft shoulder only on highlights. Preserve alpha for later world passes.
    vec3 excess=max(c-.78,0.);
    c=min(c,vec3(.78))+excess/(1.+3.4*excess);
    // Factor the change into transmitted full-resolution scene colour and
    // additive light. Only these smooth coefficients need interpolation.
    vec3 ratio=(c+.002)/(original.rgb+.002);
    float keep=min(1.,min(ratio.x,min(ratio.y,ratio.z)));
    colour=vec4(max(vec3(0.),c-original.rgb*keep),1.-keep);
}
