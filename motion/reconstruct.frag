#version 300 es
precision highp float;
uniform highp sampler2D original;
out vec4 frag;
vec4 kernel(float t){
 return vec4(-.5*t+t*t-.5*t*t*t,1.-2.5*t*t+1.5*t*t*t,
             .5*t+2.*t*t-1.5*t*t*t,-.5*t*t+.5*t*t*t);
}
// One-time reconstruction of the small transparent sprites. Filter premultiplied
// samples so that invisible RGB does not stain the jellyfish's fine tentacles.
void main(){
 ivec2 dims=textureSize(original,0);
 vec2 point=gl_FragCoord.xy*.5-.5;
 ivec2 base=ivec2(floor(point));
 vec2 t=fract(point);
 vec4 x=kernel(t.x), y=kernel(t.y);
 vec4 sum=vec4(0.);
 vec4 lo=vec4(1.),hi=vec4(0.);
 for(int j=0;j<4;j++)for(int i=0;i<4;i++){
   vec4 s=texelFetch(original,clamp(base+ivec2(i-1,j-1),ivec2(0),dims-1),0);
   s.rgb*=s.a;
   sum+=s*x[i]*y[j];
   if(i>0 && i<3 && j>0 && j<3){lo=min(lo,s);hi=max(hi,s);}
 }
 sum=clamp(sum,lo,hi);
 frag=vec4(sum.rgb/max(sum.a,1./255.),sum.a);
}
