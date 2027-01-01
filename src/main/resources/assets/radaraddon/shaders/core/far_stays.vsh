#version 150
in ivec4 Position;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 StayOrigin;
uniform vec2 StayCurve;
uniform vec3 StayLight;
uniform vec4 StayHaze;
uniform vec2 FxViewport;
out vec2 trueClip;
flat out vec4 tint;
noperspective out vec2 edge;

vec3 endpoint(int xz, int y) {
    vec3 point = vec3((xz<<16)>>16, y, xz>>16) + vec3(0.5,0.0,0.5) + StayOrigin;
    float past = max(length(point.xz)-StayCurve.y,0.0);
    point.y -= past*past*StayCurve.x;
    return point;
}

void main() {
    vec3 a = endpoint(Position.x,(Position.z<<16)>>16);
    vec3 b = endpoint(Position.y,Position.z>>16);
    float d = length((a.xz+b.xz)*0.5);
    // Preserve the outside anchors. Blend the 7 / 4 / 3 cable fans in place.
    int i = (Position.w>>24)&7;
    float opacity = mix(1.0, i%2==0 ? 1.0 : 0.0, smoothstep(1350.0,1650.0,d));
    opacity = mix(opacity, i%3==0 ? 1.0 : 0.0, smoothstep(2850.0,3150.0,d));
    opacity *= 1.0-smoothstep(3600.0,4200.0,d);
    // The inset pier core is depth-tested against the actual shaft and bed.
    bool pier = i == 7;
    if (pier) opacity = smoothstep(32.0,64.0,d)*(1.0-smoothstep(512.0,768.0,d));
    if (opacity <= 0.0) {
        gl_Position = vec4(2.0,0.0,0.0,1.0);
        return;
    }
    vec4 p = ProjMat * (ModelViewMat * vec4(a,1.0));
    vec4 q = ProjMat * (ModelViewMat * vec4(b,1.0));
    // Crop at the eye before extruding, so walking underneath an anchor cannot invert the strip.
    if (max(p.w,q.w) <= 0.001) {
        gl_Position = vec4(2.0,0.0,0.0,1.0);
        return;
    }
    if (p.w < 0.001) p = mix(p,q,(0.001-p.w)/(q.w-p.w));
    if (q.w < 0.001) q = mix(q,p,(0.001-q.w)/(p.w-q.w));
    vec2 dir = (q.xy*p.w-p.xy*q.w)*FxViewport;
    vec2 normal = dot(dir,dir)>1e-12 ? normalize(vec2(-dir.y,dir.x)) : vec2(1.0,0.0);
    int expanded = Position.w>>28;
    int corner = expanded == 0 ? gl_VertexID : expanded-1;
    vec4 clip = (corner&1)==0 ? p : q;
    // 0.25 m steel plus a subpixel coverage fringe. The core stays connected at grazing angles.
    float radius = max(0.30,(pier ? 0.6875 : 0.0625)*FxViewport.y*abs(ProjMat[1][1])/clip.w);
    float side = (corner<2 ? -1.0 : 1.0)*(radius+0.5);
    clip.xy += normal*(2.0*side*clip.w)/FxViewport;
    edge = vec2(side,radius);
    trueClip = clip.zw;
    clip.z = min(clip.z,clip.w);
    gl_Position = clip;
    vec3 rgb = vec3((Position.w>>16)&255,(Position.w>>8)&255,Position.w&255)/255.0;
    float trans = exp(-d/mix(7700.0,5200.0,StayHaze.w));
    tint = vec4(mix(StayHaze.rgb,rgb*StayLight*0.80,trans),opacity);
}
