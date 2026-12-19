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
sh("settings put global hide_error_dialogs 1"); print("RUDDER scale",sh("settings get global animator_duration_scale")); time.sleep(25); calm()
def strip(video,out,fps=3,n=14,skip=0):
    subprocess.run(f"rm -f fr*.jpg; ffmpeg -loglevel error -i {video} -vf fps={fps},scale=130:-1 fr%02d.jpg",shell=True)
    F=sorted(x for x in os.listdir(".") if x.startswith("fr") and x.endswith(".jpg"))[skip:skip+n]
    if not F: print("no frames",out); return None
    I=[Image.open(x) for x in F]; o=Image.new("RGB",(130*n+n*2,I[0].height))
    for i,x in enumerate(I): o.paste(x,(i*132,0))
    return o
rows=[]
for repo,pk in APPS:
    if not os.path.exists(repo+".apk"): print("RUDDER missing",repo); continue
    pkg="com.wellsey."+pk
    r=subprocess.run(f"adb install {repo}.apk",shell=True,capture_output=True,text=True); sh(f"cmd package compile -m speed -f {pkg}",120)
    for g in ("POST_NOTIFICATIONS","READ_CALENDAR","WRITE_CALENDAR","READ_MEDIA_IMAGES","READ_MEDIA_VIDEO","READ_CONTACTS","READ_CALL_LOG","CALL_PHONE"): sh(f"pm grant {pkg} android.permission.{g} 2>/dev/null")
    comp=sh(f"cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {pkg}").strip().split("\n")[-1]
    sh("input keyevent 3"); time.sleep(1.5)
    rec=subprocess.Popen("adb shell screenrecord --time-limit 16 --size 540x1200 /sdcard/r.mp4",shell=True); time.sleep(.8)
    sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {comp}"); rec.wait()
    subprocess.run("adb pull /sdcard/r.mp4 r.mp4",shell=True,capture_output=True); s_=strip("r.mp4","x",fps=1.5,n=14,skip=1)
    if s_: rows.append(s_)
    alive=sh(f"pidof {pkg}").strip()
    if not alive: print("CRASH in",repo,sh("logcat -d -b crash")[-1500:], sh("getprop sys.boot_completed"))
    # home and back again: no replay
    sh("input keyevent 3"); time.sleep(1); sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {comp}"); time.sleep(.5)
    top=sh("dumpsys activity top | grep -c OpeningView").strip()
    print("RUDDER",repo,r.stdout.split()[-1:],comp,"alive" if alive else "DEAD","| OpeningView after coming back:",top)
    if pk!="knockoff": sh(f"am force-stop {pkg}")
W=rows[0].width
for part in range(0,len(rows),4):
    R=rows[part:part+4]; o=Image.new("RGB",(W,sum(x.height+4 for x in R))); y=0
    for x in R: o.paste(x,(0,y)); y+=x.height+4
    o.save(f"s{part//4+1}.jpg",quality=80)
# Knock-Off's app pages
sh(f"am force-stop {P}"); sh(f"am start -n {P}/.MainActivity"); time.sleep(14); calm()
for k in range(6):
    if len(texts())>14: break
    sh("input swipe 500 900 500 1900 300"); time.sleep(10)
tap("My apps"); time.sleep(1); pages=[]
for nm in ("Bants","Natter"):
    q=[z for z in nodes() if z[0]==nm]
    if not q: print("HOME not visible",nm,texts()[:12]); continue
    rec=subprocess.Popen("adb shell screenrecord --time-limit 9 --size 540x1200 /sdcard/r.mp4",shell=True); time.sleep(1)
    sh(f"input tap {q[0][1]} {q[0][2]}"); rec.wait(); subprocess.run("adb pull /sdcard/r.mp4 r.mp4",shell=True,capture_output=True)
    x=strip("r.mp4","x",fps=1.7,n=14); 
    if x: pages.append(x)
    shot(5 if nm=="Bants" else 6)
    sh("input keyevent 4"); time.sleep(1)
if pages:
    o=Image.new("RGB",(W,sum(x.height+4 for x in pages))); y=0
    for x in pages: o.paste(x,(0,y)); y+=x.height+4
    o.save("s4.jpg",quality=80)
print("CRASH",sh("logcat -d -b crash")[-2500:])
