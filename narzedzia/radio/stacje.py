#!/usr/bin/env python3
"""Katalog stacji do ekranu Radio FM → system/src/main/assets/radio/stacje.json
Częstotliwości: radiomap.eu (Lublin), radiolista.pl (Kraków), stan 23.12.2026. Strumienie i logo: Radio Browser (domena publiczna);
X5 i tak sam szuka w Radio Browser nowszych adresów, te są na start i na zapas."""
import json
RB='http://31.192.216.8/'; PR='http://stream3.polskieradio.pl:'
# id: nazwa, napis na kafelku (| = nowa linia), RDS (bez spacji i znaków, małe litery; * = początek), nazwy w Radio Browser, strumienie, logo
S={
'rmf':('RMF FM','RMF|FM','rmffm',['RMF FM'],[RB+'rmf_fm','https://rs101-krk.rmfstream.pl/rmf_fm'],'https://www.rmf.fm/assets/images/favicon/apple-icon-120x120.png?3'),
'zet':('Radio ZET','Radio|ZET','radiozet',['Radio ZET'],['https://zt.cdn.eurozet.pl/zet-net.mp3','https://zt03.cdn.eurozet.pl/zet-tun.mp3','https://r.dcs.redcdn.pl/sc/o2/Eurozet/live/audio.livx?audio=5'],'https://gfx-player.radiozet.pl/design/player_radiozet/images/favicon/apple-touch-icon.png'),
'eska':('ESKA','ESKA','eska',['Radio Eska Lublin','Radio Eska Kraków','Radio Eska Warszawa','Radio Eska'],['https://waw.ic.smcdn.pl/2380-1.mp3'],'https://www.eska.pl/apple-touch-icon.png'),
'maxx':('RMF MAXX','RMF|MAXX','rmfmaxx rmfmaxxx',['Radio RMF MAXX','RMF MAXX','RMF MAXXX'],['https://rs202-krk-cyfronet.rmfstream.pl/rmf_maxxx','http://rs202-krk.rmfstream.pl/RMFMAXXX48'],'https://www.rmfmaxx.pl/assets-22/images/logo-pink.png'),
'freee':('Radio Freee','Radio|Freee','rfreee radiofreee freee',['Radio Freee'],['https://streaming.radio.lublin.pl:8843/radiofreee'],'https://radiofreee.pl/wp-content/uploads/2023/10/Radio-Freee_logo-white.png'),
'eskarock':('ESKA ROCK','ESKA|ROCK','eskarock',['Eska ROCK','Radio Eska Rock'],['https://ic2.smcdn.pl/5380-1.mp3'],''),
'eska2':('ESKA2','ESKA2','eska2',['Eska2','Radio Eska2'],[],''),
'jedynka':('Jedynka','Jedynka','jedynka pr1',['Polskie Radio Jedynka','JEDYNKA'],[PR+'8900/;'],''),
'dwojka':('Dwójka','Dwójka','dwojka pr2',['Polskie Radio Dwójka','Polskie Radio Program 2'],[PR+'8952/;.mp3'],''),
'trojka':('Trójka','Trójka','trojka pr3',['Polskie Radio Trójka','PR TRÓJKA'],['https://stream13.polskieradio.pl/pr3/pr3.sdp/playlist.m3u8'],''),
'pr24':('Polskie Radio 24','PR24','pr24 polskieradio24',['Polskie Radio 24'],[PR+'8080/;.mp3'],''),
'lublin':('Radio Lublin','Radio|Lublin','rlublin radiolublin',['Radio Lublin','Polskie Radio Lublin'],['https://streaming.radio.lublin.pl:8843/128k'],''),
'krakow':('Radio Kraków','Radio|Kraków','rkrakow radiokrakow',['Radio Kraków','Radio Krakow'],['http://stream3.nadaje.com:9116/radiokrakow'],''),
'plus':('Radio Plus','Radio|Plus','plus radioplus rplus',['Radio Plus'],['https://waw.ic.smcdn.pl/4070-1.mp3'],'https://www.radioplus.pl/apple-touch-icon.png'),
'zlote':('Złote Przeboje','Złote|Przeboje','zlote* zloteprzeboje przeboje',['Radio Złote Przeboje','Złote Przeboje'],['http://radiostream.pl/tuba8928-1.mp3'],'https://zloteprzeboje.pl/wp-content/uploads/2022/06/zp-logo-normal-color.png'),
'tok':('TOK FM','TOK|FM','tokfm',['TokFM','Tok FM','Radio TOK FM'],['http://stream30.radiostream.pl/tuba10-1.mp3'],''),
'maryja':('Radio Maryja','Radio|Maryja','rmaryja radiomaryja',['Radio Maryja'],['http://198.50.238.178:5946/stream'],''),
'vox':('VOX FM','VOX|FM','voxfm',['VOX FM'],['http://ic1.smcdn.pl/3990-1.mp3'],'https://www.voxfm.pl/apple-touch-icon.png'),
'classic':('RMF Classic','RMF|Classic','rmfclas*',['RMF Classic'],['http://31.192.216.8/rmf_classic','http://31.192.216.8/RMFCLASSIC48'],''),
'centrum':('Radio Centrum','Radio|Centrum','centrum radiocentrum rcentrum',['Radio Centrum Lublin'],['https://stream12.hosterion.pl/stream/akademickieradiocentrum'],''),
'wnet':('Radio Wnet','Radio|Wnet','wnet radiownet',['Radio Wnet'],['http://audio.radiownet.pl:8000/stream'],'https://wnet.fm/wp-content/uploads/2019/03/cropped-favikon-145x145.png'),
'radio929':('Radio 92,9','Radio|92,9','radio929',['Radio 92,9 Lublin'],[],''),
'krp':('Katolickie Radio Podlasie','KRP','krp podlasie radiopodlasie',['Katolickie Radio Podlasie'],['http://s1.slotex.pl:7038/'],''),
'rdc':('Radio RDC','RDC','rdc radiordc',['Polskie Radio RDC','Radio Dla Ciebie'],[],''),
'chilli':('Chillizet','Chilli|ZET','chillizet chilizet',['Radio ZET Chilli','Chillizet','Chilli Zet'],['https://ch.cdn.eurozet.pl/chi-net.mp3'],''),
'antyradio':('Antyradio','Anty|radio','antyradi*',['Antyradio'],['https://an.cdn.eurozet.pl/ant-web.mp3'],'https://gfx.antyradio.pl/design/antyradio/src/images/favicon/favicon_180x180.png'),
'melo':('Meloradio','Melo|radio','meloradi*',['Meloradio','Meloradio FM'],['https://r.dcs.redcdn.pl/sc/o2/Eurozet/live/meloradio.livx?audio=5'],''),
'famka':('Radio Famka','Radio|Famka','famka radiofamka',['Radio Famka'],['http://stream4.nadaje.com:10118/famka'],''),
'pogoda':('Radio Pogoda','Radio|Pogoda','rpogoda radiopogoda pogoda',['Radio Pogoda'],['http://stream30.radiostream.pl/tuba138-1.mp3'],''),
'rock':('Rock Radio','Rock|Radio','rockradi*',['Rock Radio'],['https://radiostream.pl/tuba8-1.mp3'],''),
}
# region: środek i [częstotliwość ×100, stacja, siła nadajnika: 3 duży, 2 miejski, 1 daleki]
R=[('Lublin',51.2465,22.5684,"""9080 jedynka 3|10220 lublin 3|10420 trojka 3|10700 zet 3|8930 rmf 3|8990 freee 2|10360 eska 2|9560 zlote 2|9700 maryja 2|10610 vox 2|10760 classic 2|10110 wnet 2|9380 tok 2|9180 dwojka 2|9900 pr24 2|9820 centrum 2|9290 radio929 2|8790 plus 2|8830 jedynka 1|8870 dwojka 1|9050 trojka 1|9160 zet 1|10170 krp 1|10310 lublin 1|10340 rdc 1|10510 jedynka 1|10540 zet 1|10790 maryja 1"""),
   ('Kraków',50.0614,19.9366,"""9600 rmf 3|10410 zet 3|8940 jedynka 3|9940 trojka 3|10160 krakow 3|10610 plus 3|9670 maxx 2|9770 eska 2|10490 eskarock 2|8880 eska2 2|9250 zlote 2|8780 classic 2|9060 maryja 2|9370 chilli 2|9520 wnet 2|9720 pr24 2|10050 famka 2|10100 antyradio 2|10130 melo 2|10200 dwojka 2|10240 pogoda 2|10290 tok 2|10380 rock 2|10700 vox 2""")]
o={'stacje':[{'id':i,'n':a[0],'k':a[1],'rds':a[2].split(),'szukaj':a[3],'url':a[4],'logo':a[5]} for i,a in S.items()],
   'regiony':[{'n':n,'lat':la,'lon':lo,'fm':[[int(x.split()[0]),x.split()[1],int(x.split()[2])] for x in t.split('|')]} for n,la,lo,t in R]}
for r in o['regiony']:
    assert all(f[1] in S for f in r['fm']); assert len({f[0] for f in r['fm']})==len(r['fm'])
json.dump(o,open('../../system/src/main/assets/radio/stacje.json','w'),ensure_ascii=False,separators=(',',':'))
print(len(S),[len(r['fm']) for r in o['regiony']])
