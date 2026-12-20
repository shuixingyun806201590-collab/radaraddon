uniform sampler2D Horizon;
float roofShadow(vec3 point){
    ivec2 key=ivec2(floor(point.xz))&1023;
    vec4 cell=texelFetch(Horizon,key&63,0);
    if(any(notEqual(ivec2(cell.zw),key)))return 0.;
    // Avoid painting an opaque wall across the underside of an overhang.
    float inside=1.-smoothstep(1.0,5.,cell.y-point.y);
    return inside*smoothstep(-.12,.92,cell.x-point.y);
}
