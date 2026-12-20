from lib import *
import glob,json,datetime
def R(*a): print("RUDDER",*a)
def step(f):
    try: f()
    except Exception as e: R("ERROR in",f.__name__,repr(e)[:300])
def tap2(t,**k): r=tap(t,**k); time.sleep(1.5); return r
def has(t): return any(t.lower() in a.lower() for a in texts())
def waitfor(t,n=40):
    for _ in range(n):
        if has(t): return True
        time.sleep(2)
    return False
def down(): sh("input swipe 500 1800 500 700 300"); time.sleep(1)
def put(xml,pkg,name):
    open("p.xml","w").write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map>'+xml+'</map>')
    u=sh(f"stat -c %U /data/data/{pkg}").strip(); sh(f"mkdir -p /data/data/{pkg}/shared_prefs"); subprocess.run(f"adb push p.xml /data/data/{pkg}/shared_prefs/{name}.xml",shell=True,capture_output=True)
    sh(f"chown -R {u}:{u} /data/data/{pkg}/shared_prefs; restorecon -R /data/data/{pkg}/shared_prefs")
def pref(pkg,name): return sh(f"cat /data/data/{pkg}/shared_prefs/{name}.xml 2>/dev/null")
def ko(tool=None): sh(f"am start -n {P}/.MainActivity"+(f" --es tool {tool}" if tool else "")); time.sleep(4); calm()
sh("settings put global hide_error_dialogs 1"); sh("adb root"); time.sleep(5)
ids=dict(zip(["Adios","are-we-still-on","Burrow","dead-letter","Folio-For-Android","Glimpse","Natter","Rudder","bants-android","Sundial","PocketTool","knock-off","snippy","Tinto---Photo-Image-Editor"],["com.wellsey."+x for x in "adios stillon burrow deadletter folio glimpse natter rudder bants sundial pockettool knockoff".split()]+["com.wellsey001.snippy","com.tinto.photoeditor"]))
WEB=("com.wellsey.pockettool","com.tinto.photoeditor","com.wellsey001.snippy")
F="com.wellsey.folio"; S="com.wellsey.sundial"
def confirm(n=60):
    """Android's own OK / Install / Uninstall screen"""
    for _ in range(n):
        m=[q for q in nodes() if q[0] in ("OK","Install","INSTALL","Uninstall","UPDATE","Update") ]
        top=sh("dumpsys activity activities | grep -m1 topResumedActivity")
        if "packageinstaller" in top and m: sh(f"input tap {m[-1][1]} {m[-1][2]}"); R("  Android asked, tapped",m[-1][0]); time.sleep(3); return True
        time.sleep(1.5)
    R("  no Android screen"); return False
def page(name,tab):
    sh("am force-stop "+P); ko(); waitfor("My apps"); time.sleep(6); tap2(tab)
    for _ in range(8):
        m=[q for q in nodes() if q[0]==name and q[2]<2000]
        if m: sh(f"input tap {m[0][1]} {m[0][2]}"); time.sleep(4); return True
        down()
    R("no",name,texts()[:20]); return False
def button(ver,label):
    """the button on a version's row"""
    for _ in range(12):
        N=nodes(); v=[q for q in N if q[0]==ver]
        for q in v:
            b=[x for x in N if x[0]==label and abs(x[2]-q[2])<110]
            if b and b[0][2]<2150: sh(f"input tap {b[0][1]} {b[0][2]}"); time.sleep(2); return True
        sh("input swipe 500 1500 500 900 300"); time.sleep(1)
    R("no button",ver,label,texts()[-20:]); return False
def waitver(p,v,n=60):
    for _ in range(n):
        if ver(p)==[v]: return True
        time.sleep(2)
    return False
def setup():
    x=subprocess.run("adb install -g knock-off.apk",shell=True,capture_output=True,text=True); R("knock-off",ver(P),x.stdout[-20:])
    sh("appops set com.wellsey.knockoff REQUEST_INSTALL_PACKAGES allow")
    put('<string name="token">'+os.environ["GHT"]+'</string><boolean name="notify" value="false" />',P,"store"); put('<boolean name="on" value="false" />',P,"opening")
def back():
    page("Folio","Get more"); button("1.0.8","Install"); confirm(); R("folio installed",waitver(F,"1.0.8"))
    sh(f"monkey -p {F} -c android.intent.category.LAUNCHER 1"); time.sleep(8); sh("am force-stop "+F)
    put('<string name="items">[{&quot;uri&quot;:&quot;content://x/1&quot;,&quot;name&quot;:&quot;Zebra tickets.pdf&quot;,&quot;openedAt&quot;:1766000000000,&quot;page&quot;:2,&quot;pageCount&quot;:9}]</string>',F,"recents")
    page("Folio","My apps"); button("1.0.7","Go back"); waitfor("Go back to",40); R("asks:",[a for a in texts() if "Folio" in a and len(a)>40]); shot(1); tap2("Go back",last=True)
    confirm(); time.sleep(3); confirm(); R("now on 1.0.7:",waitver(F,"1.0.7"),"| its data is",("there" if "Zebra" in pref(F,"recents") else "empty"),"| kept copy:",sh(f"ls -l /data/data/{P}/no_backup/going-back 2>&1").strip()[-50:]); shot(2)
    page("Folio","My apps"); R("page says:",[a for a in texts() if "on purpose" in a or "Update" in a][:4]); button("1.0.8","Install") or tap2("Update",tries=2); time.sleep(2); confirm(25); R("back on 1.0.8:",waitver(F,"1.0.8")); time.sleep(12)
    R("data after returning:","there" if "Zebra" in pref(F,"recents") else "MISSING","| kept copy:",sh(f"ls /data/data/{P}/no_backup/going-back 2>&1").strip()); sh(f"monkey -p {F} -c android.intent.category.LAUNCHER 1"); time.sleep(6); R("folio shows:",[a for a in texts() if "Zebra" in a]); shot(3)
def back2():
    """both versions linked: pretend by going back to the same build is impossible, so check the stash alone"""
def night():
    page("Sundial","Get more"); button("1.0.17","Install"); confirm(); R("old sundial on:",waitver(S,"1.0.17"))
    sh("input keyevent 3"); sh("settings put global auto_time 0"); sh("dumpsys battery set ac 1"); sh("date 122102302026.00"); time.sleep(2); sh("input keyevent 223"); time.sleep(3)
    d=sh("dumpsys jobscheduler"); lines=[l.strip() for l in d.splitlines() if "JOB" in l and "knockoff" in l]; R("jobs:",lines[:6])
    for _ in range(4):
        for i in sorted(set(re.findall(r"/(\d+):"," ".join(lines)))): R(sh(f"cmd jobscheduler run -f -n androidx.work.systemjobscheduler {P} {i} 2>&1").strip()[:120])
        if waitver(S,"1.0.18",20): break
        lines=[l.strip() for l in sh("dumpsys jobscheduler").splitlines() if "JOB" in l and "knockoff" in l]
    time.sleep(5); R("sundial after the night:",ver(S),"| note:",re.findall(r'lastNight">([^<]*)',pref(P,"store")),"| screen on:",re.findall("mWakefulness=\\w+",sh("dumpsys power"))[:1])
    sh("input keyevent 224"); sh("input keyevent 82"); ko("night"); shot(4)
for f in (setup,back,night): step(f)
print("CRASH",sh("logcat -d -b crash")[-3500:])
