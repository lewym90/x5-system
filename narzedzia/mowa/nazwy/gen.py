from dane import *
import numpy as np,os,sys
src=open('/home/claude/x5-system/narzedzia/mowa/ocena.py').read(); src=src[src.index("rng=np.random"):src.index('# przyczynowy')]
from scipy.signal import resample_poly,fftconvolve
exec(src)
from piper import PiperVoice
os.makedirs('w',exist_ok=True)
open('kontakty.txt','w').write('\n'.join(K)); 
open('miejsca.txt','w').write('\n'.join([f'1|{u}' for u in sorted(U)]+[f'2|{m}' for m in sorted(M)]))
L=[]
for n in('darkman','gosia','mc_speech'):
    v=PiperVoice.load(f'/tmp/vosk/v/pl_PL-{n}-medium.onnx')
    for t,T in(('k',TK),('a',TA),('g',TG)):
        for i,q in enumerate(T):
            c=q.split('|'); a=np.concatenate([x.audio_int16_array for x in v.synthesize(c[-1]+'.')]).astype(float); a=resample_poly(a,16000,v.config.sample_rate)
            for w,(snr,r,cl) in enumerate([WAR[0],WAR[1],WAR[3]]):
                f=f'w/{t}{i}{n}{w}.raw'; auto(a,snr,r,cl).clip(-32767,32767).astype('<i2').tofile(f); L.append('|'.join([t,str(w),f]+c))
open('lista.txt','w').write('\n'.join(L)); print(len(U),len(M),len(L))
