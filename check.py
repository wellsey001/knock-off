import subprocess,re,time
from html import unescape
def sh(c,t=60): return subprocess.run("adb shell "+c if not c.startswith("adb") else c,shell=True,capture_output=True,text=True,timeout=t).stdout
n=0
def shot(name):
    subprocess.run(f"adb exec-out screencap -p > x.png && python3 -c \"from PIL import Image;i=Image.open('x.png').convert('RGB');i.resize((400,400*i.height//i.width)).save('s{name}.jpg',quality=75)\"",shell=True)
def nodes():
    sh("uiautomator dump /sdcard/d.xml"); x=sh("cat /sdcard/d.xml")
    return [(unescape(a or d or ""),(int(l)+int(r))//2,(int(t)+int(b))//2) for a,d,l,t,r,b in re.findall(r'text="([^"]*)".*?content-desc="([^"]*)".*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)]
def calm():
    for a,x,y in nodes():
        if a=="Wait": sh(f"input tap {x} {y}"); time.sleep(2)
def texts(): return [a for a,_,_ in nodes() if a]
def tap(t,last=False,tries=10):
    for _ in range(tries):
        m=[q for q in nodes() if q[0].lower()==t.lower()]
        if m: q=m[-1 if last else 0]; sh(f"input tap {q[1]} {q[2]}"); print("tapped",t); return True
        time.sleep(2)
    print("NOT FOUND",t,texts()); return False
def ver(p): return re.findall(r"versionName=(\S+)",sh("dumpsys package "+p))[:1]
P="com.wellsey.knockoff"
import os
from PIL import Image
APPS=[("knock-off","knockoff"),("Adios","adios"),("are-we-still-on","stillon"),("Burrow","burrow"),("dead-letter","deadletter"),("Folio-For-Android","folio"),("Glimpse","glimpse"),("Natter","natter"),("Rudder","rudder"),("bants-android","bants"),("Sundial","sundial"),("PocketTool","pockettool")]
sh("settings put global hide_error_dialogs 1"); print("RUDDER scale",sh("settings get global animator_duration_scale")); time.sleep(25); calm()

HOW={"knockoff":["Settings"],"adios":["Settings"],"stillon":["Settings"],"burrow":["Settings"],"folio":["Settings"],"glimpse":["More","Settings"],"natter":["Not now","Settings"],"rudder":["Settings"],"sundial":["Settings"]}
sh("adb root"); time.sleep(4)
def view(): return "OpeningView" in sh("dumpsys activity top")
def launch(c):
    sh("input keyevent 3"); time.sleep(1); sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {c}")
    seen=False
    for _ in range(8):
        seen=seen or view(); time.sleep(.25)
    return seen
k=0
for repo,pk in APPS:
    try:
        if not os.path.exists(repo+".apk"): print("RUDDER missing",repo); continue
        pkg="com.wellsey."+pk; subprocess.run(f"adb install -g {repo}.apk",shell=True,capture_output=True)
        sh(f"appops set {pkg} MANAGE_EXTERNAL_STORAGE allow"); sh(f"cmd package compile -m speed -f {pkg}",120)
        c=sh(f"cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {pkg}").strip().split("\n")[-1]
        on=launch(c); time.sleep(8); calm(); how="by hand"
        for s_ in HOW.get(pk,[]):
            if not tap(s_,tries=3): break
            time.sleep(2)
        else:
            for _ in range(8):
                m=[q for q in nodes() if q[0]=="Opening animation"]
                if m and m[0][2]<2150: break
                sh("input swipe 500 1700 500 900 400"); time.sleep(1)
            if pk in HOW and m:
                k+=1; tap("Opening animation",tries=1); time.sleep(1); pref=sh(f"cat /data/data/{pkg}/shared_prefs/opening.xml")
                if 'value="false"' not in pref: sh(f"input tap 960 {m[0][2]+20}"); time.sleep(1); pref=sh(f"cat /data/data/{pkg}/shared_prefs/opening.xml")
                shot(k); how="switch" if 'value="false"' in pref else "SWITCH DID NOTHING"
        if how!="switch":
            if how=="by hand": k+=1; shot(k)
            u=sh(f"stat -c %U /data/data/{pkg}").strip(); sh(f"am force-stop {pkg}")
            sh(f"mkdir -p /data/data/{pkg}/shared_prefs"); open("o.xml","w").write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><boolean name="on" value="false" /></map>')
            subprocess.run(f"adb push o.xml /data/data/{pkg}/shared_prefs/opening.xml",shell=True,capture_output=True); sh(f"chown -R {u}:{u} /data/data/{pkg}/shared_prefs; restorecon -R /data/data/{pkg}/shared_prefs")
        sh(f"am force-stop {pkg}"); off=launch(c); time.sleep(3)
        print("RUDDER",repo,"| plays when on:",on,"| turned off by:",how,"| plays when off:",off,"| alive:",bool(sh(f"pidof {pkg}").strip())); sh(f"am force-stop {pkg}")
    except Exception as e: print("RUDDER ERROR",repo,str(e)[:200])
print("CRASH",sh("logcat -d -b crash")[-1500:])
