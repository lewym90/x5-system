cd /tmp/vosk/n; J=/home/claude/x5-system/system/src/main/java/pl/lewym90/x5; CP=/tmp/jp/json.jar:/tmp/vosk/a/classes.jar:/tmp/vosk/jna-5.13.0.jar; mkdir -p o
javac -encoding UTF-8 -cp o:$CP -d o $1.java $J/{HasloTor,Nazwy,Odmiana,TorMowy,Odszum,Polecenia,Trasa,Rozum}.java 2>&1 | grep -v Picked | head -20
time java $OPC -Dfile.encoding=UTF-8 -Djna.library.path=/tmp/vosk/w/vosk -cp o:$CP pl.lewym90.x5.$1 2>err.txt; grep -v Picked err.txt | sort | uniq -c | sort -rn | head -5 | cut -c1-200
