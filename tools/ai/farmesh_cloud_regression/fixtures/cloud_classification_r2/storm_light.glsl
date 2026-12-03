uniform int StormCount;
uniform vec4 StormOrigin[4];
uniform vec2 StormShape[4];
vec3 stormLighting(vec3 point){
 float light=0.0;for(int i=0;i<StormCount;i++){vec3 delta=point-(StormOrigin[i].xyz-vec3(0,StormShape[i].x*.4,0));
  float d2=dot(delta,delta);if(d2<6000000.0)light+=StormOrigin[i].w*.85/(1.0+d2/350000.0)*(1.0-smoothstep(2500000.0,6000000.0,d2));}
 return vec3(.72,.82,1.0)*min(1.5,light);
}
