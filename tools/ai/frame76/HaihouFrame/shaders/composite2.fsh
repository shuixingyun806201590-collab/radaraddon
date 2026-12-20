#version 330 compatibility
/* DRAWBUFFERS:5 */
in vec2 uv;
uniform sampler2D colortex4,colortex3;
void main(){
#if defined SR_ENABLE && SR_ENABLE == 1
 gl_FragData[0]=texture(colortex3,uv);
#else
 gl_FragData[0]=texture(colortex4,uv);
#endif
}
