#version 330 compatibility
/* DRAWBUFFERS:0 */
in vec4 tint;
in vec2 lm;
in vec3 relativePos;
in float upward;
uniform sampler2D lightmap;
uniform vec3 cameraPosition, fogColor, skyColor;
uniform float rainStrength, sunAngle, frameTimeCounter;
void main(){
 vec3 c=tint.rgb*texture(lightmap,lm).rgb;
 float d=length(relativePos);
 float y=relativePos.y+cameraPosition.y;
 float sky=smoothstep(-.16,.24,sin(6.283185*sunAngle));
 float day=.16+.84*sky;
 float wet=smoothstep(.06,.17,tint.b-max(tint.r,tint.g));
 // DH coarsens water and the substrate together along the shore.
 // Only extend the transparent water tint along the sea-level surface.
 float water=max(wet,1.-smoothstep(.08,.68,abs(y-63.)));
 water*=1.-smoothstep(63.25,64.,y);
 float below=(1.-smoothstep(59.,62.8,y))*smoothstep(64.,115.,d)*smoothstep(62.,78.,cameraPosition.y)*smoothstep(.02,.4,lm.y);
 vec3 marine=mix(vec3(.105,.208,.408),vec3(.064,.119,.269),smoothstep(70.,295.,d));
 float sunlit=clamp(upward,0.,1.);
 c*=mix(vec3(.86,.915,.99),vec3(1.025,1.01,.97),sunlit);
 vec2 shore=relativePos.xz+cameraPosition.xz;
 float crest=sin(dot(shore,vec2(.13,.51))+frameTimeCounter*.96)
             +sin(dot(shore,vec2(-.16,.32))+frameTimeCounter*.63);
 marine*=1.+crest*.032*(1.-smoothstep(130.,580.,d));
 c=mix(c,marine*day,max(water,below*.97));
 float haze=1.-exp(-d*(.00045+.00054*rainStrength));
 vec3 air=mix(fogColor,skyColor,.28);
 c=mix(c,air,haze*(1.-.76*max(water,below)));
 gl_FragData[0]=vec4(c,1.);
}
