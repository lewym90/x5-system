import sys,re,os,base64,cv2,numpy as np,math
src=open('../komputer/komp.py').read().split('def strona')[0]
src=src.replace("styl-{k}-muzyka.png","n115-{k}-aplikacje.png"); import os; os.makedirs('/tmp/radio',exist_ok=True); exec(src)
E='/home/claude/x5-system/system/build/ekrany/'
b64=lambda f,t='png':f'data:image/{t};base64,'+base64.b64encode(open(f,'rb').read()).decode()
def jpg(im): return 'data:image/jpeg;base64,'+base64.b64encode(cv2.imencode('.jpg',im,[1,95])[1]).decode()
_i=0; JAS=False
CH='M13.2 38.5a9.7 9.7 0 0 1-.6-19.4 13.6 13.6 0 0 1 26-2.6 11.1 11.1 0 0 1-.9 22z'
def ik(n,s=44):
    r=_ik(n,s)
    if JAS: r=r.replace('stop-color="#A9BAD2"','stop-color="#8298B8"').replace('stop-color="#E3EBF6"','stop-color="#D3DEEE"').replace('#FFFDF2','#FFE9A8').replace('#C9D3EC','#E0A63C').replace('<g stroke="#fff"','<g stroke="#3E93E6"').replace('#C9D3E0','#7E8EA3').replace('#9DDCFF','#3E9BE0').replace('<circle cx="38" cy="13" r="1.5" fill="#fff"/><circle cx="42.5" cy="22" r="1" fill="#fff"/>','')
    return r
def _ik(n,s=44):
    """Własne ikony pogody: bryła chmury ze światłem, słońce, księżyc, krople, płatki, piorun, mgła, lód."""
    global _i; _i+=1; u=f'i{_i}'
    d=f'''<defs><linearGradient id="{u}c" x1="0" y1="0" x2=".25" y2="1"><stop offset="0" stop-color="#fff"/><stop offset=".55" stop-color="#E3EBF6"/><stop offset="1" stop-color="#A9BAD2"/></linearGradient>
    <linearGradient id="{u}d" x1="0" y1="0" x2=".25" y2="1"><stop offset="0" stop-color="#C6D0DE"/><stop offset="1" stop-color="#66758D"/></linearGradient>
    <radialGradient id="{u}s" cx=".38" cy=".34" r=".75"><stop offset="0" stop-color="#FFF3B0"/><stop offset=".5" stop-color="#FFC93C"/><stop offset="1" stop-color="#FF9A1F"/></radialGradient>
    <radialGradient id="{u}g"><stop offset=".45" stop-color="#FFC24A" stop-opacity=".55"/><stop offset="1" stop-color="#FFC24A" stop-opacity="0"/></radialGradient>
    <linearGradient id="{u}m" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFFDF2"/><stop offset="1" stop-color="#C9D3EC"/></linearGradient>
    <linearGradient id="{u}k" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#A5E0FF"/><stop offset="1" stop-color="#2F9BFF"/></linearGradient>
    <linearGradient id="{u}p" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFE98A"/><stop offset="1" stop-color="#FFA51F"/></linearGradient></defs>'''
    ch=lambda x=0,y=0,k=1,c='c':f'<path d="{CH}" transform="translate({x} {y}) scale({k})" fill="url(#{u}{c})"/>'
    sl=lambda x,y,r:f'<circle cx="{x}" cy="{y}" r="{r*1.75}" fill="url(#{u}g)"/><circle cx="{x}" cy="{y}" r="{r}" fill="url(#{u}s)"/>'
    pr=lambda x,y,r:''.join(f'<path d="M{x+math.cos(a)*(r+4):.1f} {y+math.sin(a)*(r+4):.1f}L{x+math.cos(a)*(r+8.2):.1f} {y+math.sin(a)*(r+8.2):.1f}" stroke="#FFC23C" stroke-width="2.8" stroke-linecap="round"/>' for a in [i*math.pi/4 for i in range(8)])
    ks=lambda x,y,k:f'<path transform="translate({x} {y}) scale({k})" d="M13 1.5A12 12 0 1 0 24.5 16.5 9.6 9.6 0 0 1 13 1.5z" fill="url(#{u}m)"/>'
    kr=lambda x,y,k=1:f'<path transform="translate({x} {y}) scale({k})" d="M0 0c2.1 3.2 3.2 5 3.2 6.7a3.2 3.2 0 0 1-6.4 0C-3.2 5-2.1 3.2 0 0z" fill="url(#{u}k)"/>'
    pl=lambda x,y,r=3.4:'<g stroke="#fff" stroke-width="1.5" stroke-linecap="round" style="filter:drop-shadow(0 0 1px #5b8fd0)">'+''.join(f'<path d="M{x-math.cos(a)*r:.1f} {y-math.sin(a)*r:.1f}L{x+math.cos(a)*r:.1f} {y+math.sin(a)*r:.1f}"/>' for a in (math.pi/2,math.pi/6,-math.pi/6))+'</g>'
    g={'slonce':sl(25,25,10.5)+pr(25,25,10.5),'noc':ks(10,10,1.18)+'<circle cx="38" cy="13" r="1.5" fill="#fff"/><circle cx="42.5" cy="22" r="1" fill="#fff"/>',
     'czesc':sl(31,17,9)+ch(0,5,.94),'czesc-noc':ks(23,3,.86)+ch(0,6,.92),'chmury':ch(13,-1,.74,'d')+ch(-1,6,.94),
     'deszcz':ch(1,-4,.96,'d')+kr(15,36,.95)+kr(25,38.5,.95)+kr(35,36,.95),'mzawka':ch(1,-4,.96)+kr(18,37,.8)+kr(31,37,.8),
     'snieg':ch(1,-4,.96)+pl(14.5,40)+pl(25,44)+pl(35.5,40),'burza':ch(1,-4,.96,'d')+f'<path d="M27 26l-9 12.4h6.4L21.6 48 32.4 34h-6.6L30 26z" fill="url(#{u}p)"/>'+kr(38,36,.8)+kr(12.5,36,.8),
     'mgla':ch(1,-6,.92)+'<g stroke="#C9D3E0" stroke-width="2.8" stroke-linecap="round"><path d="M10 36h26M16 41.5h25M12 47h18"/></g>',
     'lod':sl(31,15,8)+ch(0,1,.9)+'<g stroke="#9DDCFF" stroke-width="2.6" stroke-linecap="round"><path d="M9 40.5h9M23 40.5h18M14 46h20"/></g>'}[n]
    return f'<svg width="{s}" height="{s}" viewBox="0 0 50 50" style="filter:drop-shadow(0 2px 3px rgba(0,0,0,.28))">{d}{g}</svg>'
