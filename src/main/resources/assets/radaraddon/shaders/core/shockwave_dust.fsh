#version 150
in vec2 bend;
in vec4 wave;
out vec4 fragColor;
float hash(float n){return fract(sin(n*127.1+311.7)*43758.5453);}
void main(){
    if(bend.x<0.0){
        // Continuous, advected cloud texture around the tube; low-frequency gaps break symmetry.
        vec2 q=floor(vec2(-bend.x-1.0,bend.y*5.0)*12.0)/12.0;
        float density=.62+.22*sin(q.x*2.1+sin(q.y*3.0))+.16*sin(q.x*5.7-q.y*2.7);
        float edge=smoothstep(.13,.63,density);
        float shade=floor((.72+density*.23)*7.0+.5)/7.0;
        fragColor=vec4(wave.rgb*shade,wave.a*edge);
        return;
    }
    // Texture-free pixel silhouettes; seed is packed in the integer part of UV.x.
    float seed=floor(bend.x/2.0);
    vec2 uv=vec2(mod(bend.x,2.0),bend.y);
    vec2 p=(floor(uv*40.0)+.5)/40.0;
    float field=0.0;
    for(int i=0;i<6;i++){
        float k=seed*17.0+float(i)*7.0;
        vec2 center=vec2(.25+.5*hash(k),.3+.4*hash(k+1.0));
        vec2 d=(p-center)/vec2(.22+.09*hash(k+2.0),.19+.09*hash(k+3.0));
        field=max(field,1.0-dot(d,d));
    }
    float alpha=smoothstep(0.0,.28,field)*wave.a;
    if(alpha<.002)discard;
    float shade=floor((.65+.25*(1.0-p.y)+.12*field)*7.0+.5)/7.0;
    fragColor=vec4(wave.rgb*shade,alpha);
}
