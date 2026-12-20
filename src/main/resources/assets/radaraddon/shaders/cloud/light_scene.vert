#version 330 core
uniform mat4 VP;
uniform vec3 Eye;
uniform sampler2D Material;
uniform int WavePass,Quality;
uniform float Clock;
uniform vec2 Surface;
out vec3 wavePosition;
out vec3 waveShape;
const vec2 corner[6]=vec2[6](vec2(0.,0.),vec2(1.,0.),vec2(0.,1.),vec2(0.,1.),vec2(1.,0.),vec2(1.,1.));
void main(){
    waveShape=wavePosition=vec3(0.);
    if(WavePass==0){
        vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);
        gl_Position=vec4(p*2.-1.,0.,1.);return;
    }
    ivec2 index=ivec2(gl_InstanceID&63,gl_InstanceID>>6);
    vec4 cell=texelFetch(Material,index,0);
    vec2 local=mod(cell.zw-Eye.xz+512.,1024.)-512.;
    if(cell.y!=3. || dot(local,local)>1089. || Eye.y<cell.x+.1){
        gl_Position=vec4(2.,2.,2.,1.);return;
    }
    int quad=gl_VertexID/6;
    vec2 sub=corner[gl_VertexID%6];
    if(Quality==2)sub=(sub+vec2(quad&1,quad>>1))*.5;
    vec2 xz=local+sub;
    // Integer harmonics keep shared vertices continuous at time and origin wraps.
    vec2 at=xz+Eye.xz;
    float t=Clock*.00523598776;
    vec2 a=vec2(61.,44.)*.006135923,b=vec2(-75.,108.)*.006135923;
    float f=dot(at,a)+133.*t,g=dot(at,b)-176.*t;
    float amp=(.025+.34*Surface.y)*(1.-smoothstep(19.,31.,length(xz)))*smoothstep(.1,1.35,Eye.y-cell.x);
    float displacement=amp*(sin(f)+.47*sin(g));
    vec2 gradient=amp*(a*cos(f)+.47*b*cos(g));
    wavePosition=vec3(xz.x,cell.x-Eye.y+displacement,xz.y);
    waveShape=vec3(-gradient,displacement);
    gl_Position=VP*vec4(wavePosition,1.);
}
