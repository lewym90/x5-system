#!/usr/bin/env python3
"""polecenia.txt → system/src/main/assets/glos/polecenia.json (zwroty, które X5 rozumie głosem).
Zostawia tylko zwroty ze słów znanych modelowi mowy. Użycie: python3 buduj.py KATALOG_MODELU (pip install vosk)."""
import json,sys,vosk
from prot import *
vosk.SetLogLevel(-1); m=vosk.Model(sys.argv[1]); zna=lambda p:all(m.vosk_model_find_word(w)>=0 for w in p.split())
LI=[(a+' '+b).strip() for a in LD for b in ['']+L1]+L0+LS[:5]
o=[];brak=set()
for i,n,z in wczytaj():
    k=[]
    for p in z:
        for q in ([p.replace('{liczba}',l) for l in LI[::7]] if '{liczba}' in p else [p]):
            if zna(q): k.append(q)
            else: brak|={w for w in q.split() if not zna(w)}
    if i=='auto.tankowanie': k+=['zatankować '+l+' litrów' for l in LI]
    o.append([i,n,list(dict.fromkeys(k))])
# wzory znaczeń: skróty {wl} itd., liczby słowami
import re,unicodedata
bez=lambda t:unicodedata.normalize('NFD',t.lower().replace('ł','l')).encode('ascii','ignore').decode()
SK={'wl':'wlacz|wlaczyc|wlaczysz|pusc|puscic|puscisz|daj|dawaj|odpal|uruchom|zapusc|nastaw|ustaw|zarzuc','wy':'wylacz|zgas|zatrzymaj|skoncz','pok':'pokaz|pokazac|otworz|wejdz|wlacz|przejdz|odpal|uruchom|dawaj|daj','szu':'szukam|szukamy|szukaj|poszukaj|znajdz|potrzebuje|musze|chce|chcialbym|jakas|jakis|jakies','l':'|'.join(bez(x) for x in L1+L0+LD+['zero','sto'])+r'|\d+'}
W=[]
for l in open('wzory.txt'):
    if l[0]=='#' or not l.strip(): continue
    i,r=[x.strip() for x in l.split(' | ',1)]
    for x in r.split(' ;; '):
        x=x.strip()
        for k,v in SK.items(): x=x.replace('{'+k+'}',v)
        if x!='{czest}': re.compile(x)
        W.append([i,x])
json.dump({'opis':'Zbudowane przez narzedzia/mowa/buduj.py – nie poprawiać ręcznie.','polecenia':o,'wzory':W},open('../../system/src/main/assets/glos/polecenia.json','w'),ensure_ascii=False,separators=(',',':'))
print(len(W),'wzorów;',len(o),'poleceń,',sum(len(x[2]) for x in o),'zwrotów; model nie zna:',sorted(brak)); ob={x[0] for x in W}-{x[0] for x in o}; print('wzory bez zwrotów:',ob)
