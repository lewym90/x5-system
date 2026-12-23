for n in ${@:-slonce-dzien slonce-wieczor czysta-noc chmury-dzien chmury-noc pochmurno mgla deszcz deszcz-noc burza snieg snieg-noc slisko}; do ./niebo $n /tmp/n-$n.ppm; done
python3 - "$@" <<'P'
import cv2,sys,glob,os,numpy as np
l=sys.argv[1:] or [os.path.basename(f)[2:-4] for f in sorted(glob.glob('/tmp/n-*.ppm'))]
im=[]
for n in l: a=cv2.imread(f'/tmp/n-{n}.ppm'); cv2.imwrite(f'sc-{n}.png',a); b=cv2.resize(a,(960,540),interpolation=cv2.INTER_AREA) if len(l)>1 else a; cv2.putText(b,n,(12,28),0,.7,(255,255,255),2); im.append(b)
while len(im)%2 and len(im)>1: im.append(im[-1]*0)
cv2.imwrite('/tmp/sceny.jpg',np.vstack([np.hstack(im[i:i+2]) for i in range(0,len(im),2)]) if len(im)>1 else im[0],[1,90])
P
