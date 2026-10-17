#version 150
uniform sampler2D Sampler0;
in vec2 bend;
in vec4 wave;
out vec4 fragColor;
void main(){
    // Intentional 32-cell style: large puffs retain block clusters, never photographic grain.
    vec2 cell=(floor(clamp(bend,0.0,0.9999)*32.0)+0.5)/32.0;
    vec4 puff=texture(Sampler0,cell);
    if(puff.a<0.07)discard;
    puff.rgb=floor(puff.rgb*6.0+0.5)/6.0;
    fragColor=puff*wave;
}
