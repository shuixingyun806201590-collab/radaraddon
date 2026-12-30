#version 150
#define Sampler1 MeshDepth
#moj_import <radaraddon:far_fx_depth.glsl>
in vec4 tint;
in float axial;
in vec2 disc;
flat in int glow;
out vec4 fragColor;
void main(){
    if(tint.a<=0. || farFxOccluded(axial))discard;
    if(glow==2){
        float fade=smoothstep(0.,.06,disc.x)*(1.-smoothstep(.1,1.,disc.x));
        float alpha=tint.a*fade*(1.-smoothstep(.0,1.,abs(disc.y)));
        if(alpha<.01)discard;
        fragColor=vec4(tint.rgb,alpha);
    }else if(glow==1){
        float r=length(disc);
        float alpha=tint.a*(1.-smoothstep(.16,1.,r));
        if(alpha<.025)discard;
        fragColor=vec4(tint.rgb+vec3(.23*(1.-smoothstep(.0,.3,r))),alpha);
    }else{
        float threshold=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
        if(tint.a<threshold)discard;
        fragColor=vec4(tint.rgb,1.);
    }
}
