// Premultiplied surface layer. Composite behind the weather, never over it.
// XZ is rebased by multiples of 4096 before conversion to float. Both the
// 32-block receiver ring and the procedural patch coordinates wrap there.
uniform vec4 WetEye;          // x, world y, z, accumulated liquid wetness
uniform sampler2D WetGround;  // exposed top Y minus 128, material (0 = reject)

float wetPatch(vec2 p, int period) {
    ivec2 cell = ivec2(floor(p));
    uvec2 x = uvec2((cell.xx + ivec2(0,1)) & ivec2(period-1));
    uvec2 z = uvec2((cell.yy + ivec2(0,1)) & ivec2(period-1));
    uvec4 h = x.xyxy * 1973u + z.xxyy * 9277u + 89173u;
    h = (h ^ (h >> 16u)) * 2246822507u;
    vec4 v = vec4((h ^ (h >> 13u)) & 65535u) * (1.0/65535.0);
    vec2 f = fract(p);
    f = f*f*(3.0-2.0*f);
    vec2 row = mix(v.xz,v.yw,f.x);
    return mix(row.x,row.y,f.y);
}

vec4 wetGroundLayer(vec3 ray, float reach, bool nativeNearest, float day, float rain) {
    if (!nativeNearest || !(WetEye.w > .001 && ray.y < -.035 && reach > .55 && reach < 15.0))
        return vec4(0.0);
    vec3 hit = WetEye.xyz + ray * reach;
    ivec2 cell = ivec2(floor(hit.xz)) & ivec2(31);
    vec2 receiver = texelFetch(WetGround,cell,0).rg;
    // Reconstruct only the upper plane of a known rain-exposed column.
    // A roof's height rejects its sheltered floor, even through a doorway.
    float delta = abs((receiver.x+128.0)-hit.y);
    if (!(receiver.y > .0 && delta < .078)) return vec4(0.0);
    // Cell borders are not seams in a continuous wet surface. Reject
    // vertical sides by plane error rather than outlining every block.
    float plane = 1.0-smoothstep(.012,.060,delta);
    float facing = clamp(-ray.y,.0,1.0);
    float wet = WetEye.w * plane * smoothstep(.035,.20,facing)
              * smoothstep(.55,1.05,reach) * (1.0-smoothstep(10.0,15.0,reach));
    if (wet <= .001) return vec4(0.0);

    // World-locked pools with broken edges. Soil darkens readily but sheds
    // the bright film seen on denser paving. No scene colour readback.
    float fine = wetPatch(hit.xz*2.0,8192);
    float field = mix(wetPatch(hit.xz*.5,2048),fine,.27);
    float material = clamp(receiver.y,0.0,1.0);
    float lip = .84 - .16*material - .13*WetEye.w;
    float pool = smoothstep(lip,lip+.085,field) * smoothstep(.28,.89,WetEye.w);
    float glancing = 1.0-facing;
    float fresnel = glancing*glancing;
    float dark = wet * mix(.18,.29,clamp(rain,0.0,1.0));
    float shine = wet * material * (.025*fresnel + pool*(.15+.39*fresnel))
                * (.86+.14*fine);
    vec3 sky = mix(vec3(.065,.087,.13),vec3(.59,.68,.78),clamp(day,0.0,1.0));
    float tint = dark * (1.0-shine);
    return vec4(sky*shine + vec3(.004,.012,.022)*tint,shine+tint);
}
