import subprocess,time,threading
def sh(c): return subprocess.run(["adb","shell",c],capture_output=True,text=True).stdout
subprocess.run("adb install -g ko.apk",shell=True)
sh("input keyevent 82"); time.sleep(2)
p="com.wellsey.knockoff"; c=sh(f"cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {p}").strip().split("\n")[-1]
sh(f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {c}")
t0=time.time()
for i in range(1,13):
    subprocess.run(f"adb exec-out screencap -p > r{i}.png",shell=True); print("RUDDER shot",i,round(time.time()-t0,2))
time.sleep(4); subprocess.run("adb exec-out screencap -p > r13.png",shell=True)
print("RUDDER alive:",bool(sh("pidof "+p).strip()),"| crash:",sh("logcat -d -b crash")[-800:])
from PIL import Image
for i in range(1,14): Image.open(f"r{i}.png").convert("RGB").resize((360,800)).save(f"s{i}.jpg",quality=70)
