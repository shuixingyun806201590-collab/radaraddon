#ifndef RADAR_SKY_AIR
#define RADAR_SKY_AIR
// Premultiplied sky behind the volume. Leave the original sun, moon,
// stars and transparent horizon visible instead of drawing a second disc.
vec4 skyAir(vec3 ray,vec3 sun,vec3 fog,float sea,float height){
    float y=max(0.,ray.y);
    float facing=max(dot(ray,sun),0.);
    float day=smoothstep(-.13,.065,sun.y);
    float gold=1.-smoothstep(.07,.34,sun.y);
    float horizon=exp(-y*5.6);
    float forward=pow(facing,6.);
    float rayleigh=sqrt(clamp(y*1.35,0.,1.));
    vec3 noon=mix(vec3(.52,.72,.92),vec3(.063,.209,.458),rayleigh);
    vec3 late=mix(vec3(.408,.445,.56),vec3(.088,.106,.172),rayleigh);
    late+=vec3(.55,.26,.065)*horizon*(.27+.73*forward);
    vec3 sky=mix(noon,late,gold);
    sky+=mix(vec3(.38,.32,.22),vec3(.81,.476,.19),gold)*forward*(.19+.62*horizon);
    sky+=vec3(.46,.33,.16)*pow(facing,34.);
    sky=mix(sky,fog,horizon*.29);
    float weight=day*smoothstep(.004,.102,y)*(1.-smoothstep(.994,.997,facing));
    weight*=1.-smoothstep(2300.,7000.,height-sea);
    return vec4(sky*weight,weight);
}
#endif
