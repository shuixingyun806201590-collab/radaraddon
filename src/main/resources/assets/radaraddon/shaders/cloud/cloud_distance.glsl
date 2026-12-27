// Shared with the transparent volume. Colour and extinction transition
// continuously before removing secondary sun rays from the far tier.
float cloudExtinction(float densityValue, float r) {
    return (densityValue>.002 ? densityValue : 0.0)*mix(.06,.004,smoothstep(CLOUD_DETAIL_END,27500.0,r));
}
vec3 rainAtRange(float r) {
    return mix(rainLighting(),SkyLight,1.0-exp(-max(0.0,r-5000.0)*.000043));
}
vec3 litCloud(vec3 p,vec4 w,float variation,float d,float scatter,float r,vec2 ash,inout vec3 shadowCache) {
    if (r>=CLOUD_DETAIL_END) return farCloudLight(p,w,d,scatter,r,ash);
    vec3 light=cloudLighting(p,w,variation,d,scatter,r,ash,shadowCache);
    if (r<=7750.0) return light;
    return mix(light,farCloudLight(p,w,d,scatter,r,ash),smoothstep(7750.0,CLOUD_DETAIL_END,r));
}
// Measure the illuminated portion of the SAME ray for clouds, particles and
// near rain. Advance the interval on dense samples to avoid light behind a wall.
float addBeam(vec3 p,vec3 ray,float r,vec4 w,float d,float end,
              inout float from,inout vec3 sum,inout float trans) {
    if (r>=3200.0 || GroundShadowReady==0) return 0.0;
    if (p.y>=780.0 || d>.002) { from=end; return 0.0; }
    if (end-from<54.0) return 0.0;
    vec3 shaft=shaftLight(p,ray,r,w)*min(100.0,end-from);
    from=end;
    float a=min(.03,max(shaft.r,max(shaft.g,shaft.b))*.65);
    float mass=trans*a;
    sum+=trans*shaft;
    trans*=1.0-a;
    return mass;
}

// Far weather uses the same evolving field and world-space silhouettes. Empty
// sky above/below the volume and occluded rays never pay for the distant tier.
// Long horizontal rays take large strides; steep views from orbit are limited
// in vertical displacement so they cannot jump over an entire deck.
void distantClouds(vec3 ray,float finish,float jitter,float scatter,float start,
                   inout vec3 sum,inout float trans,inout float moment,inout float weight) {
    float t=start;
    if (t>=finish || trans<.015) return;
    float verticalLimit=93.0/max(.001,abs(ray.y));
    for (int i=0;i<104;++i) {
        if (t>=finish || trans<.015) break;
        float stride=min(verticalLimit,clamp((t-8200.0)*.102,156.0,1850.0));
        float ds=min(stride,finish-t);
        float r=t+ds*mix(.29,.71,jitter);
        vec3 p=Camera+ray*r;
        vec2 extra;
        vec4 w=weatherAt(p,extra);
        vec2 ash;
        float d=cloudMedium(p,w,extra,false,ash);
        float rain=rainExtinction(p,w,extra.y,r);
        if (d>.002 || rain>.000001) {
            float fade=1.0-smoothstep(46500.0,REACH,r);
            float k=cloudExtinction(d,r);
            float a=1.0-exp(-(k+rain)*ds*fade);
            float contribution=trans*a;
            vec3 light=farCloudLight(p,w,d,scatter,r,ash);
            vec3 veil=rainAtRange(r);
            sum+=contribution*mix(veil,light,k/max(.0000001,k+rain));
            moment+=contribution*r;
            weight+=contribution;
            trans*=1.0-a;
        }
        t+=ds;
    }
}