QS=lambda s:f'<svg width="{s}" height="{s}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><rect x="3.4" y="4" width="17.2" height="6.6" rx="3.3"/><circle cx="16.9" cy="7.3" r="1.2" fill="currentColor"/><rect x="3.4" y="13.4" width="17.2" height="6.6" rx="3.3"/><circle cx="7.1" cy="16.7" r="1.2" fill="currentColor"/></svg>'
def dom(s=26): return ic('dom',s) if os.path.exists(R+'src/main/res/drawable/ic_dom.xml') else ic('home',s)
import os
def krzywa(t,x0,dx,y0,h):
    lo,hi=min(t),max(t); r=max(hi-lo,4); P=[(x0+i*dx,y0+h-(v-lo)/r*h) for i,v in enumerate(t)]
    p=f'M{P[0][0]:.1f} {P[0][1]:.1f}'
    for i in range(len(P)-1):
        a,b,c,d=P[max(i-1,0)],P[i],P[i+1],P[min(i+2,len(P)-1)]; p+=f'C{b[0]+(c[0]-a[0])/6:.1f} {b[1]+(c[1]-a[1])/6:.1f} {c[0]-(d[0]-b[0])/6:.1f} {c[1]-(d[1]-b[1])/6:.1f} {c[0]:.1f} {c[1]:.1f}'
    return p,P
def kol(t): # barwa temperatury
    S=[(-12,(110,140,255)),(-2,(120,200,255)),(6,(130,225,190)),(14,(255,214,90)),(24,(255,150,50)),(33,(255,80,60))]
    for (a,A),(b,B) in zip(S,S[1:]):
        if t<=b: f=max(0,(t-a)/(b-a)); return 'rgb(%d,%d,%d)'%tuple(A[i]+(B[i]-A[i])*f for i in range(3))
    return 'rgb(255,80,60)'
