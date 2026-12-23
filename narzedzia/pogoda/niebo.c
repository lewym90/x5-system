// Niebo i droga do ekranu Pogoda (X5 System): chmury objętościowe, słońce/księżyc, gwiazdy, wzgórza, droga (sucha, mokra, w śniegu, oblodzona).
// gcc -O3 -march=native -ffast-math -fopenmp niebo.c -o niebo -lm ;  ./niebo scena wyj.ppm
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>
#define W 1280
#define H 720
#define HOR 405.f
typedef struct {float x,y,z;} V;
static inline V v(float x,float y,float z){V a={x,y,z};return a;}
static inline V add(V a,V b){return v(a.x+b.x,a.y+b.y,a.z+b.z);} static inline V mul(V a,float k){return v(a.x*k,a.y*k,a.z*k);} static inline V mulv(V a,V b){return v(a.x*b.x,a.y*b.y,a.z*b.z);}
static inline float dot(V a,V b){return a.x*b.x+a.y*b.y+a.z*b.z;} static inline V norm(V a){return mul(a,1/sqrtf(dot(a,a)));} static inline V mix(V a,V b,float t){return add(mul(a,1-t),mul(b,t));}
static inline float cl(float x,float a,float b){return x<a?a:x>b?b:x;} static inline float ss(float a,float b,float x){float t=cl((x-a)/(b-a),0,1);return t*t*(3-2*t);} static inline float mx(float a,float b){return a>b?a:b;} static inline float mn(float a,float b){return a<b?a:b;}
static inline unsigned hs(int x,int y,int z){unsigned h=x*374761393u+y*668265263u+z*2147483647u*3;h=(h^(h>>13))*1274126177u;return h^(h>>16);}
static inline float hf(int x,int y,int z){return (hs(x,y,z)&0xffffff)/16777215.f;}
#define N 128
static float BT[N][N][N],DT[N][N][N];
static float grad(int x,int y,int z,float fx,float fy,float fz,int p){unsigned h=hs(((x%p)+p)%p,((y%p)+p)%p,((z%p)+p)%p+p*91)%12;static const float g[12][3]={{1,1,0},{-1,1,0},{1,-1,0},{-1,-1,0},{1,0,1},{-1,0,1},{1,0,-1},{-1,0,-1},{0,1,1},{0,-1,1},{0,1,-1},{0,-1,-1}};return g[h][0]*fx+g[h][1]*fy+g[h][2]*fz;}
static float perlin(float x,float y,float z,int p){int X=floorf(x),Y=floorf(y),Z=floorf(z);float a=x-X,b=y-Y,c=z-Z;float u=a*a*a*(a*(a*6-15)+10),w=b*b*b*(b*(b*6-15)+10),q=c*c*c*(c*(c*6-15)+10);float r=0;for(int i=0;i<8;i++){int dx=i&1,dy=i>>1&1,dz=i>>2;r+=grad(X+dx,Y+dy,Z+dz,a-dx,b-dy,c-dz,p)*(dx?u:1-u)*(dy?w:1-w)*(dz?q:1-q);}return r;}
static float worley(float x,float y,float z,int p){int X=floorf(x),Y=floorf(y),Z=floorf(z);float m=9;for(int i=-1;i<2;i++)for(int j=-1;j<2;j++)for(int k=-1;k<2;k++){int a=X+i,b=Y+j,c=Z+k,A=((a%p)+p)%p,B=((b%p)+p)%p,C=((c%p)+p)%p;float dx=a+hf(A,B,C+p*7)-x,dy=b+hf(A+17,B+5,C+p*7)-y,dz=c+hf(A+3,B+41,C+p*7)-z,d=dx*dx+dy*dy+dz*dz;if(d<m)m=d;}return 1-mn(1,sqrtf(m));}
static void tex(void){
 #pragma omp parallel for schedule(dynamic)
 for(int z=0;z<N;z++)for(int y=0;y<N;y++)for(int x=0;x<N;x++){float a=(float)x/N,b=(float)y/N,c=(float)z/N;
  float p=0,am=.55f;for(int f=4;f<=32;f*=2){p+=am*perlin(a*f,b*f,c*f,f);am*=.52f;} p=cl(p*.85f+.5f,0,1);
  float w=worley(a*4,b*4,c*4,4)*.6f+worley(a*8,b*8,c*8,8)*.27f+worley(a*16,b*16,c*16,16)*.13f;
  BT[z][y][x]=cl(w*.55f+p*.62f-.08f,0,1);
  DT[z][y][x]=worley(a*8,b*8,c*8,8)*.55f+worley(a*16,b*16,c*16,16)*.3f+worley(a*32,b*32,c*32,32)*.15f;}
}
static inline float tx(float T[N][N][N],float x,float y,float z){x*=N;y*=N;z*=N;int X=floorf(x),Y=floorf(y),Z=floorf(z);float a=x-X,b=y-Y,c=z-Z;int x0=X&127,x1=(X+1)&127,y0=Y&127,y1=(Y+1)&127,z0=Z&127,z1=(Z+1)&127;
 #define L(p,q,t) ((p)+((q)-(p))*(t))
 return L(L(L(T[z0][y0][x0],T[z0][y0][x1],a),L(T[z0][y1][x0],T[z0][y1][x1],a),b),L(L(T[z1][y0][x0],T[z1][y0][x1],a),L(T[z1][y1][x0],T[z1][y1][x1],a),b),c);}
