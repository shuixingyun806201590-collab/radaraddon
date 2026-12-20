#version 330 core
uniform sampler2D Material;
uniform vec3 Sun;
out vec4 horizon;
// Each cell stores the maximum blocking elevation projected back along the
// sunlight vector. Run on a grid update, independent of display resolution.
void main(){
    ivec2 slot=ivec2(gl_FragCoord.xy);
    vec4 ground=texelFetch(Material,slot,0);
    float cutoff=-512.;
    if(ground.y!=0. && Sun.y>.01 && dot(Sun.xz,Sun.xz)>.000225){
        vec2 stepXZ=Sun.xz/max(.015,max(abs(Sun.x),abs(Sun.z)));
        float rise=Sun.y/max(.015,max(abs(Sun.x),abs(Sun.z)));
        for(int k=1;k<58;k++){
            ivec2 delta=ivec2(round(stepXZ*float(k)));
            vec4 other=texelFetch(Material,(slot+delta)&63,0);
            if(other.y==0. || any(notEqual(ivec2(other.zw),(ivec2(ground.zw)+delta)&1023)))continue;
            cutoff=max(cutoff,other.x-rise*(float(k)-.4));
        }
    }
    horizon=vec4(cutoff,ground.x,ground.zw);
}