def pogoda(k,sc,D,wid='godz'):
    global JAS; b,z=L[k][:2]; jas=JAS=k.endswith('jasny'); akc=L[k][8]; atlo=L[k][10]; na=L[k][9]
    lek={'inter':'inter400','jost4':'jost300','barlo':'barlow300','enc40':'enc200'}[z[:5]]
    im=cv2.imread(f'g-{sc}.png')
    # cień pod napisami: tylko tyle, ile trzeba do czytelności
    X,Y=np.meshgrid(np.arange(1280),np.arange(720)); cz=np.exp(-(((X-150)/430)**2+((Y-220)/190)**2)*1.1)*D.get('cien',.34)+np.clip(1-Y/110,0,1)*.30
    im=(im*(1-cz[...,None])).astype(np.uint8); roz=cv2.GaussianBlur(cv2.GaussianBlur(im,(0,0),22),(0,0),8)
    pt='#1D1F24' if jas else '#fff'; ps='rgba(25,28,36,.74)' if jas else 'rgba(255,255,255,.80)'; szk='rgba(250,248,246,.74)' if jas else 'rgba(14,18,28,.46)'; kra='rgba(255,255,255,.75)' if jas else 'rgba(255,255,255,.20)'
    r=L[k][11]
    css=f'''{FONTS}*{{box-sizing:border-box;margin:0}}body{{width:1280px;height:720px;background:url({jpg(im)});font-family:{z};color:#fff;position:relative;overflow:hidden}}.a{{position:absolute}}.g{{font-family:{b}}}svg{{display:block;flex:none}}
    .c{{text-shadow:0 2px 14px rgba(0,0,0,.45),0 0 2px rgba(0,0,0,.35)}}.sz{{position:absolute;overflow:hidden;border-radius:{r+4}px;box-shadow:0 14px 34px rgba(0,0,0,.28);color:{pt}}}.sz:before{{content:'';position:absolute;inset:0;background:url({jpg(roz)});background-position:var(--p);z-index:-2}}.sz:after{{content:'';position:absolute;inset:0;background:{szk};border:1px solid {kra};border-radius:inherit;z-index:-1}}.sz{{isolation:isolate}}
    .f{{display:flex;align-items:center}}.o{{width:42px;height:42px;border-radius:21px;background:rgba(10,14,24,.34);border:1px solid rgba(255,255,255,.26);display:flex;align-items:center;justify-content:center}}.ps{{color:{ps}}}'''
    h=f'<div class="a o" style="left:24px;top:14px;width:60px;height:60px;border-radius:30px">{dom(28)}</div>'
    h+=f'<div class="a c g f" style="left:106px;top:14px;height:60px;font-size:31px">Pogoda</div>'
    h+=f'<div class="a f" style="right:24px;top:14px;height:60px;gap:10px"><span class=o>{QS(22)}</span><span class=o>{ic("stos",22)}</span><span class=o>{ic("teczka",22)}</span><span class="c g" style="font-size:40px;margin-left:8px">{D["g"]}</span></div>'
    h+=f'<div class="a c f" style="left:44px;top:92px;gap:9px;font-size:25px">{ic("pin",25)}{D["m"]}</div>'
    h+=f'<div class="a c" style="left:36px;top:104px;font-family:{lek};font-size:176px;line-height:1.12;letter-spacing:-6px">{D["t"]}°</div>'
    h+=f'<div class="a c g" style="left:44px;top:292px;font-size:36px">{D["o"]}</div><div class="a c" style="left:44px;top:340px;font-size:23px">{D["s"]}</div>'
    if D.get('u'): h+=f'<div class="a f g" style="left:36px;top:392px;height:56px;padding:0 22px 0 16px;border-radius:28px;background:linear-gradient(#FFC35A,#F0962A);color:#2B1500;font-size:22px;gap:12px;box-shadow:0 8px 22px rgba(0,0,0,.35)"><svg width=28 height=28 viewBox="0 0 24 24" fill=none stroke=currentColor stroke-width=2 stroke-linecap=round stroke-linejoin=round><path d="M12 3.6 21.4 20H2.6zM12 10v4.6M12 17.3v.1"/></svg>{D["u"]}</div>'
    if D.get('cel'):
        n,gg,ic_,tt,oo=D['cel']; h+=f'<div class="sz f" style="--p:-880px -376px;right:24px;top:376px;white-space:nowrap;height:78px;padding:0 18px;gap:14px;border-radius:{min(r+4,30)}px">{ik(ic_,52)}<div><div class=ps style="font-size:18px">U celu o {gg}</div><div class=g style="font-size:23px;margin-top:1px">{n}, {oo}</div></div><div class=g style="margin-left:18px;font-size:34px">{tt}°</div></div>'
    h+='<div class=sz style="--p:-24px -470px;left:24px;top:470px;width:1232px;height:230px">'
    seg=lambda n,on,x:f'<div class="a f g" style="left:{x}px;top:14px;height:46px;width:150px;justify-content:center;border-radius:23px;font-size:20px;'+(f'background:{atlo};color:{na}' if on else f'color:{ps}')+f'">{n}</div>'
    h+=seg('24 godziny',wid=='godz',16)+seg('7 dni',wid!='godz',172)
    h+=f'<div class="a ps f" style="right:26px;top:14px;height:46px;font-size:20px;gap:10px">{D["w"]}</div>'
    if wid=='godz':
        dx=99; x0=71; t=D['gt']; p,P=krzywa(t,x0,dx,142,26); 
        h+=f'<svg class=a style="left:0;top:0" width=1232 height=230><defs><linearGradient id=kt gradientUnits=userSpaceOnUse x1={x0} x2={x0+11*dx}>'+''.join(f'<stop offset="{i/11:.3f}" stop-color="{kol(v)}"/>' for i,v in enumerate(t))+f'</linearGradient></defs><path d="{p}" fill=none stroke="url(#kt)" stroke-width=5 stroke-linecap=round style="filter:drop-shadow(0 2px 3px rgba(0,0,0,.35))"/><circle cx={P[0][0]} cy={P[0][1]:.1f} r=8 fill="#fff" stroke="{kol(t[0])}" stroke-width=4 /></svg>'
        for i,v in enumerate(t):
            x=x0+i*dx-49; g=D['h0']+i*2; h+=f'<div class="a ps" style="left:{x}px;top:66px;width:98px;text-align:center;font-size:18px">{"teraz" if i==0 else f"{g%24}:00"}</div><div class=a style="left:{x+30}px;top:88px">{ik(D["gi"][i],40)}</div>'
            h+=f'<div class="a g" style="left:{x}px;top:174px;width:98px;text-align:center;font-size:23px">{str(v).replace("-","−")}°</div>'
            o=D['go'][i]; h+=f'<div class="a" style="left:{x}px;top:201px;width:98px;text-align:center;font-size:17px;color:{("#0B63B8" if jas else "#9BD8FF") if o>=20 else ps};opacity:{1 if o>=20 else .75}">{o}%</div>'
    else:
        lo=min(a for _,_,a,_,_ in D['d']); hi=max(a for *_,a,_ in D['d'])
        for i,(n,ii,a,bb,o) in enumerate(D['d']):
            x=16+i*171.5; h+=f'<div class=a style="left:{x}px;top:66px;width:171px;height:152px;{"border-left:1px solid "+kra if i else ""}"><div class=g style="position:absolute;left:20px;top:2px;font-size:21px">{n}</div><div class=a style="left:14px;top:30px">{ik(ii,64)}</div><div class="a g" style="right:20px;top:36px;font-size:32px">{str(bb).replace("-","−")}°</div><div class="a ps" style="right:21px;top:74px;font-size:21px">{str(a).replace("-","−")}°</div>'
            w=131; q=w/(hi-lo); h+=f'<div class=a style="left:20px;top:110px;width:{w}px;height:7px;border-radius:4px;background:{"rgba(0,0,0,.12)" if jas else "rgba(255,255,255,.18)"}"></div><div class=a style="left:{20+(a-lo)*q:.0f}px;top:110px;width:{max(10,(bb-a)*q):.0f}px;height:7px;border-radius:4px;background:linear-gradient(90deg,{kol(a)},{kol(bb)})"></div><div class="a" style="left:20px;top:125px;font-size:18px;color:{("#0B63B8" if jas else "#9BD8FF") if o>=20 else ps}">opady {o}%</div></div>'
    return f'<style>{css}</style>{h}</div>'
