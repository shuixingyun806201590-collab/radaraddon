// Rendered by the precipitation pass, using the same two surveyed grids,
// eye ray and native/DH/mesh occlusion. No particle list or history buffer.
uniform samplerBuffer Surface;
uniform ivec2 GridOrigin,FarOrigin,RainBands;
uniform vec2 GridRelative,FarRelative,RainSlant;
uniform float CameraHeight,ImpactTime;
uniform mat4 InverseView;
uniform int PackRain,Sheltered;

vec4 rainColumn(ivec2 index, bool outer) {
    ivec2 cell = (outer ? FarOrigin : GridOrigin) + clamp(index,ivec2(0),ivec2(15));
    return texelFetch(Surface,(outer ? 256 : 0) + (cell.x & 15) + ((cell.y & 15) << 4));
}

// Smooth periodic value noise. The long and short ripples move at different
// rates but share a wind direction and stay fixed in world coordinates.
float veilNoise(vec2 p) {
    vec2 b=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    vec4 x=mod(b.x+vec4(0.,1.,0.,1.),128.);
    vec4 y=mod(b.y+vec4(0.,0.,1.,1.),128.);
    vec4 h=fract(x*.1031+y*.11369);
    h=fract(h*(h+33.33)*(h+7.13));
    vec2 a=mix(h.xz,h.yw,f.x);
    return mix(a.x,a.y,f.y);
}

// Integrate finite bands rather than drawing long opaque billboards. Height
// is surveyed per band, including the water surface and the sheltering roof.
float rainSheet(vec3 ray, vec2 origin, vec2 direction, float limit, float d, float wave) {
    float weight=smoothstep(d-5.,d+5.,limit);
    if(weight<.001)return 0.;
    bool outer=d>27.;
    // Stop within the visible fraction of the band on a foreground surface.
    // This avoids a horizontal seam where one sample crosses the ground.
    float travel=min(d,limit*.88);
    vec2 cell=(ray.xz*travel-(outer?FarRelative:GridRelative))/(outer?12.:4.)-.5;
    ivec2 i=ivec2(floor(cell));
    vec2 f=smoothstep(vec2(0.),vec2(1.),fract(cell));
    vec4 lo=mix(rainColumn(i,outer),rainColumn(i+ivec2(1,0),outer),f.x);
    vec4 hi=mix(rainColumn(i+ivec2(0,1),outer),rainColumn(i+ivec2(1,1),outer),f.x);
    vec4 site=mix(lo,hi,f.y);
    float above=CameraHeight+ray.y*travel-site.r;
    float wet=smoothstep(.32,.94,site.g)*smoothstep(.01,.38,above)*
              smoothstep(0.,4.,site.b-CameraHeight-ray.y*travel);
    if(PackRain!=0)wet*=.77*smoothstep(.35,.72,site.g);
    if(wet<.001)return 0.;
    vec2 q=origin+d*direction;
    vec2 flow=vec2(3.,1.)*ImpactTime/32.;
    float gust=veilNoise(q+flow);
    // A 128 m periodic phase stays continuous across grid rebases and the
    // 4096 tick clock wrap. Positive phase sweeps with the falling drops.
    float storm=smoothstep(.56,.91,site.g);
    float gustPhase=dot(q,vec2(.0625,.0234375))+ImpactTime/128.;
    float front=smoothstep(.32,.97,.5+.5*sin(6.283185*gustPhase+2.9*gust));
    float spray=(1.-smoothstep(.52,1.60,above))*(.032+.079*gust+storm*(.044+.11*front));
    if(d<14.)return weight*wet*spray;
    float wisps=veilNoise(q*vec2(5.,3.)+4.*flow+gust);
    float strands=veilNoise(q*vec2(23.,13.)+17.*flow+wisps*1.55);
    float bands=.38*gust+.35*wisps+.27*strands;
    float depth=wave*(.012+.073*smoothstep(.22,.82,bands));
    float sweep=storm*front*(.033+.112*wisps)*wave*(1.-smoothstep(1.,8.,above));
    return weight*wet*(spray+sweep+depth*(1.-smoothstep(4.,22.,above)));
}

// Native-depth contacts cover raised blocks and moving vehicle roofs that
// are not part of the terrain heightmap. No ship lookup or extra depth fetch.
float rainContact(vec3 hit,vec3 normal,bool nativeHit,float limit) {
    if(!nativeHit||limit>18.||limit<1.||normal.y<=.68*length(normal))return 0.;
    vec4 site=rainColumn(ivec2(floor((hit.xz-GridRelative)*.25)),false);
    float y=CameraHeight+hit.y;
    if(site.g<=.56||y<site.r-.04||y>site.b)return 0.;
    vec2 tile=(hit.xz-GridRelative+vec2(GridOrigin & ivec2(31))*4.)*5.;
    vec2 cell=mod(floor(tile),640.);
    float seed=fract(dot(cell,vec2(.7548777,.5698403)));
    float life=ImpactTime*.125+seed;
    vec3 jitter=fract((seed+mod(floor(life),512.))*vec3(17.31,61.07,53.27));
    if(jitter.z>.19)return 0.;
    vec2 delta=fract(tile)-(.22+.56*jitter.xy);
    float age=fract(life);
    float w=.09+.15*age;
    float a=exp(-dot(delta,delta)/(w*w))*(1.-smoothstep(.04,.62,age));
    return .63*a*smoothstep(.56,.90,site.g)*(1.-smoothstep(9.,18.,limit));
}

vec4 rainLayers(vec3 ray,float limit,float cosine,bool nativeHit) {
    if(Sheltered!=0||!(limit>=1.)||isinf(limit))return vec4(0.);
    vec3 hit=ray*limit;
    vec3 normal=cross(dFdx(hit),dFdy(hit));
    float contact=rainContact(hit,normal,nativeHit,limit);
    if((limit<2. || abs(ray.y)>=.94)&&contact<.001)return vec4(0.);
    // Same slope as the streak geometry. Rebase before adding sub-block offsets.
    vec2 slope=RainSlant*(.47/max(.07,length(RainSlant)));
    vec2 origin=vec2(GridOrigin & ivec2(31))*4.-GridRelative-slope*(CameraHeight-64.);
    vec2 direction=ray.xz-slope*ray.y;
    // No ray/plane intersections for streaks: all drops are 3-D instances.
    float threads=contact;
    float fog=rainSheet(ray,origin,direction,limit,8.,0.)
             +rainSheet(ray,origin,direction,limit,18.,.90)
             +rainSheet(ray,origin,direction,limit,32.,.96)
             +rainSheet(ray,origin,direction,limit,58.,.82);
    fog=min(.32,fog)*(1.-smoothstep(.44,.94,abs(ray.y)));
    float alpha=fog+(1.-fog)*threads;
    if(alpha<.001)return vec4(0.);
    float day=smoothstep(.23,.84,Daylight);
    vec3 mist=vec3(.69,.78,.84)*mix(.105,.94,day);
    vec3 fleck=vec3(.80,.89,.96)*mix(.120,1.,day);
    vec3 tint=mix(mist,fleck,threads/alpha);
    tint=mix(tint,vec3(1.,.88,.75)*dot(tint,vec3(.25,.55,.20)),RainFallout);
    return vec4(cloudTransparentColor(tint,min(limit,18.)*cosine,Viewport)*alpha,alpha);
}
