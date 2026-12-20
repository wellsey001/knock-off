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
def setup():
    for r,p in ids.items():
        x=subprocess.run(f"adb install -g {r}.apk",shell=True,capture_output=True,text=True)
        if "Success" not in x.stdout: R("install",r,(x.stdout+x.stderr)[-200:])
    sh("appops set com.wellsey.burrow MANAGE_EXTERNAL_STORAGE allow"); sh("appops set com.wellsey.knockoff REQUEST_INSTALL_PACKAGES allow")
    put('<string name="token">'+os.environ["GHT"]+'</string><boolean name="notify" value="false" />',P,"store"); put('<boolean name="on" value="false" />',P,"opening")
    # things to find
    subprocess.run("""python3 -c "from PIL import Image;Image.new('RGB',(800,600),(200,90,40)).save('zebra-beach.jpg')"; adb push zebra-beach.jpg /sdcard/Pictures/zebra-beach.jpg; echo hi > zebra-notes.txt; adb push zebra-notes.txt /sdcard/Download/zebra-notes.txt""",shell=True,capture_output=True)
    sh("content call --uri content://media --method scan_volume --arg external_primary"); 
    sh("content insert --uri 'content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=me&account_type=LOCAL' --bind account_name:s:me --bind account_type:s:LOCAL --bind name:s:Mine --bind calendar_displayName:s:Mine --bind calendar_access_level:i:700 --bind ownerAccount:s:me --bind visible:i:1 --bind sync_events:i:1")
    t=int((time.time()+86400)*1000)
    sh(f"content insert --uri content://com.android.calendar/events --bind calendar_id:i:1 --bind title:s:'Zebra lunch with Maisie' --bind dtstart:l:{t} --bind dtend:l:{t+3600000} --bind eventTimezone:s:UTC")
    sh("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:")
    for b in ("mimetype:s:vnd.android.cursor.item/name --bind data1:s:'Maisie Zebra'","mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:07700900123 --bind data2:i:2","mimetype:s:vnd.android.cursor.item/contact_event --bind data1:s:1990-"+datetime.datetime.utcnow().strftime("%m-%d")+" --bind data2:i:3"):
        sh("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind "+b)
    sh("content insert --uri content://sms/inbox --bind address:s:07700900123 --bind body:s:'Seen the zebra yet?' --bind date:l:%d"%(time.time()*1000))
    R("seeded", "events",sh("content query --uri content://com.android.calendar/events --projection title").strip()[-60:],"| sms",sh("content query --uri content://sms --projection body").strip()[-50:],"| contact data",len(sh("content query --uri content://com.android.contacts/data --projection data1").splitlines()))
    put('<string name="list">[{&quot;id&quot;:&quot;a1&quot;,&quot;type&quot;:&quot;SONARR&quot;,&quot;name&quot;:&quot;My Sonarr&quot;,&quot;local&quot;:&quot;http://10.0.2.2:8989&quot;,&quot;key&quot;:&quot;SECRETKEY123&quot;}]</string>',"com.wellsey.rudder","services")
    for p in ids.values():
        if p!=P and p not in WEB: put('<boolean name="on" value="false" />',p,"opening"); sh(f"monkey -p {p} -c android.intent.category.LAUNCHER 1"); time.sleep(3)
    sh("input keyevent 3"); dead=[p for p in ids.values() if p!=P and p not in WEB and not sh("pidof "+p).strip()]; R("not running after first open:",dead)
    R("rudder locked its list:", "locked" in pref("com.wellsey.rudder","services"), "plain left:", "SECRETKEY" in pref("com.wellsey.rudder","services"))
def guard():
    for p in ("com.wellsey.natter","com.wellsey001.snippy"): R("shell asking",p,":",sh(f"su 2000 content call --uri content://{p}.suite --method crashes 2>&1").strip()[:160].replace(chr(10)," "))
def backup():
    ko(); waitfor("My apps"); tap2("Toolbox"); shot(1); ko("backup"); waitfor("Server address",8)
    for lab,val in (("Server address","10.0.2.2"),("Shared folder","backups/phone"),("Username","tester"),("Password","pw12345"),("Backup passphrase","correcthorse")):
        if not tap(lab,tries=3): down(); tap(lab,tries=3)
        sh(f"input text {val}"); sh("input keyevent 4"); time.sleep(1.5)
    down(); tap2("Connect"); R("connected:",waitfor("Back up now",20)); R(texts()[:12]) if not has("Back up now") else None
    tap2("Back up now"); ok=waitfor("Saved ",60); R("backup:",[a for a in texts() if "Saved" in a or "reach" in a]); shot(2)
    R("on server:",subprocess.run("sudo find /srv/backups -type f -printf '%P %s\\n'; sudo grep -rl SECRETKEY123 /srv/backups | wc -l",shell=True,capture_output=True,text=True).stdout.strip())
def restore():
    sh("pm clear com.wellsey.rudder"); put('<boolean name="on" value="true" />',"com.wellsey.sundial","opening"); sh("am force-stop com.wellsey.sundial"); sh("pm uninstall com.wellsey.folio")
    subprocess.run("adb install -g Folio-For-Android.apk",shell=True,capture_output=True)
    R("before restore, rudder services:", "locked" in pref("com.wellsey.rudder","services"))
    ko("backup"); down(); tap2("Open"); ok=waitfor("Put back",40); shot(3); tap2("Put back",last=True); waitfor("Put back ",5); 
    for _ in range(40):
        if has("Put back Ad") or has("Nothing was") or has("Not done"): break
        time.sleep(3)
    R("restore:",[a for a in texts() if "Put back " in a or "Not done" in a or "damaged" in a]); shot(4)
    for p in ("com.wellsey.rudder","com.wellsey.sundial","com.wellsey.folio"): sh(f"monkey -p {p} -c android.intent.category.LAUNCHER 1"); time.sleep(6)
    R("rudder after:", "locked" in pref("com.wellsey.rudder","services"), "plain left:", "SECRETKEY" in pref("com.wellsey.rudder","services"),"| sundial animation back off:",'value="false"' in pref("com.wellsey.sundial","opening"),"| folio off:",'value="false"' in pref("com.wellsey.folio","opening"))
    sh("am start -n com.wellsey.rudder/.MainActivity"); time.sleep(5); tap("Settings",tries=2); time.sleep(3); R("rudder shows:",[a for a in texts() if "onarr" in a][:3]); shot(5)
