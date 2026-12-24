exec(open('gen.py').read().split("os.makedirs")[0].replace('from dane import *',''))
os.makedirs('p',exist_ok=True); L=[]; T=[(l.split('|')[0],z) for l in open('zdania.txt').read().split('\n') if l.strip() for z in l.split('|')[1].split(';')]
for n in('darkman','gosia','mc_speech'):
    v=PiperVoice.load(f'/tmp/vosk/v/pl_PL-{n}-medium.onnx')
    for i,(k,t) in enumerate(T):
        a=resample_poly(np.concatenate([x.audio_int16_array for x in v.synthesize(t+'.')]).astype(float),16000,v.config.sample_rate)
        for w in (0,1,3):
            f=f'p/{i}{n}{w}.raw'; auto(a,*WAR[w]).clip(-32767,32767).astype('<i2').tofile(f); L.append(f'{w}|{f}|{k}|{t}')
open('listap.txt','w').write('\n'.join(L)); print(len(L))
