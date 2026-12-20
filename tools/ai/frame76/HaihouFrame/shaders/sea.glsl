uniform float frameTimeCounter;
vec3 seaSurface(vec2 pos,float distanceXZ,vec3 air,float daylight,float rain){
    float crest=sin(dot(pos,vec2(.13,.51))+frameTimeCounter*.96)
               +sin(dot(pos,vec2(-.16,.32))+frameTimeCounter*.63);
    vec3 water=mix(vec3(.132,.257,.494),vec3(.098,.176,.364),smoothstep(60.,340.,distanceXZ));
    water*=daylight*(1.+crest*.029*(1.-smoothstep(90.,540.,distanceXZ)));
    float haze=1.-exp(-distanceXZ*(.00038+.00057*rain));
    return mix(water,air,haze*.57);
}
