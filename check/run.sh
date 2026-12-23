P=ua.west.tvremote
shot() { sleep ${2:-2}; adb exec-out screencap -p > s.png; convert s.png -resize 420x420 -quality 60 s.jpg; echo "@@IMG $1"; base64 -w 200 s.jpg; echo "@@END"; }
tap() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; xy=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -E "$1" | head -1 | grep -oE 'bounds="[^"]*"' | grep -oE '[0-9]+' | tr '\n' ' '); set -- $xy "$1"; [ $# -ge 5 ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)) && echo "@@ tapped $5" || echo "@@ NOT FOUND $*"; }
state() { echo "@@ $1: pid=$(adb shell pidof $P) top=$(adb shell dumpsys activity activities | grep -m1 -E 'ResumedActivity' | grep -oE '[a-z.]+/[^ }]*')"; }
adb install app/build/outputs/apk/release/app-release.apk
adb root; adb wait-for-device; sleep 2
adb logcat -c
openssl req -x509 -newkey rsa:2048 -nodes -keyout k.pem -out c.pem -subj /CN=tv -days 2 2>/dev/null
cat > tv.py <<'P'
import socket,ssl,threading,time
def f(b): return bytes([len(b)])+b
H=b'\x08\x02\x10\xc8\x01'
def serve(c):
    try:
        c=X.wrap_socket(c,server_side=True); print('connected',flush=True); time.sleep(8)
        for m in (b'\x5a\x00',b'\xa2\x01\x00',b'\xfa\x01\x00'): c.recv(999); c.sendall(f(H+m))
        print('code shown',flush=True)
        while c.recv(999): pass
        print('closed by phone',flush=True)
    except Exception as e: print('err',e,flush=True)
X=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); X.load_cert_chain('c.pem','k.pem')
s=socket.create_server(('0.0.0.0',6467))
while True: threading.Thread(target=serve,args=(s.accept()[0],),daemon=True).start()
P
python3 tv.py > tv.log 2>&1 &
adb shell am start -W -n $P/.RemoteActivity; shot tv-choose 3; state choose
pair() { adb shell am start -W -n $P/.PairActivity --es name Fake --es host 10.0.2.2; }
pair; sleep 1; tap 'resource-id="[^"]*cancel"'; shot tv-cancelled 9; state cancelled; sed 's/^/@@ tv: /' tv.log
adb shell am force-stop $P; pair; shot tv-code 11; state code; sed 's/^/@@ tv: /' tv.log
adb shell am force-stop $P
echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="name">Fake TV</string><string name="host">10.0.2.2</string></map>' > tv.xml
adb push tv.xml /data/local/tmp/tv.xml; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
adb shell "mkdir -p /data/data/$P/shared_prefs; cp /data/local/tmp/tv.xml /data/data/$P/shared_prefs/tv.xml; chown -R $U:$U /data/data/$P/shared_prefs; restorecon -R /data/data/$P"
adb shell cmd statusbar add-tile $P/.RemoteTile
adb shell am start -W -n $P/.RemoteActivity; shot tv-remote 4; state remote
tap 'content-desc="Keyboard"'; shot tv-keyboard 3
adb shell input keyevent BACK; shot tv-back 2
adb shell cmd statusbar expand-settings; shot tv-qs 3; adb shell cmd statusbar click-tile $P/.RemoteTile; sleep 3; state tile
adb logcat -d | grep -E 'E AndroidRuntime|FATAL' | head -25 | sed 's/^/@@ /'
echo "@@ done"
