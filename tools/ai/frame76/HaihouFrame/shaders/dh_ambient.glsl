// The pack replaces DH's default post pass. Work in view-space metres,
// never compare hardware depth between the vanilla and DH projections.
float dhDistance(vec2 at) {
    float z = textureLod(dhDepthTex0, at, 0.).r;
    vec2 zw = dhProjectionInverse[2].zw * (2.*z-1.) + dhProjectionInverse[3].zw;
    return -zw.x / max(zw.y,1.e-6);
}

// Opposing slopes cancel on flat faces and hills. Reject large depth jumps
// to avoid a dark halo across an open skyline or a distant mountain.
float dhShade(vec2 at, float center) {
    float fade = 1.-smoothstep(850.,1600.,center);
    if (fade<=0. || center<1.) return 1.;
    vec2 px = 1./vec2(textureSize(dhDepthTex0,0));
    float pixelWorld = 2.*center*px.y*dhProjectionInverse[1].y;
    float ao = 0.;
    const vec2 axes[4] = vec2[4](vec2(1,0),vec2(0,1),vec2(.7071,.7071),vec2(.7071,-.7071));
    for (int i=0;i<4;++i) {
        float r = clamp((i<2 ? 2.8 : 7.)/pixelWorld,2.,(i<2 ? 6. : 13.));
        vec2 offset = px*axes[i]*r;
        vec2 s = center - vec2(dhDistance(at+offset),dhDistance(at-offset));
        float scale = max(.6,r*pixelWorld);
        vec2 weight = 1.-smoothstep(vec2(2.*scale),vec2(7.*scale),abs(s));
        vec2 angle = s * inversesqrt(s*s+scale*scale);
        ao += max(0.,dot(angle,weight)-.08);
    }
    return 1.-fade*min(.39,.15*ao);
}