def search():
    ko("search"); time.sleep(2); sh("input text zebra"); time.sleep(12); R("search:",texts()); shot(6)
    sh("input keyevent 4"); time.sleep(1)
    if tap("Zebra lunch with Maisie",tries=2): time.sleep(5); R("opened:",sh("dumpsys activity activities | grep -m1 topResumedActivity").strip()[-70:])
def look():
    ko("look"); tap2("Dark"); tap2("Violet"); time.sleep(6); shot(7); ms=[]
    for i,p in enumerate(("com.wellsey.burrow","com.wellsey.natter","com.wellsey.sundial","com.wellsey.stillon","com.wellsey.bants","com.wellsey.deadletter")):
        sh(f"monkey -p {p} -c android.intent.category.LAUNCHER 1"); time.sleep(6); shot(8+i)
def crash():
    sh("am start -n com.wellsey.folio/.MainActivity"); time.sleep(3); sh("am crash com.wellsey.folio"); time.sleep(3); ko("problems"); time.sleep(6); R("problems:",texts()[:14]); shot(14)
def gig():
    d=(datetime.date.today()+datetime.timedelta(days=40)).isoformat(); s=int((time.time()+5*86400)*1000)
    sh(f"am start -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d 'sundial://add?title=The%20Beths&date={d}&time=19:30&where=Tramshed&sale={s}'"); time.sleep(5); R("gig:",texts()); shot(15); tap2("Add"); time.sleep(2)
    R("calendar now:",re.findall(r"title=([^\r\n]*)",sh("content query --uri content://com.android.calendar/events --projection title"))); 
def call():
    sh("cmd role add-role-holder android.app.role.DIALER com.wellsey.natter"); put('<boolean name="show_plans" value="true" />',"com.wellsey.natter","settings"); sh("am force-stop com.wellsey.natter"); sh("am broadcast -n com.wellsey.natter/.data.BirthdayReceiver -a com.wellsey.natter.BIRTHDAYS"); time.sleep(6)
    R("birthday:",re.findall(r"android\.title=String \((It[^)]*)\)",sh("dumpsys notification --noredact")))
    subprocess.run("adb emu gsm call 07700900123",shell=True,capture_output=True); time.sleep(8); R("ringing:",texts()[:10]); shot(16); subprocess.run("adb emu gsm cancel 07700900123",shell=True,capture_output=True)
def hold(x,y): sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(2)
def share():
    # through Glimpse, the way you'd do it
    for k,item in enumerate(("Make a video in Snippy","Edit in Tinto")):
        sh("am force-stop com.wellsey.glimpse"); sh("monkey -p com.wellsey.glimpse -c android.intent.category.LAUNCHER 1"); time.sleep(9)
        hold(150,620); R("glimpse:",texts()[:8]); tap2("More",tries=2); R("menu:",texts()[:12]); shot(17+k); tap2(item,tries=2); time.sleep(16); R(item,sh("dumpsys activity activities | grep -m1 topResumedActivity").strip()[-60:],texts()[:10]); shot(19+k)
def burrow():
    sh("am force-stop com.wellsey.burrow"); sh("monkey -p com.wellsey.burrow -c android.intent.category.LAUNCHER 1"); time.sleep(6); tap2("Pictures"); m=[q for q in nodes() if q[0]=="zebra-beach.jpg"]
    if not m: R("burrow list:",texts()); return
    hold(m[0][1],m[0][2]); tap2("More"); R("burrow menu:",texts()); shot(21)
def night():
    sh("am force-stop com.wellsey.knockoff"); ko(); sh("input keyevent 3"); sh("settings put global auto_time 0"); sh("dumpsys battery set ac 1"); sh("date 122102302026.00"); time.sleep(2); sh("input keyevent 223"); time.sleep(2)
    d=sh("dumpsys jobscheduler"); ids_=sorted(set(re.findall(r"JOB #u0a\d+/(\d+):[^\n]*com.wellsey.knockoff",d))); R("jobs",ids_,"now",sh("date").strip())
    for _ in range(3):
        for i in ids_: sh(f"cmd jobscheduler run -f com.wellsey.knockoff {i}")
        time.sleep(25)
        if "lastNight" in pref(P,"store"): break
        d=sh("dumpsys jobscheduler"); ids_=sorted(set(re.findall(r"JOB #u0a\d+/(\d+):[^\n]*com.wellsey.knockoff",d)))
    R("night:",re.findall(r'lastNight">([^<]*)',pref(P,"store"))); R("on server:",subprocess.run("sudo find /srv/backups -type f -printf '%f %s\\n'",shell=True,capture_output=True,text=True).stdout.strip())
    sh("input keyevent 224"); sh("input keyevent 82"); ko("night"); shot(9); R(texts())
for f in (setup,backup,restore,night): step(f)
print("CRASH",sh("logcat -d -b crash")[-3500:])
