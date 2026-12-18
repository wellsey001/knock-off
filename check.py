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
sh("settings put global hide_error_dialogs 1"); time.sleep(20); calm()
print(subprocess.run("adb install KnockOff.apk",shell=True,capture_output=True,text=True).stdout)
sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
sh(f"am start -n {P}/.MainActivity"); time.sleep(25); calm(); shot(1); print("HOME",texts())
# without permission
tap("Install"); time.sleep(3); shot(2); print("ASK",texts()); tap("Not now")
sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow")
# older Sundial from its page, then a silent update
sh("input swipe 500 1800 500 500 400"); time.sleep(1); shot(3)
tap("Rudder") ; time.sleep(5); shot(4); print("DETAIL",texts())
sh("input swipe 500 1900 500 900 400"); time.sleep(1)
tap("Install",last=True); 
for i in range(40):
    t=texts()
    if any(x.lower() in("install","update") for x in t) and any("do you want" in x.lower() for x in t): shot(5); print("CONFIRM",t); tap("Install",last=True); break
    time.sleep(2)
time.sleep(12); print("RUDDER",ver("com.wellsey.rudder")); shot(6); print(texts())
sh("input keyevent 4"); time.sleep(1); sh("input swipe 500 600 500 2000 200"); sh("input swipe 500 600 500 2000 200"); time.sleep(6); shot(7); print("HOME2",texts())
tap("Update"); 
for i in range(20):
    t=texts()
    if any("do you want" in x.lower() for x in t): print("ASKED AGAIN",t); tap("Update",last=True); break
    if i in (1,): shot(8)
    time.sleep(2)
time.sleep(6); print("RUDDER",ver("com.wellsey.rudder")); shot(9); print(texts())
sh("cmd uimode night yes"); time.sleep(3); shot(10)
print("CRASH",sh("logcat -d -b crash")[-3000:])