W=lambda w,k,wil,a,z:f'Wiatr {w} km/h {k}, wilgotność {wil}%, wschód {a}, zachód {z}'
G=lambda *a:list(a)
D7=[('Dziś','lod',-3,2,10),('Śr','chmury',-1,4,20),('Czw','deszcz',2,6,80),('Pt','snieg',-2,1,70),('Sob','czesc',-6,-1,10),('Nd','slonce',-8,-2,0),('Pn','mgla',-4,1,10)]
DA={
'slisko':dict(g='7:52',m='Lublin',t='−3',o='Mróz i słońce',s='Odczuwalna −7°, dziś od −3° do 2°',u='Do 10:00 ślisko na drodze',cel=('Kraków','11:40','snieg','−1','śnieg'),w=W(9,'ze wschodu',88,'7:36','15:25'),h0=8,gt=G(-3,-1,1,2,1,-1,-2,-2,-3,-3,-4,-3),gi=G('lod','slonce','slonce','czesc','czesc','czesc-noc','noc','noc','noc','czesc-noc','chmury','chmury'),go=G(0,0,0,0,5,5,0,0,5,10,15,20),d=D7,cien=.40),
'deszcz':dict(g='13:20',m='Lublin',t='6',o='Deszcz',s='Odczuwalna 2°, przestanie padać około 17:00',cel=('Warszawa','15:35','chmury','5','pochmurno'),w=W(22,'z zachodu',94,'7:36','15:25'),h0=13,gt=G(6,6,5,5,4,4,3,3,3,2,3,4),gi=G('deszcz','deszcz','mzawka','chmury','chmury','czesc-noc','czesc-noc','noc','mgla','mgla','chmury','czesc'),go=G(95,90,60,25,15,5,5,0,0,5,10,5)),
'burza':dict(g='17:46',m='Kazimierz Dolny',t='24',o='Burza',s='Odczuwalna 26°, burza potrwa do około 19:00',u='Porywy wiatru do 75 km/h',cien=.28,w=W(38,'z południa',81,'4:28','20:43'),h0=18,gt=G(24,21,19,18,17,16,16,18,21,23,25,26),gi=G('burza','burza','deszcz','czesc-noc','noc','noc','noc','slonce','slonce','czesc','czesc','czesc'),go=G(95,80,45,10,0,0,0,0,0,5,10,10)),
'snieg':dict(g='10:15',m='Zakopane',t='−4',o='Śnieg',s='Odczuwalna −9°, do wieczora spadnie 12 cm',u='Śnieg na drodze',cien=.42,w=W(14,'z północy',91,'7:38','15:42'),h0=10,gt=G(-4,-3,-3,-4,-5,-6,-7,-8,-8,-9,-8,-6),gi=G('snieg','snieg','snieg','snieg','snieg','chmury','czesc-noc','noc','noc','noc','czesc','slonce'),go=G(95,95,90,85,60,20,10,0,0,0,0,5)),
'czysta-noc':dict(g='22:10',m='Lublin',t='−1',o='Bezchmurna noc',s='Odczuwalna −4°, nad ranem −5°',u='Od 2:00 może być ślisko',cien=.1,w=W(7,'z północy',84,'7:36','15:25'),h0=22,gt=G(-1,-2,-3,-4,-5,-3,0,2,3,2,0,-1),gi=G('noc','noc','noc','czesc-noc','noc','slonce','slonce','slonce','czesc','czesc','czesc-noc','chmury'),go=G(0,0,0,5,5,0,0,0,5,5,10,15)),
'slonce-dzien':dict(g='12:05',m='Lublin',t='21',o='Słonecznie',s='Odczuwalna 22°, bez opadów do wieczora',cel=('Zamość','13:25','czesc','19','trochę chmur'),w=W(11,'z południa',52,'5:12','19:58'),h0=12,gt=G(21,23,23,21,17,14,12,10,9,12,17,20),gi=G('slonce','slonce','slonce','czesc','czesc-noc','noc','noc','noc','slonce','slonce','slonce','czesc'),go=G(0,0,0,5,5,0,0,0,0,0,0,5),d=[('Dziś','slonce',9,23,0),('Śr','slonce',11,25,0),('Czw','czesc',13,26,10),('Pt','burza',15,24,85),('Sob','deszcz',12,17,70),('Nd','chmury',9,16,20),('Pn','czesc',8,19,5)]),
'slonce-wieczor':dict(g='20:31',m='Nałęczów',t='18',o='Pogodny wieczór',s='Odczuwalna 18°, w nocy 9°',cien=.36,w=W(6,'z zachodu',61,'4:28','20:43'),h0=20,gt=G(18,15,12,11,9,12,16,20,23,24,24,22),gi=G('czesc','noc','noc','noc','noc','slonce','slonce','slonce','slonce','czesc','czesc','slonce'),go=G(0,0,0,0,0,0,0,0,0,5,5,5)),
'mgla':dict(g='8:40',m='Puławy',t='3',o='Mgła',s='Odczuwalna 1°, mgła zniknie około 11:00',u='Widoczność około 150 m',cien=.46,w=W(3,'zmienny',99,'7:36','15:25'),h0=8,gt=G(3,4,6,7,7,5,4,3,2,2,1,2),gi=G('mgla','mgla','czesc','slonce','czesc','czesc-noc','noc','noc','noc','mgla','mgla','mgla'),go=G(0,0,0,0,5,5,5,0,0,0,0,0)),
'chmury-dzien':dict(g='14:12',m='Lublin',t='15',o='Trochę chmur',s='Odczuwalna 14°, bez opadów',cien=.36,w=W(16,'z zachodu',63,'6:20','18:40'),h0=14,gt=G(15,15,13,11,9,8,7,6,7,10,13,15),gi=G('czesc','czesc','czesc','czesc-noc','noc','noc','noc','noc','slonce','slonce','czesc','czesc'),go=G(5,5,5,0,0,0,0,0,0,0,5,10)),
'pochmurno':dict(g='11:30',m='Lublin',t='7',o='Pochmurno',s='Odczuwalna 4°, deszcz od około 15:00',cien=.36,w=W(18,'z zachodu',79,'7:36','15:25'),h0=11,gt=G(7,7,6,6,5,5,4,4,4,3,4,5),gi=G('chmury','chmury','deszcz','deszcz','mzawka','chmury','chmury','chmury','czesc-noc','czesc-noc','chmury','chmury'),go=G(10,20,75,80,55,30,20,15,10,10,15,20)),
}
DA['chmury-noc']=dict(DA['czysta-noc'],t='4',o='Trochę chmur',s='Odczuwalna 1°, nad ranem 0°',u=None,gt=G(4,3,2,1,0,2,4,6,7,6,4,3)); DA['deszcz-noc']=dict(DA['deszcz'],g='21:05',s='Odczuwalna 2°, przestanie padać około 1:00',cel=None,h0=21,cien=.2,gi=G('deszcz','deszcz','mzawka','chmury','chmury','chmury','czesc','czesc','czesc','chmury','czesc-noc','noc')); DA['snieg-noc']=dict(DA['snieg'],g='18:20',s='Odczuwalna −9°, w nocy spadnie 12 cm',cien=.15,h0=18,gi=G('snieg','snieg','snieg','snieg','snieg','chmury','chmury','czesc','slonce','slonce','czesc','czesc-noc'))
def apki(k,str_):
    global JAS; JAS=False; b,z,karta,ramka,kaf,txt,sub,dim,akc,naakc,atlo,r,cien=L[k]
    css=f'{FONTS}*{{box-sizing:border-box;margin:0}}body{{width:1280px;height:720px;background:url({b64(tlo(k))});font-family:{z};color:{txt};position:relative;overflow:hidden}}.a{{position:absolute}}.g{{font-family:{b}}}svg{{display:block;flex:none}}.t{{position:absolute;width:165px;height:216px;background:{karta};border:1px solid {ramka};border-radius:{r}px;box-shadow:{cien};overflow:hidden}}'
    h=f'<div class="a g" style="left:106px;top:0;height:88px;display:flex;align-items:center;font-size:31px">Aplikacje</div>'
    # trzecia ikonka przy zegarze
    kaf2='linear-gradient(#3a3531,#2b2724)' if 'ciemny' in k else 'linear-gradient(#fff,#F1EEEA)'
    h+=f'<div class=a style="left:988px;top:23px;width:42px;height:42px;border-radius:21px;background:{kaf2};box-shadow:0 3px 8px rgba(0,0,0,{.4 if "ciemny" in k else .14});display:flex;align-items:center;justify-content:center">{QS(22)}</div>'
    if str_==1: A=[('pin','W pobliżu','Orlen, 1,2 km'),('predkosc','Komputer','zasięg 540 km'),('#pog','Pogoda','6°, deszcz'),('teczka','Kilometrówka','grudzień: 312 km'),('sliders','Ustawienia','X5 System')]
    else: A=[('carplay','Apple CarPlay','iPhone na ekranie'),('maps','Mapy Google','nawigacja Google'),('nav','OsmAnd','bez internetu'),('offline','HERE WeGo','bez internetu'),('spot','Spotify','muzyka w sieci'),('yt','YouTube','filmy i muzyka'),('web','Chrome','przeglądarka'),('dsp','AI DSP','efekty dźwięku'),('cam','Kamera cofania','podgląd z tyłu'),('gear','Ustawienia radia','producenta'),('back','Ekran fabryczny','menu producenta')]
    for i,(ii,n,s) in enumerate(A):
        x=20+(i%7)*179; y=94+(i//7)*230
        if ii=='#pog':
            im=cv2.resize(cv2.imread('g-deszcz.png')[60:560,250:615],(330,452),interpolation=cv2.INTER_AREA)
            h+=f'<div class=t style="left:{x}px;top:{y}px;color:#fff;background:linear-gradient(transparent 40%,rgba(10,16,28,.62)),url({jpg(im)}) 0 0/100% 100%"><div class=a style="left:12px;top:14px">{ik("deszcz",70)}</div>'
        else: h+=f'<div class=t style="left:{x}px;top:{y}px"><div class=a style="left:16px;top:20px;width:64px;height:64px;border-radius:16px;background:{kaf};border:1px solid {ramka};color:{akc};display:flex;align-items:center;justify-content:center">{ic(ii,32)}</div>'
        h+=f'<div class=a style="left:16px;right:8px;bottom:18px"><div class=g style="font-size:20px;line-height:1.15">{n}</div><div style="font-size:16.5px;margin-top:4px;color:{"rgba(255,255,255,.88)" if ii=="#pog" else sub}">{s}</div></div></div>'
    for i in (0,1): on=i+1==str_; h+=f'<div class=a style="left:{608+i*36 if str_==2 or i==0 else 608+i*50}px;top:566px;width:{40 if on else 12}px;height:10px;border-radius:6px;background:{akc if on else dim}"></div>' if False else ''
    kr=''.join(f'<i style="width:{34 if i+1==str_ else 10}px;height:10px;border-radius:5px;background:{akc if i+1==str_ else dim};opacity:{1 if i+1==str_ else .6}"></i>' for i in (0,1))
    h+=f'<div class=a style="left:0;right:0;top:556px;display:flex;justify-content:center;gap:10px">{kr}</div>'
    return f'<style>{css}</style>{h}'
def b64_(im): return 'data:image/png;base64,'+base64.b64encode(cv2.imencode('.png',im)[1]).decode()
def szybkie(k):
    b,z,karta,ramka,kaf,txt,sub,dim,akc,naakc,atlo,r,cien=L[k]; jas='jasny' in k
    im=cv2.imread(E+f'n111-{k}-start.png'); 
    # data bez roku: ikonki 56 px w lewo, trzecia ikonka obok
    im[2:72,307:374]=im[2:72,369:370]
    im=(im*(.42 if not jas else .60)).astype(np.uint8)
    css=f'{FONTS}*{{box-sizing:border-box;margin:0}}body{{width:1280px;height:720px;background:url({jpg(im)});font-family:{z};color:{txt};position:relative;overflow:hidden}}.a{{position:absolute}}.g{{font-family:{b}}}.f{{display:flex;align-items:center}}svg{{display:block;flex:none}}.p{{background:{karta};border:1px solid {ramka};border-radius:{r+6}px;box-shadow:0 24px 60px rgba(0,0,0,.6)}}.kf{{background:{kaf};border:1px solid {ramka};border-radius:{min(r,18)}px;box-shadow:0 4px 10px rgba(0,0,0,.18)}}.gl{{background:{atlo};color:{naakc}}}'
    h=f'<div class="a gl f" style="left:326px;top:22px;width:42px;height:42px;border-radius:21px;justify-content:center">{QS(24)}</div>'
    h+='<div class="a p" style="left:228px;top:84px;width:824px;height:480px">'
    sl='<svg width=34 height=34 viewBox="0 0 24 24" fill=none stroke=currentColor stroke-width=1.7 stroke-linecap=round><circle cx=12 cy=12 r=4.2 /><path d="M12 2.6v2.2M12 19.2v2.2M2.6 12h2.2M19.2 12h2.2M5.4 5.4l1.5 1.5M17.1 17.1l1.5 1.5M5.4 18.6l1.5-1.5M17.1 6.9l1.5-1.5"/></svg>'
    kz='<svg width=30 height=30 viewBox="0 0 24 24" fill=none stroke=currentColor stroke-width=1.7 stroke-linejoin=round><path d="M20 14.2A8.4 8.4 0 0 1 9.8 4 8.4 8.4 0 1 0 20 14.2z"/></svg>'
    h+=f'<div class="a g" style="left:32px;top:24px;font-size:24px">Jasność ekranu</div><div class="a g" style="right:32px;top:24px;font-size:24px;color:{akc}">70%</div>'
    h+=f'<div class="a kf" style="left:32px;top:66px;width:760px;height:76px;overflow:hidden;border-radius:{min(r+2,24)}px"><div class="a gl" style="left:0;top:0;width:532px;height:76px"></div><div class=a style="left:24px;top:21px;color:{naakc}">{sl}</div><div class=a style="left:518px;top:18px;width:6px;height:40px;border-radius:3px;background:#fff;opacity:.9"></div></div>'
    h+=f'<div class="a g" style="left:32px;top:168px;font-size:24px">Wygląd</div>'
    for i,(ii,n) in enumerate([(sl,'Jasny'),(kz,'Ciemny'),('','Automatyczny')]):
        on=i==(0 if jas else 1); h+=f'<div class="a f g {"gl" if on else "kf"}" style="left:{32+i*258}px;top:208px;width:244px;height:72px;border-radius:{min(r,18)}px;justify-content:center;gap:12px;font-size:22px">{ii}{n}</div>'
    bt='<svg width=32 height=32 viewBox="0 0 24 24" fill=none stroke=currentColor stroke-width=1.8 stroke-linecap=round stroke-linejoin=round><path d="M6.5 7.5 17.5 16.5 12 21V3l5.5 4.5-11 9"/></svg>'; wf='<svg width=32 height=32 viewBox="0 0 24 24" fill=none stroke=currentColor stroke-width=1.8 stroke-linecap=round><path d="M2.8 9.2a13.4 13.4 0 0 1 18.4 0M6 12.8a8.8 8.8 0 0 1 12 0M9.2 16.2a4.2 4.2 0 0 1 5.6 0M12 19.4v.1"/></svg>'
    ek='<svg width=32 height=32 viewBox="0 0 24 24" fill=none stroke=currentColor stroke-width=1.8 stroke-linecap=round stroke-linejoin=round><rect x=3 y=4.5 width=18 height=12.5 rx=2 /><path d="M8.5 20.5h7M4 20 20 3"/></svg>'
    for i,(ii,n,s,on) in enumerate([(ek,'Wygaś ekran','dotknij, by wrócić',0),(bt,'Bluetooth','iPhone połączony',1),(wf,'Wi-Fi','ustawienia radia',0),(ic('sliders',32),'Ustawienia','wszystkie',0)]):
        h+=f'<div class="a {"gl" if on else "kf"}" style="left:{32+i*193}px;top:308px;width:181px;height:142px;border-radius:{min(r,18)}px"><div class=a style="left:18px;top:16px;color:{naakc if on else akc}">{ii}</div><div class=a style="left:18px;bottom:15px"><div class=g style="font-size:21px">{n}</div><div style="font-size:17px;margin-top:3px;color:{"rgba(255,255,255,.9)" if on else sub}">{s}</div></div></div>'
    return f'<style>{css}</style>{h}</div>'
if __name__=='__main__':
    import glob; Z=[]
    for n,k,w in [('slisko','ceramika-ciemny','godz'),('deszcz','ceramika-ciemny','godz'),('burza','ceramika-ciemny','godz'),('snieg','ceramika-jasny','godz'),('czysta-noc','ceramika-ciemny','godz'),('slonce-dzien','ceramika-jasny','dni'),('slisko','ceramika-ciemny','dni'),('slonce-wieczor','ceramika-ciemny','godz'),('mgla','ceramika-jasny','godz'),('chmury-dzien','ceramika-jasny','godz'),('pochmurno','ceramika-ciemny','godz'),('chmury-noc','ceramika-ciemny','godz'),('deszcz-noc','ceramika-ciemny','godz'),('snieg-noc','ceramika-ciemny','godz')]: Z.append((f'P-{n}-{w}',lambda n=n,k=k,w=w:pogoda(k,n,DA[n],w)))
    for k in ('ceramika-ciemny','ceramika-jasny'):
        Z+=[(f'A1-{k}',lambda k=k:apki(k,1)),(f'A2-{k}',lambda k=k:apki(k,2)),(f'S-{k}',lambda k=k:szybkie(k))]
    with sync_playwright() as p:
        br=p.chromium.launch(executable_path=glob.glob('/opt/pw-browsers/chromium-*/chrome-linux*/chrome')[0]); pg=br.new_page(viewport=dict(width=1280,height=720))
        for n,f in Z:
            if len(sys.argv)>1 and not any(n.startswith(a) for a in sys.argv[1:]): continue
            pg.set_content(f()); pg.evaluate('document.fonts.ready'); pg.wait_for_timeout(120); pg.screenshot(path=f'gotowe/{n}.png')
