# A pretend Sonarr (8989) and Radarr (7878) with made-up shows and films, for screenshots.
import json, threading, datetime, io, random
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from PIL import Image, ImageDraw, ImageFont
now = datetime.datetime.now(datetime.UTC).replace(tzinfo=None).replace(microsecond=0)
def iso(dt): return dt.strftime("%Y-%m-%dT%H:%M:%SZ")
COL = ["#1D9E75","#D85A30","#378ADD","#7F77DD","#D4537E","#BA7517","#0F6E56","#993556","#185FA5","#3B6D11","#854F0B","#534AB7"]
SHOWS = [("Harbour Lights",2019,"BBC"),("The Long Field",2021,"Channel 4"),("Signal Hill",2023,"Netflix"),("Paper Kites",2018,"HBO"),
         ("Night Ferry",2024,"Apple TV+"),("Copper Street",2020,"ITV"),("Orbit Kitchen",2022,"Disney+"),("Low Tide",2017,"Sky")]
FILMS = [("The Glass Orchard",2023,"A24"),("Northbound",2021,"Focus"),("Small Hours",2024,"Neon"),("Lantern Bay",2022,"Pixar"),
         ("Second Summit",2019,"Warner"),("Quiet Engine",2025,"Universal")]
def font(sz):
    try: return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", sz)
    except: return ImageFont.load_default()
