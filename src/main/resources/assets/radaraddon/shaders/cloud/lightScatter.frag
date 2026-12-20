#version 330 core
in vec2 uv;
out vec4 colour;
uniform sampler2D Scene, Depth;
uniform vec3 Solar;
uniform vec2 Pixel;
uniform int Quality;

// The light buffer is only 1/16 to 1/64 of screen area. Alpha stores sky
// transmission towards the sun, RGB stores a soft, thresholded radiance.
void main(){
    vec3 glow=vec3(0.);
    const vec2 offsets[8]=vec2[8](vec2(1,2),vec2(-1,-2),vec2(2,-1),vec2(-2,1),
            vec2(-5,4),vec2(5,-4),vec2(4,5),vec2(-4,-5));
    int count=Quality==0?4:8;
    for(int k=0;k<count;k++){
        vec3 c=texture(Scene,clamp(uv+offsets[k]*Pixel*1.85,Pixel,1.-Pixel)).rgb;
        glow+=c*smoothstep(.61,.99,dot(c,vec3(.27,.62,.11)));
    }
    float shafts=0.;
    if(Solar.z>.08){
        int steps=4+Quality*4;
        for(int n=0;n<steps;n++){
            float f=(float(n)+.45)/float(steps);
            vec2 q=mix(uv,Solar.xy,f*.72);
            if(any(greaterThan(abs(q-.5),vec2(.5))))break;
            float sky=step(.999999,texture(Depth,q).r);
            shafts+=sky*dot(texture(Scene,q).rgb,vec3(.28,.62,.10))*(1.-.45*f);
        }
        shafts*=smoothstep(.08,.45,Solar.z)/float(steps);
    }
    colour=vec4(glow/float(count),shafts);
}
