// Stylized game animation only; seconds and distances are artistic viewer values.
export const slots=[[-.36,.42],[.36,.42],[-.54,.02],[-.18,.02],[.18,.02],[.54,.02]];
export const order=[2,5,0,1,3,4];
export const duration={single:4.6,salvo:8.1};
export const clamp=(x,a=0,b=1)=>Math.max(a,Math.min(b,x));
export const smooth=x=>{x=clamp(x);return x*x*(3-2*x)};
export function sampleShot(t,slot,mode='single',aim=[0,0]){
 const start=mode==='salvo'?order.indexOf(slot)*.7:(slot===2?0:1000);
 const a=t-start,travel=Math.max(0,a-.55)*6;
 const deploy=smooth((a-1.05)/.22),spiral=smooth((a-1.12)/.4);
 const phase=Math.max(0,a-1.12)*Math.PI*3;
 const radius=.12*spiral;
 const bend=smooth((a-1.12)/1.2)*travel/20;
 // Web coordinates are X/Y/Z, missile nose -X, up +Y.
 const position=[-travel,slots[slot][1]+radius*Math.sin(phase)+aim[1]*bend,-slots[slot][0]+radius*Math.cos(phase)+aim[0]*bend];
 const opened=smooth((a-.06)/.30);
 return {age:a,position,deploy,spin:Math.max(0,a-1.05)*Math.PI*2.4,opened,travel,spent:a>=.55,
  stage:a<0?'待发':a<.36?'开盖':a<1.05?'出筒':a<1.27?'开翼':'旋转 / 螺旋飞行'};
}
export function maskAt(t,mode){let mask=63;for(let i=0;i<6;i++)if(sampleShot(t,i,mode).spent)mask&=~(1<<i);return mask}
