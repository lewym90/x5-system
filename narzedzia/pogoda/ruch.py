# Warstwy, które na radiu się ruszają – tu pokazane w jednej chwili: krople na szybie, smugi deszczu, płatki, szron, mgła.
import cv2,numpy as np,sys
W,H=1280,720
def smugi(im,n,dl,al,seed=1,kat=.16):
    r=np.random.default_rng(seed); m=np.zeros((H,W),np.float32)
    for war,(gr,k) in enumerate([(1,.5),(1,.8),(2,1.0)]):
        l=np.zeros((H,W),np.uint8)
        for _ in range(int(n*(1.4-.5*war))):
            x,y=r.uniform(-60,W+60),r.uniform(-80,H); d=dl*(.5+.45*war)*r.uniform(.7,1.3)
            cv2.line(l,(int(x*16),int(y*16)),(int((x-d*kat)*16),int((y+d)*16)),int(255*k*r.uniform(.35,1)),gr,cv2.LINE_AA,4)
        m=np.maximum(m,cv2.GaussianBlur(l,(0,0),.7+.5*war).astype(np.float32)/255)
    t=np.array([1.0,.97,.93],np.float32)*235
    return im*(1-m[...,None]*al)+t*m[...,None]*al
def krople(im,n,seed=3,roz=1.):
    r=np.random.default_rng(seed); ost=im; tlo=cv2.GaussianBlur(im,(0,0),2.2)
    h=np.zeros((H,W),np.float32); mx=np.tile(np.arange(W,dtype=np.float32),(H,1)); my=np.tile(np.arange(H,dtype=np.float32)[:,None],(1,W)); ma=np.zeros((H,W),np.float32); bl=np.zeros((H,W),np.float32); ci=np.zeros((H,W),np.float32)
    lista=[(r.uniform(0,W),r.uniform(0,H),min(23,2.2+r.pareto(2.1)*3.4)*roz) for _ in range(n)]
    # ścieżki po kroplach, które spłynęły
    for _ in range(int(9*roz)):
        x,y,k=r.uniform(20,W-20),r.uniform(120,H*.8),r.uniform(9,15)*roz; lista.append((x,y,k)); yy=y-k*1.6
        while yy>y-r.uniform(90,260): lista.append((x+r.normal(0,1.6),yy,max(1.2,r.uniform(.12,.36)*k))); yy-=r.uniform(5,17)
    lista.sort(key=lambda q:q[2])
    for x,y,k in lista:
        a=int(k*1.7+3); x0,x1,y0,y1=max(0,int(x)-a),min(W,int(x)+a),max(0,int(y)-a),min(H,int(y)+a)
        if x1<=x0 or y1<=y0: continue
        X,Y=np.meshgrid(np.arange(x0,x1),np.arange(y0,y1)); u=(X-x)/k; w=(Y-y)/(k*1.16)
        fi=np.arctan2(w,u); q=np.sqrt(u*u+w*w)/(1+.07*np.sin(3*fi+x)+.05*np.sin(5*fi+y)); q=np.where(w<0,q*(1-.10*w),q)
        s=np.clip((1.02-q)*k*.8,0,1).astype(np.float32); c=s>0
        g=np.clip(q,0,1); sf=np.sqrt(np.clip(1-g*g,0,1)); ug=k*6.5+34
        sx,sy=x-u*ug*(.35+.65*g),y-w*ug*(.35+.65*g)
        sl=(slice(y0,y1),slice(x0,x1)); f=np.maximum(ma[sl]*(1-s),0)
        mx[sl]=np.where(c,sx,mx[sl]); my[sl]=np.where(c,np.clip(sy,2,H*.92),my[sl]); ma[sl]=np.maximum(ma[sl],s)
        kr=np.clip((g-.72)/.28,0,1)**2*(.35+.65*np.clip(-w+.15,0,1)); ci[sl]=np.where(c,kr*.62*s,ci[sl])
        b=np.exp(-(((u+.36)/.20)**2+((w+.44)/.15)**2))*1.0+np.exp(-((g-.80)/.10)**2)*np.clip(w-.1,0,1)*.42; bl[sl]=np.where(c,b*s*(1 if k>3.2 else .5),bl[sl])
    k=cv2.remap(ost.astype(np.float32),mx,my,cv2.INTER_LINEAR,borderMode=cv2.BORDER_REFLECT)
    cien=cv2.GaussianBlur(ma,(0,0),2.4); cien=np.roll(cien,2,0)*(1-ma)*.28
    o=tlo.astype(np.float32)*(1-cien[...,None]); o=o*(1-ma[...,None])+(k*1.12+4)*(1-ci[...,None])*ma[...,None]
    return o+bl[...,None]*np.array([255,250,244],np.float32)*.62