typedef struct {const char*n; V slon; V kslon; V zen; V hor; V amb; float pokr, gest, dol, gora, skala, sx, sz; float mgla; V kmgla; float gwiazdy, cirrus; int ziemia; /*0 sucha 1 mokra 2 snieg 3 lod*/ float eksp; float dysk; int ksiezyc; int piorun; V ciemne;} S;
static S sc[]={
 // nazwa          kierunek slonca     kolor slonca        zenit              horyzont           otoczenie         pokr gest dol  gora  skala  przes       mgla  kolor mgly        gw cirr ziem eksp dysk ks pio
 {"slonce-dzien",  {.40,.355,1},        {1.0,.93,.80},     {.028,.125,.44},    {.34,.55,.84},     {.36,.50,.74},    .47,.05,1500,3000,5200, 3.1,2.2,   .00005,{.62,.75,.90},   0,.30,0, 0.5,1,0,0,{.05,.08,.03}},
 {"slonce-wieczor",{.42,.075,1},       {1.0,.50,.20},     {.045,.075,.30},     {1.05,.40,.15},     {.22,.15,.27},    .50,.05,1700,3000,6400, 5.6,1.1,   .00007,{.95,.52,.30},   0,.45,0,  0.44,1,0,0,{.012,.010,.016}},
 {"czysta-noc",    {.42,.325,1},        {.42,.50,.68},     {.006,.012,.034},  {.035,.055,.10},   {.02,.03,.06},    .02,.04,1800,2700,5200, 1.4,7.3,   .00005,{.04,.06,.10},   1,.12,0,  0.8,1,1,0,{.006,.009,.012}},
 {"chmury-dzien",  {.80,.60,1},        {1.0,.95,.86},     {.055,.19,.50},    {.48,.65,.84},     {.40,.52,.70},    .55,.075,1300,3300,5600, 8.2,3.4,   .00007,{.66,.76,.88},   0,.3,0,  0.46,1,0,0,{.045,.075,.03}},
 {"chmury-noc",    {.30,.315,1},        {.40,.48,.66},     {.007,.013,.034},  {.04,.06,.105},    {.022,.032,.06},  .56,.055,1300,2900,5600, 2.2,9.4,   .00006,{.045,.065,.11}, .9,.1,0, 0.95,1,1,0,{.006,.009,.012}},
 {"pochmurno-noc",    {.30,.315,1},        {.13,.16,.23},     {.022,.030,.055},  {.09,.11,.165},    {.05,.064,.10},  .76,.035,900,2500,6000, 4.1,6.6,   .00006,{.045,.065,.11}, 0,0,0, 0.95,0,0,0,{.006,.009,.012}},
 {"pochmurno",     {.30,.70,1},        {.55,.58,.62},     {.30,.36,.44},     {.56,.61,.67},     {.42,.47,.54},    .74,.035,900,2500,6000, 4.1,6.6,   .00010,{.60,.65,.71},   0,0,0,   0.42,0,0,0,{.05,.065,.04}},
 {"mgla",          {.35,.22,1},        {1.0,.86,.66},     {.50,.56,.62},     {.78,.78,.76},     {.60,.62,.64},    .30,.02,1500,2300,6000, 2.7,3.3,   .0024,{.76,.765,.755},  0,0,0,   0.55,.6,0,0,{.045,.05,.045}},
 {"mgla-noc",          {.35,.22,1},        {.16,.18,.24},     {.055,.068,.10},     {.13,.15,.205},     {.09,.105,.145},    .30,.02,1500,2300,6000, 2.7,3.3,   .0024,{.125,.145,.20},  0,0,0,   0.9,0,0,0,{.01,.013,.018}},
 {"deszcz",        {.30,.60,1},        {.30,.34,.40},     {.10,.13,.18},     {.34,.40,.47},     {.20,.245,.30},   .80,.045,700,2700,5000, 6.3,1.9,   .00035,{.33,.385,.45},  0,0,1,   0.52,0,0,0,{.02,.03,.025}},
 {"burza",         {.10,.30,1},        {.16,.18,.27},     {.030,.036,.062},  {.17,.18,.25},     {.075,.085,.135}, .84,.06,600,3600,4300, 9.1,4.8,    .00028,{.15,.165,.235}, 0,0,1,   0.62,0,0,1,{.010,.013,.018}},
 {"snieg",         {.35,.38,1},        {.62,.64,.70},     {.30,.37,.50},     {.66,.73,.84},     {.46,.53,.66},    .72,.03,800,2300,6000, 3.6,8.7,    .00022,{.52,.62,.78},    0,0,2,   0.40,0,0,0,{.045,.055,.075}},
 {"snieg-noc",     {.35,.38,1},        {.13,.15,.21},     {.035,.045,.08},   {.13,.15,.22},     {.07,.085,.14},   .72,.03,800,2300,6000, 3.6,8.7,    .00025,{.10,.13,.21},   0,0,2,   0.72,0,0,0,{.03,.038,.06}},
 {"slisko",        {.44,.13,1},        {1.0,.66,.50},     {.12,.22,.42},     {.95,.62,.52},     {.36,.42,.56},    .40,.035,1900,2900,7000, 7.7,2.9,   .00010,{.58,.46,.60},    0,.4,3,  0.46,1,0,0,{.10,.12,.16}},
 {"deszcz-noc",    {.30,.60,1},        {.09,.11,.16},     {.016,.022,.040},  {.075,.095,.14},   {.04,.052,.085},  .80,.045,700,2700,5000, 6.3,1.9,   .00035,{.07,.088,.13},  0,0,1,   0.85,0,0,0,{.006,.009,.012}},
};
static S s; static V sun;
static float dens(V p,int det){float h=(p.y-s.dol)/(s.gora-s.dol);if(h<0||h>1)return 0;float k=1/(s.skala*3.1f);float b=tx(BT,p.x*k+s.sx,p.y*k*1.25f,p.z*k+s.sz);
 float duz=tx(BT,p.x*k*.23f+s.sz,.37f,p.z*k*.23f+s.sx); // wielkie skupiska i przerwy
 float pr=ss(0,.12f,h)*(s.pokr>.7f?1-ss(.6f,1,h)*.7f:1-ss(.18f,1,h)*.93f);
 float c=s.pokr+(duz-.5f)*(s.pokr>.7f?.35f:.9f);float d=(b*pr-(1-c))/mx(.08f,c);if(d<=0)return 0;
 if(det){float e=tx(DT,p.x*k*5.3f,p.y*k*5.3f+.2f,p.z*k*5.3f);d-=(1-e)*.42f*(1-mn(1,d))*1.1f; if(d<.35f){float e2=tx(DT,p.x*k*16,p.y*k*16,p.z*k*16);d-=(1-e2)*.16f*(1-d/.35f);} }
 return cl(d,0,1);}
