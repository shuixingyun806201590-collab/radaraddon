#version 150
uniform sampler2D Sampler0;
uniform vec4 Viewport;
uniform vec2 CopyScale;
in vec2 bend;
in vec4 wave;
out vec4 fragColor;
void main(){
    if(wave.a<0.003)discard;
    vec2 uv=(gl_FragCoord.xy-Viewport.xy)/Viewport.zw;
    // Stable small block clusters on the pressure front, without pixelating the whole scene.
    vec2 cell=floor(gl_FragCoord.xy/4.0);
    float grain=fract(sin(dot(cell,vec2(12.9898,78.233)))*43758.5453);
    vec2 offset=bend*(0.8+0.35*grain)*Viewport.w/1080.0/Viewport.zw;
    vec2 edge=0.5/(CopyScale*2048.0);
    vec3 scene=texture(Sampler0,clamp(uv+offset,edge,1.0-edge)*CopyScale).rgb;
    fragColor=vec4(mix(scene,wave.rgb,0.035),wave.a);
}
