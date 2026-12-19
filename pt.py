import subprocess,re,time
from html import unescape
def sh(c,t=60): return subprocess.run("adb shell "+c if not c.startswith("adb") else c,shell=True,capture_output=True,text=True,timeout=t).stdout
n=0
def shot(name):
    subprocess.run(f"adb exec-out screencap -p > x.png && python3 -c \"from PIL import Image;i=Image.open('x.png').convert('RGB');i.resize((400,400*i.height//i.width)).save('s{name}.jpg',quality=75)\"",shell=True)
def nodes():
    sh("uiautomator dump /sdcard/d.xml"); x=sh("cat /sdcard/d.xml")
    return [(unescape(a or ""),(int(l)+int(r))//2,(int(t)+int(b))//2) for a,l,t,r,b in re.findall(r'text="([^"]*)".*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)]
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
APPS=[("knock-off","knockoff"),("Adios","adios"),("are-we-still-on","stillon"),("Burrow","burrow"),("dead-letter","deadletter"),("Folio-For-Android","folio"),("Glimpse","glimpse"),("Natter","natter"),("Rudder","rudder"),("bants-android","bants"),("Sundial","sundial")]

sh("settings put global hide_error_dialogs 1"); time.sleep(25); calm()
def up(): return sh("getprop sys.boot_completed").strip()=="1"
for label,apk in (("released","Old.apk"),("new","PocketTool.apk")):
    if not up(): print("RUDDER emulator already gone before",label); break
    sh("pm uninstall com.wellsey.pockettool"); r=subprocess.run(f"adb install {apk}",shell=True,capture_output=True,text=True).stdout.split()[-1:]
    sh("input keyevent 3"); time.sleep(2)
    sh("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n com.wellsey.pockettool/.MainActivity")
    for k in range(5): time.sleep(.9); shot(f"{1 if label=='released' else 2}{k}") if up() else None
    time.sleep(8); print("RUDDER",label,r,"emulator up" if up() else "EMULATOR GONE","pid",sh("pidof com.wellsey.pockettool").strip())
    if up(): print("CRASH",sh("logcat -d -b crash")[-800:]); print("HOME",texts()[:8])
