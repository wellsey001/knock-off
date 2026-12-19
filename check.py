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

for a in ["KnockOff","Rudder","Natter","Burrow","Glimpse","Earshot"]: print(a,subprocess.run(f"adb install {a}.apk",shell=True,capture_output=True,text=True).stdout.split()[-1:])
sh("cmd uimode night yes"); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); sh(f"appops set {P} REQUEST_INSTALL_PACKAGES allow")
sh(f"am start -n {P}/.MainActivity"); time.sleep(25); calm()
for _ in range(5):
    if "My apps" in texts() and any("Update" in t and "MB" in t for t in texts()): break
    sh("input swipe 500 900 500 1900 300"); time.sleep(12)
time.sleep(4); shot(1); print("HOME updates",texts())
sh("input swipe 500 1700 500 700 300"); time.sleep(1); shot(2)
tap("My apps"); time.sleep(2); shot(3); print("HOME mine",texts())
tap("Get more"); time.sleep(3); shot(4); print("HOME more",texts())
tap("Dead Letter"); time.sleep(5); shot(5); print("DETAIL",texts()); sh("input keyevent 4"); time.sleep(1)
print("HOME back keeps tab",texts()[:3])
tap("Updates"); time.sleep(1); sh("input swipe 500 1700 500 700 300"); time.sleep(1)
both=[t for t in texts() if t.startswith("Update both") or t.startswith("Update all")]; print("HOME both",both)
if both: tap(both[0])
for i in range(45):
    t=texts()
    if any("do you want" in x.lower() or "update this app" in x.lower() for x in t): tap("Update",last=True); print("CONFIRM",t[:3]); time.sleep(3)
    if i==1: shot(6)
    if "All up to date" in t: break
    time.sleep(2)
time.sleep(2); shot(7); print("HOME end",texts(),"RUDDER",ver("com.wellsey.rudder"),ver("com.wellsey.natter"))
sh("cmd uimode night no"); time.sleep(3); tap("Get more"); time.sleep(2); shot(8)
print("CRASH",sh("logcat -d -b crash")[-1500:])
