#version 300 es
precision highp float;
in vec2 grid;
out vec2 uv;
out vec3 world;
out vec4 film;
out float spark;
uniform vec3 colors[4];
uniform vec4 canvasMap;
uniform vec4 motion;
uniform vec4 state;
uniform vec4 swim;
uniform highp int kind;
uniform highp int reef;
uniform vec4 motes[32];
uniform vec2 screen;
uniform highp int particles;
void main(){
 if(particles!=0){
  int i=gl_VertexID/6;
  int corner=gl_VertexID%6;
  vec2 q=vec2((corner==1||corner==3||corner==5)?1.:-1.,(corner==2||corner==4||corner==5)?1.:-1.);
  vec4 particle=motes[i];
  uv=q;
  world=vec3(particle.w,float(i),0.);
  film=vec4(0.);spark=0.;
  gl_Position=vec4(particle.xy+2.*particle.z*q/screen,0.,1.);
  return;
 }
 uv=grid;
 vec2 p=grid*512.;
 float T=motion.x,K=motion.y,r=motion.z,drag=motion.w;
 float swing=state.z;
 float breath=sin(T*1.94);
 float z=0.;
 float d=0.;
 float lag=0.;
 if((kind<3||kind==6)){
  vec2 pivot=vec2(256.,340.);
  vec2 axis=p-pivot;
  float anchor=smoothstep(0.,140.,-axis.y);
  vec2 radius=vec2(231.,246.);
  z=84.*sqrt(max(0.,1.-dot(axis/radius,axis/radius)));
  float yaw=.045*sin(T*.83)+.033*K;
  if(reef==0){
  p.x+=yaw*z+anchor*(sin(T*1.32)*4.);
  p.y+=anchor*(breath*3.5-K*10.);
  }
  float side=sign(axis.x);
  float hand=smoothstep(-16.,37.,axis.y);
  p.y+=hand*(2.8*sin(T*2.1+side*1.7)-K*6.);
  p.x+=side*hand*(K*3.+2.*cos(T*1.2));
  if(kind==1||kind==6){
   float tail=(1.-smoothstep(50.,165.,p.y))*smoothstep(283.,410.,p.x);
   p.x+=tail*7.*sin(T*1.43);
   p.y+=tail*9.*cos(T*1.43);
  }else if(kind==2){
   float fins=smoothstep(98.,154.,abs(axis.x))*(1.-smoothstep(256.,298.,p.y));
   float crest=1.-smoothstep(40.,130.,p.y);
   p.x+=crest*6.*sin(T*1.2);
   p.y+=fins*(9.*sin(T*3.1+side*.4)-6.*K);
   z+=fins*22.*cos(T*3.1);
  }
  // Keep contact with the glass while the upper body and fins respond separately.
  if(reef!=0){
  float rim=smoothstep(264.,340.,p.y)*(1.-smoothstep(340.,383.,p.y));
  p.y-=rim*smoothstep(30.,206.,abs(axis.x))*17.;
  float flex=swim.y+.35*swim.w;
  if(kind==0){
   p.x-=axis.x*.044*flex*anchor;
   p.y+=anchor*8.*flex+hand*side*swim.x*9.;
   z+=anchor*12.*flex;
  }else if(kind==2){
   p.x+=(1.-smoothstep(40.,130.,p.y))*swim.x*8.;
   p.y+=smoothstep(66.,146.,abs(axis.x))*side*flex*11.;
  }else{
   float wing=smoothstep(51.,156.,abs(axis.x));
   p.y+=wing*hand*(side*swim.x*10.+flex*12.);
   p.x+=wing*hand*side*swim.w*8.;
   p.y+=anchor*smoothstep(290.,427.,p.x)*flex*(kind==6?22.:12.);
   if(kind==6){
    float fluke=smoothstep(278.,420.,grid.x*512.)*(1.-smoothstep(121.,226.,grid.y*512.));
    p.x+=fluke*swim.y*13.;
    p.y+=fluke*swim.x*10.;
   }
  }
  }
  d=axis.x*.012+axis.y*.007;
 }else if(kind==3){
  vec2 center=vec2(344.,124.);
  vec2 axis=p-center;
  float a=.32;
  vec2 local=mat2(cos(a),-sin(a),sin(a),cos(a))*axis;
  float f=clamp((local.y-27.)/385.,0.,1.);
  float pump=sin(T*2.28)*.038-K*.085;
  float shell=1.-smoothstep(0.,128.,local.y);
  vec2 norm=local/vec2(155.,109.);
  z=sqrt(max(0.,1.-dot(norm,norm)))*94.;
  local.x*=1.+pump*(.95-.9*f);
  local.y*=1.-pump*shell*.65;
  lag=f*4.8;
  local.x+=f*(32.*sin(T*1.84-lag)+17.*sin(T*2.41-2.*lag+p.x*.026)-drag*.36);
  local.y+=f*(14.*cos(T*1.83-lag)+K*10.);
  z+=f*36.*sin(T*1.9-lag+p.x*.05);
  p=center+mat2(cos(a),sin(a),-sin(a),cos(a))*local;
  d=local.y*.019-local.x*.008;
 }else if(kind==7){
  vec2 axis=p-vec2(279.,204.);
  float flex=1.-smoothstep(55.,307.,p.x);
  float wave=T*2.45+.013*(p.x-115.);
  float fin=smoothstep(242.,355.,p.y)*smoothstep(190.,289.,p.x);
  z=72.*exp(-dot(axis/vec2(182.,88.),axis/vec2(182.,88.)));
  p.y+=flex*(31.*sin(wave)+K*19.);
  p.x+=flex*(8.*cos(wave)-drag*.17);
  p.x+=fin*(10.*sin(T*2.3)+6.*K);
  p.y-=fin*(11.*cos(T*2.3)+9.*K);
  z+=flex*24.*cos(wave)+fin*18.*sin(T*2.3);
  d=axis.x*.014-axis.y*.007;
 }else if(kind==4){
  vec2 axis=p-vec2(266.,199.);
  float body=axis.x*.866-axis.y*.5;
  float tail=pow(max(0.,1.-smoothstep(48.,241.,p.x)),1.4);
  float fin=smoothstep(222.,385.,p.y);
  vec2 norm=vec2(body/228.,(axis.x*.5+axis.y*.866)/91.);
  z=sqrt(max(0.,1.-dot(norm,norm)))*75.;
  p.y+=(40.*sin(T*2.22+body*.012)+K*24.)*tail;
  p.x+=tail*(11.*cos(T*2.22)-drag*.18);
  p.y-=fin*(15.*sin(T*2.+p.x*.02)+K*15.);
  p.x+=12.*fin*sin(T*1.92);
  z+=tail*32.*cos(T*2.22)+fin*35.*sin(T*1.92);
  d=body*.012;
 }else{
  // Liora: the dorsal fin ripples outward from the spine. The tail tightens
  // around its own spiral centre, and trails the upwards movement of the head.
  vec2 axis=p-vec2(232.,224.);
  float fin=smoothstep(291.,389.,p.x)*smoothstep(116.,185.,p.y)*(1.-smoothstep(292.,341.,p.y));
  float phase=T*5.1-p.x*.031+p.y*.018;
  float oscillation=sin(phase)*(.55+.33*state.w)+.26*swim.y;
  float crown=1.-smoothstep(25.,79.,p.y);
  p.x+=fin*(13.*oscillation-7.*K)+crown*(5.*sin(T*1.33)+4.*swim.y);
  p.y+=fin*(9.*cos(phase)-5.*K);
  float tail=smoothstep(319.,420.,p.y);
  vec2 centre=vec2(232.,434.);
  vec2 v=p-centre;
  float turn=tail*(.21*sin(T*1.62-p.y*.009)+.47*swim.x-.32*swim.w+.13*swim.y);
  p=centre+mat2(cos(turn),sin(turn),-sin(turn),cos(turn))*v*(1.+tail*(.075*swim.x-.09*swim.w));
  p.x+=tail*(15.*sin(T*1.5-.7)+12.*swim.y-drag*.10);
  p.y+=tail*(7.*cos(T*1.5)-9.*K);
  z=65.*exp(-dot(axis/vec2(95.,178.),axis/vec2(95.,178.)))+fin*32.*oscillation+tail*17.*cos(turn);
  d=axis.y*.022+axis.x*.009;
 }
 if(kind==3){
  float skirt=smoothstep(146.,415.,grid.y*512.);
  float squeeze=swim.y*.094+swim.w*.072;
  p.x+=skirt*(swim.x*41.+swim.y*14.)-(1.-skirt)*(p.x-334.)*squeeze;
  p.y+=swim.y*(12.-30.*skirt)+(1.-skirt)*(p.y-134.)*squeeze*.67;
  z+=skirt*swim.y*18.;
 }else if(kind==4||kind==7){
  float rear=1.-smoothstep(66.,287.,grid.x*512.);
  float flipper=smoothstep(226.,355.,grid.y*512.)*smoothstep(83.,228.,grid.x*512.);
  float tailLift=swim.y*46.+swim.x*19.+swim.w*29.;
  p.y+=rear*tailLift;
  p.x+=rear*(grid.y*512.-139.)*swim.y*.19;
  p.x+=flipper*(17.*swim.x-21.*swim.w);
  p.y+=flipper*(14.*swim.y-14.*swim.w);
  z+=rear*swim.x*38.+flipper*swim.y*24.;
 }
 vec2 centerOfMass=vec2(256.,kind==7?203.:238.);
 float ca=cos(swim.z),sa=sin(swim.z);
 p=centerOfMass+mat2(ca,sa,-sa,ca)*(p-centerOfMass);
 world=vec3(p,z);
 p+=(p-vec2(256.))*z*((kind<3||kind==6)?.00005:.00022);
 float flow=sin(d-state.x*1.7+state.z*.5);
 float shine=pow(.5+.5*sin(d*1.37-state.x*1.6),6.);
 float phase=state.x;
 float coord=clamp(.5+1.07*(uv.x-.5)+.45*(uv.y-.48)+.14*sin(phase+uv.y*5.)+.05*flow,0.,1.);
 // Anatomical axes from crown to tentacles, or snout to flukes.
 if(kind==3)coord=.70*uv.y+.30*(1.-uv.x)+.051*flow;
 if(kind==4||kind==7)coord=1.-uv.x+.072*flow+.055*(uv.y-.5);
 if(kind==2)coord=uv.y+.068*flow;
 vec3 tint=mix(colors[0],colors[1],smoothstep(.09,.52,coord));
 tint=mix(tint,colors[2],smoothstep(.52,.92,coord));
 if(kind==5){
  float rail=.18*sin(uv.y*9.-phase)+uv.x;
  tint=mix(colors[0],colors[1],smoothstep(.08,.52,uv.y+.14*rail));
  tint=mix(tint,colors[2],smoothstep(.45,.92,uv.y+.12*rail));
  float wave=pow(.5+.5*cos(uv.y*9.-phase*2.-motion.x*1.45),5.);
  tint=mix(tint,colors[1],wave*.24);
 }
 float glint=pow(.5+.5*cos(d*2.4-phase*2.+uv.y*6.),14.);
 tint=mix(tint,vec3(1.),.26*glint*(.40+.60*shine));
 film=vec4(tint,shine);
 spark=glint;
 vec2 clip=(p-256.)/320.;
 gl_Position=vec4(vec2(clip.x,-clip.y)*canvasMap.xy+canvasMap.zw,-z/400.,1.);
}