def platki(im,n,jas,seed=5):
    r=np.random.default_rng(seed); o=im.astype(np.float32)
    for sig,ile,rr,al in [(.7,n*5,(.8,1.7),.75),(1.5,n*2,(1.8,3.4),.8),(4.5,n//3,(6,11),.55),(9,n//12,(14,26),.36)]:
        l=np.zeros((H,W),np.uint8)
        for _ in range(ile):
            x,y,k=r.uniform(0,W),r.uniform(0,H),r.uniform(*rr); cv2.circle(l,(int(x*16),int(y*16)),int(k*16),int(255*r.uniform(.45,1)),-1,cv2.LINE_AA,4)
        m=cv2.GaussianBlur(l,(0,0),sig).astype(np.float32)[...,None]/255*al; o=o*(1-m)+np.array(jas,np.float32)*m
    return o
def szron(im,seed=2):
    # paprocie lodu od krawędzi: wygięta łodyga, gęste cienkie igły; rysowane 2x większe
    r=np.random.default_rng(seed); Q=2; l=np.zeros((H*Q,W*Q),np.uint8)
    def li(p,q,j,g): cv2.line(l,(int(p[0]*Q*8),int(p[1]*Q*8)),(int(q[0]*Q*8),int(q[1]*Q*8)),int(j),g,cv2.LINE_AA,3)
    def pap(x,y,k,d,j,g):
        n=max(3,int(d/3.2)); kr=r.normal(0,.9)/n; p=(x,y)
        for i in range(n):
            t=i/n; k+=kr; q=(p[0]+np.cos(k)*d/n,p[1]+np.sin(k)*d/n); li(p,q,j*(1-.5*t),2 if g==0 and t<.6 else 1); p=q
            w=d*(.40 if g==0 else .34)*np.sin(np.pi*min(1,.18+t*.86))*r.uniform(.6,1.1)
            if w<2.5: continue
            for s in (-1,1):
                if g<2 and w>9: pap(p[0],p[1],k+s*.95,w,j*.72,g+1)
                else: li(p,(p[0]+np.cos(k+s*.95)*w,p[1]+np.sin(k+s*.95)*w),j*.6,1)
    for _ in range(150):
        b=r.integers(0,4); t=r.uniform(0,1); nar=abs(t-.5)*2
        x,y,k={0:(t*W,-4,1.57),1:(t*W,H+4,-1.57),2:(-4,t*H,0),3:(W+4,t*H,3.14)}[int(b)]
        pap(x,y,k+r.normal(0,.6),(16+125*nar**3)*r.uniform(.45,1.1),215,0)
    m=cv2.resize(l,(W,H),interpolation=cv2.INTER_AREA).astype(np.float32)/255
    X,Y=np.meshgrid(np.linspace(-1,1,W),np.linspace(-1,1,H)); e=np.clip(np.abs(X)**9*.55+np.abs(Y)**9*.5+np.abs(X*Y)**3*1.1,0,1).astype(np.float32)
    sz=r.uniform(0,1,(H,W)).astype(np.float32); sz=cv2.GaussianBlur(sz,(0,0),.8); sz=(sz-sz.min())/np.ptp(sz)
    mat=np.clip(e*(.55+.35*sz)+cv2.GaussianBlur(m,(0,0),6)*.55,0,.75)[...,None]
    o=cv2.GaussianBlur(im,(0,0),6).astype(np.float32)*mat+im.astype(np.float32)*(1-mat); o=o*(1-mat*.55)+np.array([250,236,222],np.float32)*mat*.55
    m=np.clip(m*1.15,0,1)[...,None]; return o*(1-m*.8)+np.array([255,250,244],np.float32)*m*.8
def pasma(im,seed=4):
    r=np.random.default_rng(seed); n=cv2.resize(r.uniform(0,1,(7,9)).astype(np.float32),(W,H),interpolation=cv2.INTER_CUBIC); n2=cv2.resize(r.uniform(0,1,(22,16)).astype(np.float32),(W,H),interpolation=cv2.INTER_CUBIC)
    y=np.linspace(0,1,H)[:,None]; m=(np.exp(-((y-.55)/.09)**2)*.75+np.exp(-((y-.72)/.16)**2)*.4)*np.clip(n*.8+n2*.45,0,1); m=m[...,None].astype(np.float32); return im*(1-m)+np.array([206,204,200],np.float32)*m*1.0
R={'deszcz':lambda a:krople(smugi(a,330,46,.34),330),'deszcz-noc':lambda a:krople(smugi(a,300,46,.22),330,7),'burza':lambda a:krople(smugi(a,520,64,.34,2,.3),260,9),'snieg':lambda a:platki(a,170,(255,253,250)),'snieg-noc':lambda a:platki(a,170,(246,232,222),8),'slisko':szron,'mgla':pasma}
for n in sys.argv[1:] or ['slonce-dzien','slonce-wieczor','czysta-noc','chmury-dzien','chmury-noc','pochmurno']+list(R):
    a=cv2.imread(f'sc-{n}.png'); b=R[n](a.astype(np.float32) if n!='slisko' else a) if n in R else a; cv2.imwrite(f'g-{n}.png',np.clip(b,0,255).astype(np.uint8))
