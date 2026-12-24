exec(open('gen.py').read().split("os.makedirs")[0])
import glob
os.makedirs('h',exist_ok=True); L=[]
H=['Hej, be em wu.','Hej be em wu!','Hej, be em wu, włącz radio.']
T='''Wczoraj byłem w sklepie i kupiłem chleb, masło oraz trochę sera na kolację. Potem zadzwonił Marek i powiedział, że będzie później, bo ma jeszcze spotkanie. No dobrze, mówię, to zaczniemy bez ciebie. Hej, a pamiętasz tego gościa z wakacji? Był bardzo miły. Dzień dobry państwu, jest godzina dwunasta, oto wiadomości. Premier spotkał się dziś z przedstawicielami związków. Na drogach miejscami jest ślisko, kierowcy powinni zachować ostrożność. Jutro będzie pochmurno z przejaśnieniami, temperatura do sześciu stopni. Hej, jedziemy dalej czy stajemy na kawę? Nie wiem, jak chcesz. To bmw przed nami jedzie strasznie wolno. Hej hej, co słychać w wielkim świecie? Będę o piątej, może trochę później. W tym miesiącu mamy promocję na wszystkie opony zimowe.'''.split('. ')
for n in('darkman','gosia','mc_speech'):
    v=PiperVoice.load(f'/tmp/vosk/v/pl_PL-{n}-medium.onnx'); sy=lambda t:resample_poly(np.concatenate([x.audio_int16_array for x in v.synthesize(t)]).astype(float),16000,v.config.sample_rate)
    for i,t in enumerate(H):
        a=sy(t)
        for w,(s,r,c) in enumerate([WAR[0],WAR[1],WAR[2],WAR[3]]):
            f=f'h/h{i}{n}{w}.raw'; b=auto(np.concatenate([np.zeros(16000),a]),s,r,c).clip(-32767,32767); b.astype('<i2').tofile(f); L.append(f'1|{w}|{f}')
    a=np.concatenate([sy(t+'.') for t in T])
    for w,(s,r,c) in enumerate([WAR[0],WAR[1],WAR[2],WAR[3]]):
        f=f'h/n{n}{w}.raw'; auto(a,s,r,c).clip(-32767,32767).astype('<i2').tofile(f); L.append(f'0|{w}|{f}')
open('h.txt','w').write('\n'.join(L))
