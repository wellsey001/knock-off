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
def net():
    for i in range(20):
        c=sh("curl -s -m 8 -o /dev/null -w %{http_code} https://api.github.com/zen").strip()
        if c=="200": return f"net ok after {i}"
        if i%5==4: sh("cmd connectivity airplane-mode enable"); time.sleep(3); sh("cmd connectivity airplane-mode disable")
        time.sleep(6)
    return "net never came up "+c
print("HOME",net())
sh("cmd connectivity airplane-mode enable"); time.sleep(4)
sh(f"am start -n {P}/.MainActivity"); time.sleep(8); calm(); print("HOME offline",texts()[:2])
sh("cmd connectivity airplane-mode disable"); time.sleep(5); print("HOME",net())
for k in range(5):
    if any("MB" in t for t in texts()): print("HOME recovered after pulls:",k); break
    sh("input swipe 500 900 500 1900 300"); time.sleep(12)
time.sleep(4); shot(1); print("HOME updates",texts())
tap("My apps"); time.sleep(2); shot(2); print("HOME mine",texts())
tap("Social"); time.sleep(2); shot(3); print("HOME mine social",texts())
tap("Get more"); time.sleep(2); shot(4); print("HOME more",texts()[:12])
tap("Social"); time.sleep(2); shot(5); print("HOME more social",texts())
tap("Bants"); time.sleep(3); sh("input keyevent 4"); time.sleep(2); print("HOME back",texts()[:6])
tap("My apps"); time.sleep(1); print("HOME mine keeps filter",texts()[:8]); tap("All"); time.sleep(1)
tap("Update"); 
for i in range(40):
    t=texts()
    if any("do you want" in x.lower() for x in t): print("CONFIRM",t[:3]); tap("Update",last=True); break
    time.sleep(2)
time.sleep(14); shot(6); print("HOME end",texts()[:16],"RUDDER",[ver("com.wellsey."+x) for x in ("burrow","glimpse","natter","rudder")])
print("CRASH",sh("logcat -d -b crash")[-1500:])
