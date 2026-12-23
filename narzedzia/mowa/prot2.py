from prot import *
import unicodedata,math,collections
from functools import lru_cache
def bo(s): return re.sub('[^a-z0-9 ]',' ',''.join(c for c in unicodedata.normalize('NFD',s.lower().replace('ł','l')) if not unicodedata.combining(c))).strip()
R=wczytaj(); LICZ=set(bo(' '.join(L1+L0+LD+LS)).split())
import vosk
def model(): 
    return vosk.Model('/tmp/vosk/m/vosk-model-small-pl-0.22')
ZAM={'zatankowalem':'zatankowac','tankowalem':'zatankowac','zaparkowalem':'zaparkowac'}
def slowa(t): return ['#' if w in LICZ else ZAM.get(w,w) for w in bo(t).split()]
Z=[];DF=collections.Counter()
for i,(id,n,zw) in enumerate(R):
    S=set()
    for z in zw:
        s=tuple(dict.fromkeys(slowa(z.replace('{liczba}','sto')))); Z.append((i,s)); S|=set(s)
    for w in S: DF[w]+=1
Z=list(dict.fromkeys(Z))
IDF={w:math.log(1+len(R)/c)/math.log(1+len(R)) for w,c in DF.items()}
@lru_cache(None)
def pod(a,b):
    if a==b: return 1.
    if '#' in(a,b) or min(len(a),len(b))<4: return 0.
    n=0
    while n<min(len(a),len(b)) and a[n]==b[n]: n+=1
    r=max(len(a),len(b))-n
    return .9 if n>=4 and r<=2 else .75 if n>=5 and r<=4 else 0.
def intencja(t,mu=.34):
    s=list(dict.fromkeys(slowa(t)))
    if not s: return None,0
    wa=sum(IDF.get(w,mu) for w in s); best=(None,0)
    # szybki wybór
    for i,z in Z:
        h=0;wz=0
        for w in z:
            q=IDF[w]; wz+=q; h+=q*max(pod(w,x) for x in s)
        if h==0: continue
        f=2*h/(wa+wz)
        if f>best[1]+1e-9: best=(R[i][0],f)
    return best
