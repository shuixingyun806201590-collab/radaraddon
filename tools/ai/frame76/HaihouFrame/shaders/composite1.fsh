#version 330 compatibility
/* DRAWBUFFERS:124 */
// SR 0.9.3 reads the main side of each input. The first composite
// writes its alternate side. Resolve it back before dispatch.
in vec2 uv;
uniform sampler2D colortex1,colortex2,colortex4;
void main(){
#if defined SR_ENABLE && SR_ENABLE == 1
 if(any(greaterThan(uv*SR_UPSCALE_RATIO,vec2(1.))))discard;
#endif
 gl_FragData[0]=texture(colortex1,uv);
 gl_FragData[1]=texture(colortex2,uv);
 gl_FragData[2]=texture(colortex4,uv);
}