def art(name, w, h, i):
    im = Image.new("RGB",(w,h),COL[i%len(COL)]); d = ImageDraw.Draw(im)
    r = random.Random(i)
    for k in range(6):
        x,y,rr=r.randint(0,w),r.randint(0,h),r.randint(w//6,w//2); d.ellipse([x-rr,y-rr,x+rr,y+rr], outline=(255,255,255), width=3)
    words = name.split(); y = h-30-38*len(words)
    for wd in words: d.text((18,y), wd, fill="white", font=font(32 if w<500 else 56)); y += 38 if w<500 else 64
    b = io.BytesIO(); im.save(b,"PNG"); return b.getvalue()
def imgs(port, kind, i):
    return [{"coverType":"poster","remoteUrl":f"http://10.0.2.2:{port}/img/p{kind}{i}.png"},{"coverType":"fanart","remoteUrl":f"http://10.0.2.2:{port}/img/f{kind}{i}.png"}]
series=[]
for i,(t,y,n) in enumerate(SHOWS):
    eps = 8 + i % 3 * 2; have = eps - (i % 4)
    series.append({"id":i+1,"title":t,"year":y,"network":n,"status":"continuing" if i%2==0 else "ended","monitored":True,
      "overview":f"{t} follows a small crew through a strange year. Made-up show for testing.","images":imgs(8989,"s",i),
      "statistics":{"episodeFileCount":have*2,"episodeCount":eps*2,"sizeOnDisk":(i+3)*7_300_000_000},"added":iso(now-datetime.timedelta(days=i*3+1)),
      "runtime":45,"certification":"15","path":f"/tv/{t}","tvdbId":1000+i,
      "seasons":[{"seasonNumber":s,"monitored":True,"statistics":{"episodeFileCount":have if s==2 else eps,"episodeCount":eps}} for s in (1,2)]})
movies=[]
for i,(t,y,st) in enumerate(FILMS):
    movies.append({"id":i+1,"title":t,"year":y,"studio":st,"status":"released","monitored":True,"hasFile":i!=2,"sizeOnDisk":(i+2)*4_100_000_000,
      "overview":f"{t}: a made-up film for testing.","images":imgs(7878,"m",i),"added":iso(now-datetime.timedelta(days=i*2+2)),"runtime":104,"certification":"12A",
      "path":f"/movies/{t}","tmdbId":2000+i,"digitalRelease":iso(now+datetime.timedelta(days=3)) if i==5 else None})
def episodes(sid):
    s=series[sid-1]; out=[]; n=s["seasons"][0]["statistics"]["episodeCount"]; have=s["seasons"][1]["statistics"]["episodeFileCount"]
    for se in (1,2):
        for e in range(1,n+1):
            got = se==1 or e<=have
            out.append({"id":sid*1000+se*100+e,"seriesId":sid,"seasonNumber":se,"episodeNumber":e,"title":f"Chapter {e}","airDateUtc":iso(now-datetime.timedelta(days=(2-se)*300+(n-e)*7)),
              "hasFile":got,"monitored":True,"overview":"","episodeFileId":sid*1000+se*100+e if got else 0})
    return out
def calendar():
    out=[]
    for k,(sid,days,h) in enumerate([(1,0,21),(3,1,20),(5,2,22),(2,4,21),(7,6,19)]):
        s=series[sid-1]; out.append({"seriesId":sid,"series":s,"seasonNumber":2,"episodeNumber":9+k,"title":f"Chapter {9+k}",
          "airDateUtc":iso(now.replace(hour=h,minute=0,second=0)+datetime.timedelta(days=days)),"hasFile":k==0})
    return out
def queue(tv):
    if tv: return {"records":[
        {"id":11,"seriesId":3,"series":series[2],"episode":{"seasonNumber":2,"episodeNumber":7,"title":"Chapter 7"},"title":"Signal.Hill.S02E07.1080p.WEB","size":2.6e9,"sizeleft":1.1e9,"timeleft":"00:12:40","status":"downloading","trackedDownloadState":"downloading","trackedDownloadStatus":"ok","downloadClient":"qBittorrent","downloadId":"a1"},
        {"id":12,"seriesId":6,"series":series[5],"episode":{"seasonNumber":2,"episodeNumber":4,"title":"Chapter 4"},"title":"Copper.Street.S02E04.720p","size":1.2e9,"sizeleft":0,"timeleft":"","status":"completed","trackedDownloadState":"importPending","trackedDownloadStatus":"warning","statusMessages":[{"title":"x","messages":["No files found are eligible for import"]}],"downloadClient":"qBittorrent","downloadId":"a2"}]}
    return {"records":[{"id":21,"movieId":3,"movie":movies[2],"title":"Small.Hours.2024.2160p","size":18e9,"sizeleft":6.5e9,"timeleft":"00:41:10","status":"downloading","trackedDownloadState":"downloading","trackedDownloadStatus":"ok","downloadClient":"qBittorrent","downloadId":"b1"}]}
cache={}
class H(BaseHTTPRequestHandler):
    def log_message(self,*a): pass
    def send(self, obj, ctype="application/json"):
        b = obj if isinstance(obj,bytes) else json.dumps(obj).encode()
        self.send_response(200); self.send_header("Content-Type",ctype); self.send_header("Content-Length",str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_GET(self):
        tv = self.server.server_port==8989; p=self.path.split("?")[0]; q=self.path.partition("?")[2]
        if p.startswith("/img/"):
            n=p[5:-4]
            if n not in cache:
                kind,idx=n[1],int(n[2:]); name=(SHOWS if kind=="s" else FILMS)[idx][0]
                cache[n]=art(name,300,450,idx+(0 if kind=="s" else 5)) if n[0]=="p" else art(name,960,540,idx+(0 if kind=="s" else 5))
            return self.send(cache[n],"image/png")
        if p.endswith("/system/status"): return self.send({"version":"4.0.11" if tv else "5.14.0"})
        if p=="/api/v3/series": return self.send(series)
        if p=="/api/v3/movie": return self.send(movies)
        if p.startswith("/api/v3/series/"): return self.send(series[int(p.split("/")[-1])-1])
        if p=="/api/v3/calendar": return self.send(calendar() if tv else [m for m in movies if m["digitalRelease"]])
        if p=="/api/v3/queue": return self.send(queue(tv))
        if p=="/api/v3/episode": return self.send(episodes(int(q.split("seriesId=")[1].split("&")[0])))
        if p=="/api/v3/episodefile": return self.send([{"id":e["episodeFileId"],"size":1_400_000_000,"quality":{"quality":{"name":"WEBDL-1080p"}}} for e in episodes(int(q.split("seriesId=")[1].split("&")[0])) if e["hasFile"]])
        if p.endswith("/health"): return self.send([])
        if p.endswith("/diskspace"): return self.send([{"path":"/data","freeSpace":2.9e12,"totalSpace":10e12}])
        if p.endswith("/rootfolder"): return self.send([{"path":"/tv" if tv else "/movies","freeSpace":2.9e12}])
        if p.endswith("/qualityprofile"): return self.send([{"id":1,"name":"HD-1080p"}])
        if "history" in p: return self.send({"records":[]} if "since" not in p else [])
        return self.send([])
    def do_POST(self): self.send({})
    do_PUT=do_POST
for port in (8989,7878):
    threading.Thread(target=ThreadingHTTPServer(("0.0.0.0",port),H).serve_forever,daemon=True).start()
print("fake servers up", flush=True)
threading.Event().wait()
