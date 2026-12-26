// Server-authored, bounded weather impulses. Coordinates are camera-relative in XZ, world height in Y.
uniform int ImpulseCount;
uniform vec4 ImpulseCenterAge[8];
uniform vec2 ImpulseRadiusStrength[8];
// Pressure and flash mirror WeatherImpulseSample. The extra thermal aperture and
// condensed rim are optical only; they do not modify rain logic or damage.
vec2 impulseAt(vec3 point, out vec2 column) {
    column=vec2(0.0);
    vec2 result=vec2(1.0,0.0);
    for(int i=0;i<ImpulseCount;++i){
        vec4 event=ImpulseCenterAge[i];vec2 shape=ImpulseRadiusStrength[i];
        float age=event.w,radius=shape.x;
        if(age<0.0 || age>=240.0)continue;
        vec3 delta=point-event.xyz;float d2=dot(delta,delta);
        float lateral2=dot(delta.xz,delta.xz);
        if(lateral2>(radius+500.0)*(radius+500.0))continue;

        // Rise through successive decks, spread into an anvil, then close from
        // the periphery inward. The long-lived rim follows the moving aperture.
        float warmAge=age-max(0.0,delta.y)/112.0;
        float lift=smoothstep(-120.0,0.0,delta.y)*(1.0-smoothstep(1650.0,2960.0,delta.y));
        if (warmAge>0.0 && lift>0.0) {
            float heal=1.0-smoothstep(90.0,240.0,age);
            float rise=smoothstep(0.0,3.0,warmAge);
            float spread=mix(.085,.208,smoothstep(0.0,25.0,warmAge));
            float edge=radius*spread*(1.0+.64*smoothstep(100.0,980.0,delta.y))*(.46+.54*heal);
            float offset=sqrt(lateral2)-edge;
            float feather=36.0+edge*.25;
            float activity=rise*lift*heal;
            column.x=max(column.x,activity*(1.0-smoothstep(-feather,feather,offset)));
            float lip=1.0-smoothstep(0.0,feather,abs(offset-feather*.48));
            column.y=max(column.y,.032*lip*activity*shape.y);
        }
        if(age>=90.0 || d2>(radius+500.0)*(radius+500.0))continue;
        float d=sqrt(d2),fade=1.0-smoothstep(55.0,90.0,age);
        float growth=1.0-exp(-age*.5),front=min(age*340.0,radius),width=80.0+front*.04;
        float shell=(d-front)/width;
        float ring=exp(-shell*shell)*exp(-max(0.0,age-radius/340.0)*.4);
        float clearing=(1.0-smoothstep(radius*.6,radius,d))*growth;
        // Condensation also forms in otherwise clear air along the advancing shock.
        column.y=max(column.y,.052*ring*lift*growth*shape.y*smoothstep(15.0,160.0,delta.y));
        result.x+=shape.y*fade*(-.7*clearing+.4*ring);
        result.y+=shape.y*4.0*exp(-age*2.5)/(1.0+d2/3000000.0)*(1.0-smoothstep(radius,radius+500.0,d));
    }
    return clamp(result,vec2(.08,0.0),vec2(1.8,2.0));
}

vec2 impulseAt(vec3 point) {
    vec2 ignored;
    return impulseAt(point,ignored);
}
