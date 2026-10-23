// Pure, deterministic art timeline. No damage, collision, real weapon model or networking.
export const clamp=(x,a=0,b=1)=>Math.max(a,Math.min(b,x));
export const smooth=x=>{x=clamp(x);return x*x*(3-2*x)};
export const phase=(t,s)=>(t-s.start)/s.duration;
export function sample(t,c){
 const s=c.stages, m=s.mist, f=s.fire, sm=s.smoke, sh=s.shockwave,d=s.dust;
 const deploy=smooth((t-s.parachute.start)/(s.parachute.duration*.264)), fallT=clamp((t-s.drop.start)/s.drop.duration)*1.6;
 // Integrated artistic easing: progressively lower fall speed once the canopy inflates.
 const after=Math.max(0,t-s.parachute.start)*3.6/s.parachute.duration,tau=.52;
 const y=27-3*fallT-1.7*fallT*fallT-(after>0?(1.35*after+7.09*tau*(1-Math.exp(-after/tau))):0);
 const mistU=phase(t,m),fireU=phase(t,f),smokeU=phase(t,sm),shockU=phase(t,sh),dustU=phase(t,d);
 const fireAlive=fireU>=0&&fireU<1, flash=fireU>=0?Math.exp(-Math.pow(fireU/.05,2)):0;
 return {t,deploy,position:[.24*Math.sin(t*.82)*deploy,y,.18*Math.sin(t*.7)*deploy],
  rotation:[.055*Math.sin(t*2.1)*deploy,.1*Math.sin(t*.5)*(1-deploy),.07*Math.sin(t*1.6)*deploy],
  bombVisible:t<f.start,
  mist:{u:clamp(mistU),visible:mistU>=0&&t<f.start+.45,radius:m.radius*(.06+.94*smooth(mistU)),opacity:smooth(mistU*3)*(1-smooth((t-f.start)/.4))},
  fire:{u:clamp(fireU),visible:fireAlive,radius:f.radius*(.20+.80*(1-Math.exp(-clamp(fireU)*26))),opacity:fireAlive?(1-smooth((fireU-.65)/.35)):0,flash},
  smoke:{u:clamp(smokeU),visible:smokeU>=0&&smokeU<1,radius:sm.radius*(.68+.38*clamp(smokeU)),opacity:smooth(smokeU*7)*(1-smooth((smokeU-.68)/.32))},
  shockwave:{u:clamp(shockU),visible:shockU>=0&&shockU<1,radius:sh.radius*Math.pow(clamp(shockU),.72),opacity:sh.opacity*(1-clamp(shockU))},
  dust:{u:clamp(dustU),visible:dustU>=0&&dustU<1,radius:d.radius*(.12+.88*Math.pow(clamp(dustU),.55)),opacity:d.opacity*smooth(dustU*12)*(1-smooth((dustU-.35)/.65))},
  light:fireAlive?(flash*16+7*(1-fireU)**2):0,
  shake:fireAlive?c.post.shake*Math.exp(-fireU*14):0,
  stage:t<s.parachute.start?'投放':t<m.start?'降落伞缓降':t<m.start+m.duration?'气雾扩散':t<f.start?'气雾停留':t<sm.start?'突然引燃':t<f.start+f.duration?'火球冷却':'残余烟雾'
 };
}
export function stageTime(name,u,c){
 const s=c.stages[name];return s.start+clamp(u)*(s.duration+(name==='mist'?s.hold:0));
}
