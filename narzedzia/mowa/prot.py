import re,itertools,json,random,sys
sys.path.insert(0,'/tmp/vosk')
SZUK='(najbliższa|najbliższy|najbliższe|znajdź|szukaj|gdzie jest|gdzie jest najbliższa|gdzie jest najbliższy|pokaż|jedź do|jedź na|prowadź do|zawieź mnie do|jakaś|jakiś|znajdź jakąś|znajdź jakiś|potrzebuję|chcę|)'
L1='jeden dwa trzy cztery pięć sześć siedem osiem dziewięć'.split();L0='dziesięć jedenaście dwanaście trzynaście czternaście piętnaście szesnaście siedemnaście osiemnaście dziewiętnaście'.split();LD='dwadzieścia trzydzieści czterdzieści pięćdziesiąt sześćdziesiąt siedemdziesiąt osiemdziesiąt dziewięćdziesiąt'.split();LS='sto dwieście trzysta czterysta pięćset sześćset'.split()
def rozwin(z):
    m=re.search(r'\(([^()]*)\)',z)
    if not m: return [re.sub(r'\s+',' ',z).strip()]
    o=[]
    for a in m.group(1).split('|'): o+=rozwin(z[:m.start()]+a+z[m.end():])
    return o
def wczytaj(p='polecenia.txt'):
    R=[]
    for l in open(p):
        if l[0]=='#' or not l.strip(): continue
        i,n,z=[x.strip() for x in l.split('|',2)]
        zw=[]
        for x in z.split(';'): zw+=rozwin(x.strip().replace('{szukaj}',SZUK))
        s=next((r for r in R if r[0]==i),None)              # to samo polecenie w kilku wierszach
        if s: s[2].extend(x for x in dict.fromkeys(zw) if x not in s[2])
        else: R.append((i,n,list(dict.fromkeys(zw))))
    return R
