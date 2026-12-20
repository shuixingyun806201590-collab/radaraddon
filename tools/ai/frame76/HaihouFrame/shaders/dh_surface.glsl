in vec4 tint;
in vec2 lm;
in vec3 relativePos;
in float upward;
uniform sampler2D lightmap;
uniform vec3 cameraPosition, fogColor, skyColor;
uniform float rainStrength, sunAngle;
#include "/dh_visibility.glsl"
#include "/sea.glsl"
in float sunFace;
void main(){
 if (coveredByWorld(relativePos)) discard;
 vec3 c=tint.rgb*texture(lightmap,lm).rgb;
 float d=length(relativePos);
 float y=relativePos.y+cameraPosition.y;
 float sky=smoothstep(-.16,.24,sin(6.283185*sunAngle));
 float day=.16+.84*sky;

 float seaHeight = 1.-smoothstep(.08,.72,abs(y-63.));
 float blue = smoothstep(.035,.115,tint.b-max(tint.r,tint.g));
 float sea = seaHeight * blue;
#ifdef HAIHOU_TRANSLUCENT
 sea=max(sea,seaHeight*step(.6,upward));
#endif
 // At incomplete DH section boundaries a vertical seafloor face has no
 // skylight. Use the ray's sea-plane intersection, not the wall's height
 // or its lightmap. Leave underwater and low inland views alone.
 float below=(1.-smoothstep(62.25,63.,y))*smoothstep(48.,82.,d)*smoothstep(62.75,64.,cameraPosition.y);
 below*=max(blue,1.-smoothstep(.05,.40,upward));
 float plane=clamp((cameraPosition.y-63.)/max(.001,-relativePos.y),0.,1.);
 vec2 marinePos=mix(relativePos.xz,relativePos.xz*plane,below);
 vec3 air=mix(fogColor,skyColor,.28);
 vec3 marine=seaSurface(marinePos+cameraPosition.xz,length(marinePos),air,day,rainStrength);
 float direct=sky*(1.-.8*rainStrength)*smoothstep(.3,.92,lm.y);
 c*=mix(vec3(.78,.84,.93),vec3(1.025,1.01,.97),max(upward,0.));
 c*=1.+direct*(.24*sunFace-.13);
 float haze=1.-exp(-d*(.00042+.00054*rainStrength));
 c=mix(c,air,haze);
 c=mix(c,marine,max(sea,below));
#ifdef HAIHOU_TRANSLUCENT
 // Keep panes translucent outside the sea surface.
 gl_FragData[0]=vec4(c,mix(tint.a,1.,max(sea,below)));
#else
 gl_FragData[0]=vec4(c,1.);
#endif
}
