#version 300 es
precision highp float;
in vec2 uv;
in vec3 world;
in vec4 film;
in float spark;
uniform highp sampler2D skin;
uniform vec4 motion;
uniform vec4 state;
uniform vec4 eyes;
uniform vec4 swim;
uniform highp int kind;
out vec4 frag;
uniform vec3 colors[4];
uniform highp int particles;
float segment(vec2 p, vec2 a, vec2 b){
 vec2 d=b-a;
 return length(p-a-d*clamp(dot(p-a,d)/dot(d,d),0.,1.));
}
void main(){
 if(particles!=0){
  float id=world.y;
  float angle=.29*sin(id*2.4+abs(world.x)*3.);
  vec2 q=mat2(cos(angle),sin(angle),-sin(angle),cos(angle))*uv;
  float r=length(q);
  float haze=exp(-4.8*r*r);
  vec3 ink=mix(colors[0],colors[2],.5+.5*sin(id*2.4));
  float alpha;
  if(world.x<0.){
   float ring=1.-smoothstep(.026,.125,abs(r-.7));
   float star=1.-smoothstep(.06,.16,length(q-vec2(-.28,.33)));
   alpha=.76*ring+.16*haze+.89*star;
   ink=mix(ink,vec3(1.),.64+.33*star);
  }else{
   float body=length((q-vec2(-.19,-.38))*vec2(.82,1.12))-.237;
   float stem=segment(q,vec2(.038,-.34),vec2(.038,.59))-.077;
   float flag=segment(q,vec2(.046,.555),vec2(.39,.30))-.095;
   float tip=segment(q,vec2(.39,.30),vec2(.45,.09))-.07;
   float shape=1.-smoothstep(-.04,.038,min(min(body,stem),min(flag,tip)));
   ink=mix(ink,vec3(1.),.22+.49*shape);
   float trail=exp(-21.*(q.x-.10-.12*q.y)*(q.x-.10-.12*q.y))*smoothstep(.08,.55,-q.y)*(1.-smoothstep(.51,.97,-q.y));
   ink=mix(ink,colors[1],.64*trail);
   alpha=.86*shape+.36*haze+.29*trail;
  }
  float a=clamp(alpha,0.,1.)*abs(world.x);
  frag=vec4(ink*a,a);
  return;
 }
 float T=state.x,K=motion.y;
 vec4 col=texture(skin,uv);
 if(col.a<.004)discard;
 vec2 a=uv*512.-eyes.xy,b=uv*512.-eyes.zw;
 vec2 e=dot(a,a)<dot(b,b)?a:b;
 float size=(kind<3||kind==6)?16.:12.;
 if(kind==3)size=11.;
 if(kind==2)size=15.;
 if(kind==5)size=12.5;
 float eye=1.-smoothstep(size-.4,size+2.,length(e*vec2(1.,.91)));
 float closed=state.y;
 if(eye>.001&&closed>.001){
  vec2 st=uv-e/512.;
  vec3 base=mix(texture(skin,st-vec2(size*1.34/512.,0)).rgb,texture(skin,st+vec2(size*1.34/512.,0)).rgb,clamp(.5+e.x/size*.5,0.,1.));
  float curve=abs(e.y+1.5-3.*(e.x/size)*(e.x/size));
  float eyelid=(1.-smoothstep(.6,1.85,curve))*(1.-smoothstep(.53,.83,abs(e.x/size)));
  col.rgb=mix(col.rgb,mix(base,vec3(.05,.10,.22),eyelid),eye*closed);
 }
 vec3 n=normalize(cross(dFdy(world),dFdx(world)));
 vec3 lamp=normalize(vec3(.45*sin(T*.75),-.42,.93));
 float shimmer=pow(max(0.,dot(n,lamp)),25.);
 vec3 tint=film.rgb;
 float shine=film.a;
 float glint=spark;
 float value=dot(col.rgb,vec3(.25,.58,.17));
 vec3 dye=tint-dot(tint,vec3(.25,.58,.17));
 vec3 c=col.rgb+(1.-eye)*(.65*(vec3(value)-col.rgb)+dye*((kind<3||kind==6)?.78:1.02))*smoothstep(.04,.36,value)*(1.-smoothstep(.77,1.,value));
 float lit=(1.-eye)*(.18*shimmer+.14*shine+.09*K+.05*state.w);
 c+=lit*(vec3(1.)-c)*1.55;
 c=mix(c,vec3(dot(c,vec3(.25,.6,.15))),-.26);
 if(swim.w>.001){
  vec2 cheek=(e-vec2(0.,size*1.68))/vec2(size*1.66,size*.78);
  float blush=exp(-dot(cheek,cheek))*.62*swim.w;
  c=mix(c,vec3(1.,.44,.61),blush);
  c+=vec3(.12,.075,.046)*swim.w*shine;
 }
 // Enforce the exclusion after the texture, blush, lighting and gamut clipping.
 c=clamp(c,0.,1.);
 c.g=min(c.g,c.b+.45*max(0.,c.r-c.b));
 // A single custom accent can appear only on the very tip of a glint.
 float pin=smoothstep(.90,1.,glint*shine)*(1.-eye);
 c=mix(c,mix(colors[3],vec3(1.),.50),pin);
 if(colors[3].g>max(colors[3].r,colors[3].b)){
   // Mint highlight. Suppress yellow on its warm edge.
   if(c.r>c.b)c.g=min(c.g,c.b+.45*(c.r-c.b));
 }else if(colors[3].r>=colors[3].g && colors[3].g>colors[3].b){
   // Gold highlight. No green on the cool edge.
   c.g=min(c.g,max(c.r,c.b));
 }else{
   c.g=min(c.g,c.b+.45*max(0.,c.r-c.b));
 }
 frag=vec4(c*col.a,col.a);
}