static inline float hg(float c,float g){float a=1+g*g-2*g*c;return (1-g*g)/(4*3.14159f*a*sqrtf(a));}
static V niebo(V d){float y=mx(0,d.y),c=mx(0,dot(d,sun));float t=powf(1-y,3.2f);V k=mix(s.zen,s.hor,t);
 float niski=1-ss(0,.35f,sun.y);k=add(k,mul(s.kslon,(powf(c,8)*.18f+powf(c,64)*.35f+powf(c,500)*.7f)*(s.ksiezyc?.35f:s.dysk)*(1+niski*.6f)));
 if(niski>0&&!s.ksiezyc&&s.dysk>0)k=add(k,mul(s.kslon,powf(c,3)*.35f*niski*powf(1-y,5)));return k;}
static float fb2(float x,float y,int o){float r=0,a=.5f;for(int i=0;i<o;i++){r+=a*perlin(x,y,i*3.7f+.5f,4096);x*=2.03f;y*=2.03f;a*=.5f;}return r;}
static V gwiazdy(V d){V r=v(0,0,0);if(s.gwiazdy<=0||d.y<0)return r;for(int w=0;w<3;w++){float g=w==0?70:w==1?150:320;float a=atan2f(d.x,d.z)*g,b=asinf(d.y)*g;int X=floorf(a),Y=floorf(b);for(int i=-1;i<2;i++)for(int j=-1;j<2;j++){float h=hf(X+i,Y+j,w*77+5);if(h>(w==0?.010f:w==1?.022f:.085f))continue;float dx=X+i+hf(X+i,Y+j,9+w)-a,dy=Y+j+hf(X+i,Y+j,31+w)-b;float rr=(dx*dx+dy*dy)*(w==0?1:.32f)*(w==2?.35f:1);float j2=powf(hf(X+i,Y+j,55+w),w==0?3:5);float q=expf(-rr*170)*(.25f+j2*2.6f)*(w==0?1.5f:w==1?.8f:.5f);float ck=hf(X+i,Y+j,71);r=add(r,mul(v(.75f+.35f*ck,.85f,1.15f-.35f*ck),q));}}
 float m=dot(d,norm(v(-.75f,.62f,.25f)));float pas=expf(-m*m*16);float n=fb2(d.x*4+9,d.y*4+d.z*3,5)*.9f+.5f,c=fb2(d.x*9+2,d.y*9+d.z*7,5)+.5f;r=add(r,mul(v(.55f,.62f,.95f),pas*mx(0,n-.18f)*.12f*(.35f+c)));return mul(r,s.gwiazdy*ss(0,.10f,d.y));}
