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


S="com.wellsey001.snippy"
print("RUDDER old",subprocess.run("adb install Snippy-0.49.0.apk",shell=True,capture_output=True,text=True).stdout.split()[-1:],ver(S))
print("RUDDER update",subprocess.run("adb install -r Snippy-1.0.0.apk",shell=True,capture_output=True,text=True).stdout.split()[-1:],ver(S))
sh(f"monkey -p {S} -c android.intent.category.LAUNCHER 1"); time.sleep(20); calm(); shot(1); print("HOME",texts())
print("CRASH",sh("logcat -d -b crash")[-1500:])
