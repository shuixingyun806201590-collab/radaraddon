#version 330 compatibility
/* DRAWBUFFERS:0 */
in vec4 tint;
in vec2 lm;
in vec3 relativePos;
in float upward;
uniform sampler2D lightmap;
uniform vec3 cameraPosition, fogColor, skyColor;
uniform float rainStrength, sunAngle;
void main(){
 vec3 c=tint.rgb*texture(lightmap,lm).rgb;
 float d=length(relativePos);
 float y=relativePos.y+cameraPosition.y;
 float sky=smoothstep(-.16,.24,sin(6.283185*sunAngle));
 float day=.16+.84*sky;

 float water=0.;
 float below=(1.-smoothstep(59.,62.8,y))*smoothstep(64.,115.,d)*smoothstep(62.,78.,cameraPosition.y)*smoothstep(.02,.4,lm.y);
 vec3 marine=mix(vec3(.105,.208,.408),vec3(.064,.119,.269),smoothstep(70.,295.,d));
 float sunlit=clamp(upward,0.,1.);
 c*=mix(vec3(.86,.915,.99),vec3(1.025,1.01,.97),sunlit);
 c=mix(c,marine*day,max(water,below*.97));
 float haze=1.-exp(-d*(.00045+.00054*rainStrength));
 vec3 air=mix(fogColor,skyColor,.28);
 c=mix(c,air,haze*(1.-.76*max(water,below)));
 gl_FragData[0]=vec4(c,1.);
}
