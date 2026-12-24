import sys; plik=sys.argv[1]; kat=sys.argv[2]; glosy=sys.argv[3].split(',')
exec(open('gen.py').read().split("os.makedirs")[0].replace('from dane import *',''))
os.makedirs(kat,exist_ok=True); L=[]; T=[[x.strip() for x in l.split('|')] for l in open(plik) if l.strip()]
from multiprocessing import Pool
def rob(n):
    v=PiperVoice.load(f'/tmp/vosk/v/pl_PL-{n}-medium.onnx'); o=[]
    for i,(k,t) in enumerate(T):
        a=resample_poly(np.concatenate([x.audio_int16_array for x in v.synthesize(t+'.')]).astype(float),16000,v.config.sample_rate)
        for w in (0,1,3):
            f=f'{kat}/{i}{n}{w}.raw'; auto(a,*WAR[w]).clip(-32767,32767).astype('<i2').tofile(f); o.append(f'{w}|{f}|{k}|{t}')
    return o
if __name__=='__main__':
    for n in glosy: L+=rob(n)
    open(kat+'.lista','w').write('\n'.join(L)); print(len(L))