static V chmury(V d,V tlo,float jit,V*blysk){if(d.y<.012f)return tlo;float t0=s.dol/d.y,t1=mn(s.gora/d.y,60000);if(t0>60000)return tlo;int n=d.y>.25f?72:96;float dt=(t1-t0)/n;float T=1;V L=v(0,0,0);float c=dot(d,sun);float ph=mx(hg(c,.62f),hg(c,-.18f)*.75f)*1.0f+hg(c,.9f)*.22f;float sred=0,sw=0;
 for(int i=0;i<n&&T>.01f;i++){float t=t0+(i+jit)*dt;V p=mul(d,t);float q=dens(p,1);if(q<=0)continue;float od=0,st=70;V l=p;for(int j=0;j<6;j++){l=add(l,mul(sun,st));od+=dens(l,j<3)*st;st*=1.75f;}
  float beer=expf(-od*s.gest*.34f)+.28f*expf(-od*s.gest*.07f)+.09f*expf(-od*s.gest*.012f);float pow1=1-expf(-q*dt*s.gest*2.2f)*.55f;float h=(p.y-s.dol)/(s.gora-s.dol);
  V li=add(mul(s.kslon,beer*pow1*mn(ph,.42f)*13.5f*(s.ksiezyc?.55f:1)),mul(s.amb,.42f+.75f*h));
  if(blysk){V q1=v(p.x-blysk[0].x,p.y-blysk[0].y,p.z-blysk[0].z);float r2=dot(q1,q1);li=add(li,mul(v(.72f,.78f,1.25f),2.4e6f/(r2+5e5f)*(.4f+.6f*expf(-q*3))));}
  float e=expf(-q*s.gest*dt*.42f);L=add(L,mul(li,T*(1-e)));sred+=t*T*(1-e);sw+=T*(1-e);T*=e;}
 if(sw>0){float od=sred/sw;float hz=1-expf(-od*mx(s.mgla*.35f,.000028f));V hk=niebo(norm(v(d.x,mx(.02f,d.y*.4f),d.z)));L=add(mul(L,1-hz),mul(hk,(1-T)*hz));}
 return add(L,mul(tlo,T));}
