import cv2,numpy as np,os,glob,io
from PIL import Image
A='/home/claude/x5-system/system/src/main/assets/niebo/'; D='/home/claude/x5-system/system/src/main/res/drawable-nodpi/'
os.makedirs(A,exist_ok=True); os.makedirs(D,exist_ok=True)
C={'slonce-dzien':.34,'slonce-wieczor':.36,'czysta-noc':.10,'chmury-dzien':.36,'chmury-noc':.26,'pochmurno':.36,'pochmurno-noc':.18,'mgla':.46,'mgla-noc':.16,'deszcz':.34,'deszcz-noc':.20,'burza0':.16,'burza':.28,'burza2':.28,'snieg':.42,'snieg-noc':.15,'slisko':.40}
X,Y=np.meshgrid(np.arange(1280),np.arange(720)); t=0
for n,c in C.items():
    im=cv2.imread(f'sc-{n}.png').astype(np.float32)
    if n[:4] in('desz','burz'): im=cv2.GaussianBlur(im,(0,0),1.7)
    cz=np.exp(-(((X-150)/430)**2+((Y-220)/190)**2)*1.1)*c+np.clip(1-Y/110,0,1)*.30
    im=im*(1-cz[...,None])+np.random.default_rng(1).uniform(-.5,.5,im.shape)
    Image.fromarray(np.clip(im,0,255).astype(np.uint8)[...,::-1]).save(A+n+'.webp',quality=90,method=6); t+=os.path.getsize(A+n+'.webp')
# szron – osobna, przezroczysta warstwa na każdą pogodę poniżej zera
src=open('ruch.py').read(); ns={'cv2':cv2,'np':np}; exec(src[:src.index("for n in sys.argv")],ns)
b=ns['szron'](np.zeros((720,1280,3),np.uint8)); w=ns['szron'](np.full((720,1280,3),255,np.uint8))
al=np.clip(1-(w-b).mean(axis=2)/255,0,1); kol=np.clip(b/np.maximum(al[...,None],.02),0,255)
al[al<.012]=0; kol[al==0]=(250,240,230)
Image.fromarray(np.dstack([kol[...,::-1],al*255]).astype(np.uint8),'RGBA').save(A+'szron.webp',quality=82,method=6); t+=os.path.getsize(A+'szron.webp')
print('sceny',t//1024,'kB')
import ekrany as E
from playwright.sync_api import sync_playwright
t=0
with sync_playwright() as p:
    pg=p.chromium.launch(executable_path=glob.glob('/opt/pw-browsers/chromium-*/chrome-linux*/chrome')[0]).new_page(viewport=dict(width=160,height=160))
    for j in (False,True):
        E.JAS=j
        for n in 'slonce noc czesc czesc-noc chmury deszcz mzawka snieg burza mgla lod'.split():
            pg.set_content(f'<body style="margin:0;background:transparent"><div style="padding:8px">{E.ik(n,144)}</div>'); f=pg.screenshot(omit_background=True)
            o=D+'pi_'+n.replace('-','_')+('_j' if j else '')+'.webp'; Image.open(io.BytesIO(f)).save(o,quality=92,method=6); t+=os.path.getsize(o)
print('ikony',t//1024,'kB')
