#version 330 compatibility
/* DRAWBUFFERS:0 */
in vec4 tint;
in vec2 uv,lm;
uniform sampler2D gtexture,lightmap;
uniform float alphaTestRef;
void main(){
 vec4 c=tint;

 c*=texture(lightmap,lm);
 c.a=1.;
 gl_FragData[0]=c;
}