static float img[H][W][3];
static inline V kier(float x,float y){return norm(v((x-W/2.f)/880.f,(HOR-y)/880.f,1));}
static float rid(float x,float o,int k){float r=0,a=.55f,p=1;for(int i=0;i<k;i++){float n=1-fabsf(perlin(x,o+i*7.3f,.5f,4096))*2.1f;n=mx(0,n);n*=n;r+=a*n*p;p=n*.6f+.4f;x*=2.07f;a*=.5f;}return r;}
static float choinki(float x,float g,float hh,int w,int z){float d=0;int X=floorf(x*g);for(int i=-2;i<3;i++){float c=(X+i+hf(X+i,w,3+z))/g,h=hh*(.42f+.70f*hf(X+i,w,12+z)),r=h*(.17f+.10f*hf(X+i,w,8+z));float dx=fabsf(x-c)/r;if(dx<1){float sch=(1-dx)*h;sch+=(fabsf(fmodf(sch*.55f+hf(X+i,w,5),1)-.5f)-.25f)*h*.10f*(1-dx);d=mx(d,sch);}}return d;}
static float gora(float x,int w){if(w==0)return 34+rid(x*.0021f+2.2f,3.3f,7)*150*(.55f+.55f*ss(-.2f,.35f,perlin(x*.0016f+.7f,9.1f,.5f,4096)+.12f));
 if(w==1)return 16+rid(x*.0032f+11,8.1f,6)*78*(.5f+.6f*ss(-.2f,.4f,perlin(x*.0023f+5,2.1f,.5f,4096)));
 if(w==2){float b=16+fb2(x*.004f+20,6.2f,4)*24;return mx(3,b)+choinki(x,.21f,13,2,0)*.9f+mx(0,choinki(x+3,.33f,9,2,40))*.3f;}
 float o=fabsf(x-700)/640.f;float b=2+44*powf(o,2.1f)*(1+.5f*fb2(x*.006f,4.4f,3));return b+mx(choinki(x,.075f,42,3,0),choinki(x+7,.12f,30,3,60))*(.30f+.95f*ss(.05f,.85f,o));}
