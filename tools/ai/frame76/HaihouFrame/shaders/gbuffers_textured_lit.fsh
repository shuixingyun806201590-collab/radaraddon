#version 330 compatibility
/* DRAWBUFFERS:0 */
in vec4 tint;
in vec2 uv,lm;
uniform sampler2D gtexture,lightmap;
uniform float alphaTestRef;
void main(){
 vec4 c=tint;
 c*=texture(gtexture,uv);
 c*=texture(lightmap,lm);
 if(c.a<alphaTestRef) discard;
 gl_FragData[0]=c;
}
