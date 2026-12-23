import sys,os,pickle,json,re,time
from prot2 import *
import numpy as np
from scipy.signal import resample_poly,fftconvolve
T=[(l.split('|')[0],z) for l in open('zdania.txt').read().split('\n') if l for z in l.split('|')[1].split(';')]
if not os.path.exists('/tmp/vosk/tts2.pkl'):
    from piper import PiperVoice; from piper.config import SynthesisConfig
    D={}
    for n in('darkman','gosia','mc_speech'):
        v=PiperVoice.load(f'/tmp/vosk/v/pl_PL-{n}-medium.onnx')
        for i,(_,p) in enumerate(T):
            a=np.concatenate([c.audio_int16_array for c in v.synthesize(p+'.',SynthesisConfig(length_scale=[.85,1.0,1.1][i%3]))]).astype(float); D[n,p]=resample_poly(a,16000,v.config.sample_rate)
    pickle.dump(D,open('/tmp/vosk/tts2.pkl','wb'))
D=pickle.load(open('/tmp/vosk/tts2.pkl','rb'))
rng=np.random.default_rng(5)
rir=np.zeros(1600); rir[0]=1
for k in range(60): rir[rng.integers(30,1600)]+=rng.normal()*.5
rir*=np.exp(-np.arange(1600)/260)
def szum(n,r):
    w=rng.normal(size=n);
    if r=='dmuchawa':
        f=np.fft.rfft(w);h=np.fft.rfftfreq(n,1/16000); f/=np.maximum(h,60)**.8; w=np.fft.irfft(f,n)
        w*=1+.25*np.interp(np.arange(n),np.arange(0,n+4000,4000),rng.normal(size=n//4000+2))
    return w/w.std()
def auto(a,snr,r,clip):
    x=fftconvolve(a,rir)[:len(a)+1500]; x=np.concatenate([np.zeros(12000),x,np.zeros(10000)])
    fr=np.sqrt(np.mean(x[:len(x)//800*800].reshape(-1,800)**2,1)); x=x/np.quantile(fr,.9)*1450*10**(snr/20)+szum(len(x),r)*1450
    c=1450*10**(snr/20)*1.3
    return np.clip(x,-c,c) if clip else x
WAR=[(15,'dmuchawa',0),(6,'dmuchawa',0),(3,'dmuchawa',0),(0,'dmuchawa',0),(3,'dmuchawa',1),(3,'bialy',0)]
# przyczynowy filtr szumu – dokładnie to samo liczy Java (Odszum.java)
def odszum(x,b=1.5,dol=.15,N=512,H=128):
    w=np.sqrt(np.hanning(N+1)[:N]); X=np.concatenate([np.zeros(N-H),x,np.zeros(N)]); out=np.zeros(len(X)+N)
    n=None; Gp=None; nr=0; hist=[]
    for i in range(0,len(X)-N,H):
        Zf=np.fft.rfft(X[i:i+N]*w); P=np.abs(Zf)**2; nr+=1
        S=np.convolve(P,[.25,.5,.25],'same')
        if n is None: n=S.copy(); sm=S.copy()
        sm=.8*sm+.2*S
        if nr<=60: n+= (S-n)/min(nr,60)      # pierwsze 0,5 s: sam szum
        else:
            hist.append(sm); hist=hist[-190:]          # 1,5 s
            if nr%8==0: mn=np.min(hist,axis=0)*1.7; cel=np.where(len(hist)>100,mn,n); n=np.where(cel>n,.9*n+.1*np.minimum(cel,n*3),.8*n+.2*np.minimum(n,np.maximum(cel,n*.5)))
        G=np.sqrt(np.maximum(1-b*n*1.6/np.maximum(S,1e-9),dol**2))
        G=np.convolve(G,[.25,.5,.25],'same')
        if Gp is not None: G=np.where(G>Gp,.3*Gp+.7*G,.6*Gp+.4*G)
        Gp=G; Zf[:4]=0
        out[i:i+N]+=np.fft.irfft(Zf*G,N)*w
    return (out/(N/H/2))[N-H:N-H+len(x)]