static int war=1;
int main(int n,char**a){war=n>3?atoi(a[3]):1;tex();int k=-1;for(int i=0;i<(int)(sizeof sc/sizeof*sc);i++)if(!strcmp(sc[i].n,a[1]))k=i;if(k<0)return 1;s=sc[k];sun=norm(s.slon);V bl[1]={v(war==2?709:1500,1500,5200)};if(!war)s.piorun=0;V*B=s.piorun?bl:0;
 int hor=HOR+1;
 #pragma omp parallel for schedule(dynamic,4)
 for(int y=0;y<hor;y++)for(int x=0;x<W;x++){V sum=v(0,0,0);for(int q=0;q<2;q++){V d=kier(x+.25f+.5f*q,y+.25f+.5f*(1-q));V t=niebo(d);
   if(s.gwiazdy>0)t=add(t,gwiazdy(d));
   if(s.cirrus>0&&d.y>.02f){float u=d.x/d.y,w=d.z/d.y;float c=fb2(u*.55f+w*.18f+3,w*.22f+u*.05f,6)+.5f,c2=fb2(u*2.4f+w*.9f,w*.8f,5)+.5f;float m=ss(.42f,.95f,c*.75f+c2*.38f)*s.cirrus*ss(.03f,.22f,d.y);V kc=add(mul(s.kslon,.55f+.6f*powf(mx(0,dot(d,sun)),6)),mul(s.amb,.5f));t=mix(t,kc,m*.55f);}
   float c=dot(d,sun);if(s.dysk>0&&!s.ksiezyc){float ex=d.x/d.z-sun.x/sun.z,ey=d.y/d.z-sun.y/sun.z,r=sqrtf(ex*ex+ey*ey);if(c>0)t=add(t,mul(s.kslon,ss(.0205f,.0170f,r)*14*s.dysk));}
   if(s.ksiezyc){V up=v(0,1,0),rx=norm(v(sun.z,0,-sun.x));V ry=v(sun.y*rx.z-sun.z*rx.y,sun.z*rx.x-sun.x*rx.z,sun.x*rx.y-sun.y*rx.x);float px=(d.x/d.z-sun.x/sun.z)/.036f,py=(sun.y/sun.z-d.y/d.z)/.036f,rr=px*px+py*py;if(rr<1.05f&&c>0){float z=sqrtf(mx(0,1-rr));float faza=ss(-.18f,.30f,px*.86f+z*.42f+py*-.12f);float pl=fb2(px*1.7f+4,py*1.7f+2,5)+.5f,kr=fb2(px*6+1,py*6,4)+.5f;float al=(.62f+.55f*ss(.35f,.62f,pl))*(.86f+.28f*kr);float kraw=1-ss(.93f,1.03f,sqrtf(rr));t=mix(t,mul(v(1.0f,.97f,.90f),al*1.25f),kraw*cl(faza,0,1));}(void)up;(void)ry;}
   sum=add(sum,chmury(d,t,hf(x,y,q+100),B));}
   sum=mul(sum,.5f);img[y][x][0]=sum.x;img[y][x][1]=sum.y;img[y][x][2]=sum.z;}
 if(s.piorun){ // błyskawica: łamana z odgałęzieniami, rysowana jako odległość do odcinków
  static float bx[4000],by[4000],bj[4000];int m=0;srand(war==2?29:11);for(int g=0;g<7;g++){float x=g==0?(war==2?760:905):0,y=g==0?40:0,j=g==0?1:.38f;float kx=0;if(g>0){int o=12+rand()%60;x=bx[o];y=by[o];kx=(rand()%2?1:-1)*(1.6f+rand()%100/60.f);}int L=g==0?86:18+rand()%22;for(int i=0;i<L&&y<HOR-6;i++){bx[m]=x;by[m]=y;bj[m]=j*(g==0?1:1-(float)i/L);m++;x+=kx+(rand()%1000/1000.f-.5f)*11+(rand()%9==0?(rand()%2?9:-9):0);y+=g==0?3.8f:2.1f+rand()%100/70.f;}bj[m]=0;bx[m]=-1;m++;}
  #pragma omp parallel for
  for(int y=0;y<hor;y++)for(int x=0;x<W;x++){float g=0;for(int i=0;i+1<m;i++){if(bj[i]<=0||bj[i+1]<=0||bx[i+1]<0)continue;float ax=bx[i],ay=by[i],dx=bx[i+1]-ax,dy=by[i+1]-ay,t=cl(((x-ax)*dx+(y-ay)*dy)/(dx*dx+dy*dy+1e-6f),0,1),ex=x-ax-t*dx,ey=y-ay-t*dy,r2=ex*ex+ey*ey;if(r2>16000)continue;float q=bj[i]*(9*expf(-r2/(1.1f*bj[i]+.35f))+.55f*expf(-r2/38)+.045f*expf(-r2/900)*.35f);g=mx(g,q);}
   g*=ss(80,150,y);img[y][x][0]+=g*.78f;img[y][x][1]+=g*.84f;img[y][x][2]+=g*1.12f;}}
 // góry i las: 2 pasma gór, 2 ściany lasu
 float sr[3]={0,0,0};for(int x=0;x<W;x+=8)for(int c=0;c<3;c++)sr[c]+=img[hor-60][x][c]/160; V sh=v(sr[0],sr[1],sr[2]);
 V haz=s.mgla>.0003f?s.kmgla:mul(sh,.96f);int zima=s.ziemia>=2;
 for(int w=0;w<4;w++){float od=w==0?16000:w==1?8000:w==2?1900:620;float hz=1-expf(-od*mx(s.mgla*.8f,.000034f));hz=cl(hz,0,.99f);
  #pragma omp parallel for
  for(int x=0;x<W;x++){float g=gora(x+.5f,w),g2=gora(x+3.5f,w);float gy=HOR-g;
   for(int y=mx(0,floorf(gy)-1);y<hor;y++){float al=cl(y+1-gy,0,1);V k;
    if(w<2){float dep=y-gy;float n1=fb2(x*.022f+w*7,y*.035f,5),n2=fb2(x*.09f,y*.11f+w*3,4);float zb=fb2(x*.013f+dep*.009f+w*5,y*.004f,4);float sl=ss(-.16f,.20f,zb+n1*.5f+(sun.x>0?1:-1)*(g2-g)*-.02f);
     V sk=mix(mul(s.ciemne,1.5f),add(mul(s.amb,.20f),mul(s.kslon,.18f)),.35f+.4f*n2+.25f*sl);float sn=ss(zima?-60:26,zima?-10:64,g*.55f-dep*.9f+n1*44+(w==0?6:-14))*(.55f+.45f*ss(-.2f,.2f,n2+.1f));V sb=add(mul(s.amb,.55f+.2f*sl),mul(s.kslon,(.18f+.62f*sl)*(s.ksiezyc?.5f:1)*.55f));k=mix(sk,sb,cl(sn,0,1));}
    else{float dep=y-gy;float n=fb2(x*.35f,y*.24f+w*9,3);k=mul(s.ciemne,(.8f+1.1f*n+.5f)*(w==2?1.25f:.8f));k=add(k,mul(s.kslon,.035f*ss(8,0,dep)*(s.ksiezyc?.6f:1)));if(zima){float q=ss(.02f,.32f,n+.5f*ss(26,0,dep)-.12f);k=mix(k,add(mul(s.amb,.62f),mul(s.kslon,.12f)),q*.75f);}}
    float niz=ss(HOR-(w<2?110:34),HOR,y);float h2=cl(hz+(1-hz)*niz*(w<2?.55f:s.mgla>.0003f?.5f:.16f),0,.99f);k=mix(k,haz,h2);
    for(int c=0;c<3;c++)img[y][x][c]=img[y][x][c]*(1-al)+((float*)&k)[c]*al;}}}
 // jezioro: lustro z falą albo lód
 float fala=s.ziemia==1?1.7f:s.ziemia==0?.55f:.12f; if(!strcmp(s.n,"mgla"))fala=.18f; if(!strcmp(s.n,"czysta-noc")||!strcmp(s.n,"slonce-wieczor"))fala=.33f;
 V wod=mul(add(mul(s.zen,.20f),v(.002f,.012f,.016f)),s.gwiazdy>.5f?.6f:1);
 #pragma omp parallel for schedule(dynamic,4)
 for(int y=hor;y<H;y++)for(int x=0;x<W;x++){float R[3]={0,0,0};float zy=y-HOR;V d=kier(x+.5f,y+.5f);float t=1.7f/mx(1e-4f,-d.y);float X=d.x*t,Z=d.z*t;
   float lod=0,sn=0;if(s.ziemia>=2){float a=fb2(X*.09f+3,Z*.022f,5)+.5f,b=fb2(X*.6f,Z*.16f,4)+.5f;sn=ss(s.ziemia==2?.18f:.50f,s.ziemia==2?.42f:.72f,a*.8f+b*.25f);lod=1;}
   int nn=6;for(int q=0;q<nn;q++){float jx=hf(x,y,q+7)-.5f,jy=hf(x,y,q+31)-.5f;float f=expf(-t*.010f)*.75f+.25f;
     float n1=fb2((X+jx*.02f*t*.02f)*.9f,Z*.33f*1.4f+q*.004f,4),n2=fb2(X*3.3f+7,Z*1.25f,3);float ny=(n1*1.0f+n2*.45f)*fala;float am=(16+zy*.52f)*f;
     float yy=HOR-1-zy*(.985f)+ny*am+jy*(2+zy*.06f)*(lod?2.5f:1),xx=x+(n2*.8f+n1*.3f)*fala*am*.30f+jx*(1.5f+zy*.03f)*(lod?3:1);if(yy>HOR-2)yy=2*(HOR-2)-yy;yy=cl(yy,0,hor-2);xx=cl(xx,0,W-2);int Y=yy,XX=xx;float fy=yy-Y,fx=xx-XX;for(int c=0;c<3;c++)R[c]+=mn(s.gwiazdy>.5f&&yy<HOR-150&&!(xx>850)?.055f+.6f*img[hor-160][XX][c]+(s.pokr>.3f?.4f:0):99,(img[Y][XX][c]*(1-fx)+img[Y][XX+1][c]*fx)*(1-fy)+(img[Y+1][XX][c]*(1-fx)+img[Y+1][XX+1][c]*fx)*fy);}
   V r=v(R[0]/nn,R[1]/nn,R[2]/nn);float fr=.16f+.84f*powf(1-mx(0,-d.y),4.2f);V k=add(mul(r,fr),mul(wod,1-fr));
   if(lod){float pek=fabsf(fb2(X*.35f+9,Z*.10f,4));float pe=ss(.018f,.0f,pek)*.35f;V lk=add(mul(s.amb,.40f),mul(r,.52f));lk=add(lk,mul(s.amb,pe));V sk=add(mul(s.amb,1.02f),mul(s.kslon,.20f+.3f*sun.y));float zas=fb2(X*.22f,Z*.05f+1,5);sk=mul(sk,.93f+.32f*zas);k=mix(lk,sk,sn*.93f);}
   float hz=1-expf(-t*mx(s.mgla,.00025f));k=mix(k,haz,cl(hz,0,.985f));img[y][x][0]=k.x;img[y][x][1]=k.y;img[y][x][2]=k.z;}
 // brzeg: cienka jasna/ciemna linia wody
 for(int x=0;x<W;x++)for(int c=0;c<3;c++){img[hor-1][x][c]=img[hor-1][x][c]*.75f+img[hor][x][c]*.25f;}
 FILE*f=fopen(a[2],"wb");fprintf(f,"P6\n%d %d\n255\n",W,H);for(int y=0;y<H;y++)for(int x=0;x<W;x++){float lum=img[y][x][0]*.25f+img[y][x][1]*.62f+img[y][x][2]*.13f;float win=1-.22f*((x-640.f)*(x-640.f)/409600.f*.7f+(y-330.f)*(y-330.f)/152100.f*.5f);for(int c=0;c<3;c++){float q=mx(0,lum+(img[y][x][c]-lum)*1.22f)*s.eksp*win;q=q*(2.51f*q+.03f)/(q*(2.43f*q+.59f)+.14f);q=powf(cl(q,0,1),1/2.2f);q=q+(q*q*(3-2*q)-q)*.35f;q=q*255+(hf(x,y,c+500)+hf(x,y,c+900)-1)*1.1f;fputc((int)cl(q+.5f,0,255),f);}}fclose(f);return 0;}
