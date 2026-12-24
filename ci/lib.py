"""כלי בדיקה משותפים: adb, uiautomator, מקשים, הקלדה דרך מקלדת הבדיקה, והשוואת נתונים לפני ואחרי עדכון."""
import subprocess, sys, time, re, os, sqlite3
import xml.etree.ElementTree as ET
API = int(sys.argv[1])
OLD, NEW, KIT = 'apks/old.apk', 'apks/new.apk', 'apks/kit.apk'
K = 'com.sec.jewishcalendar'
fails = []
os.makedirs('out', exist_ok=True)
UP, DOWN, LEFT, RIGHT, CENTER, BACK, HOME, MENU, STAR, POUND, DEL = 19, 20, 21, 22, 23, 4, 3, 82, 17, 18, 67
def adb(*a, t=90):
    try:
        r = subprocess.run(['adb', *a], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode('utf-8', 'replace').replace('\r', '')
    except subprocess.TimeoutExpired: return 'TIMEOUT'
def sh(c, t=90): return adb('shell', c, t=t)
def say(*a): print(*a, flush=True)
def shot(n):
    sh('screencap -p /data/local/tmp/s.png'); adb('pull', '/data/local/tmp/s.png', 'out/%s.png' % n)
def check(name, got, want=True):
    ok = got == want
    say(('PASS ' if ok else 'FAIL ') + name + ' | ' + repr(got)[:300] + ('' if ok else ' WANT ' + repr(want)[:300]))
    if not ok:
        fails.append(name); shot('fail%d' % len(fails)); say('    screen:', texts())
    return ok
def nodes():
    for _ in range(6):
        sh('rm -f /data/local/tmp/u.xml; uiautomator dump /data/local/tmp/u.xml')
        x = subprocess.run(['adb', 'exec-out' if API >= 21 else 'shell', 'cat', '/data/local/tmp/u.xml'], capture_output=True).stdout.replace(b'\r\n', b'\n')
        try: return list(ET.fromstring(x).iter('node'))
        except ET.ParseError: time.sleep(1.5)
    return []
def tx(n): return n.get('text') or n.get('content-desc') or ''
def texts(): return [tx(n) for n in nodes() if tx(n)]
def match(s, q, exact): return s == q if exact else q in s
def find(q, exact=False, ns=None):
    for n in (nodes() if ns is None else ns):
        if match(tx(n), q, exact): return n
def has(q, exact=False, t=8):
    end = time.time() + t
    while True:
        if find(q, exact) is not None: return True
        if time.time() > end: return False
        time.sleep(1)
def gone(q, exact=False, t=6):
    end = time.time() + t
    while time.time() < end:
        if find(q, exact) is None: return True
        time.sleep(1)
    return False
def mid(n):
    a = list(map(int, re.findall(r'-?\d+', n.get('bounds')))); return (a[0] + a[2]) // 2, (a[1] + a[3]) // 2
def tapn(n, w=1.5): sh('input tap %d %d' % mid(n)); time.sleep(w)
W = H = 0
def size():
    global W, H
    W, H = map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1])
def swipe(up=True):
    a, b = (H * 3 // 4, H * 2 // 5) if up else (H * 2 // 5, H * 3 // 4)
    sh('input swipe %d %d %d %d 500' % (W // 2, a, W // 2, b)); time.sleep(1.2)
def scroll_to(q, exact=False, n=25):
    for _ in range(n):
        x = find(q, exact)
        if x is not None:
            y = mid(x)[1]
            if y < H * 0.93: return x
        swipe()
def tap(q, exact=False, scroll=False, w=1.5):
    n = scroll_to(q, exact) if scroll else (find(q, exact) if has(q, exact) else None)
    if n is None: check('found: ' + q, False); return False
    tapn(n, w); return True
def key(*k, w=0.6):
    for c in k: sh('input keyevent %d' % c); time.sleep(w)
def focused():
    for n in nodes():
        if n.get('focused') == 'true': return n
def ftext():
    n = focused(); return None if n is None else ' '.join(tx(x) for x in n.iter('node') if tx(x))
def hold(code=158, sec=2.0):
    """החזקת מקש אמיתית (חזרות של המערכת): 158 = חזרה."""
    d = sh('ls /dev/input').split(); e = lambda v: '; '.join('sendevent /dev/input/%s 1 %d %d; sendevent /dev/input/%s 0 0 0' % (x, code, v, x) for x in d if x.startswith('event'))
    sh(e(1)); time.sleep(sec); sh(e(0)); time.sleep(1.5)
def keys_to(q, code=DOWN, n=15):
    """הולך במקשים עד שהמיקוד על q."""
    for _ in range(n):
        if q in (ftext() or ''): return True
        key(code)
    return q in (ftext() or '')
def pick(q, code=DOWN):
    """בחירה במקשים ברשימה פתוחה (באנדרואיד חדש - בנגיעה)."""
    if API >= 21: return tap(q, scroll=True)
    ok = keys_to(q, code)
    if not ok: check('keys reach: ' + q, False); return False
    key(CENTER, w=1.5); return True
def kit(back=None):
    if back is None:
        sh('ime enable %s/il.ozerishi.testkit.Kime' % K); say('  ime:', sh('ime set %s/il.ozerishi.testkit.Kime' % K).strip()[-60:]); time.sleep(3)
    else: say('  ', sh('am broadcast -n %s/il.ozerishi.testkit.Cmd --ez back %s' % (K, 'true' if back else 'false')).strip()[-60:])
def write(s):
    r = sh("am broadcast -n %s/il.ozerishi.testkit.Cmd --es t '%s'" % (K, s))
    if 'ic=true' not in r: say('  write?', r.strip()[-80:])
    time.sleep(0.8)
def install(f, pkg=None):
    o = adb('install', '-r', *(['-g'] if API >= 23 else []), f, t=300)
    say('  install', f, o.strip()[-60:], version(pkg) if pkg else ''); time.sleep(3)
    return 'Success' in o
def version(p):
    m = re.search(r'versionName=(\S+)', sh('dumpsys package ' + p)); return m.group(1) if m else None
def pull(remote, local):
    adb('pull', remote, 'out/' + local); return 'out/' + local
def rows(db, q):
    c = sqlite3.connect(db); r = c.execute(q).fetchall(); c.close(); return r
def prefs(pkg, name):
    s = sh('cat /data/data/%s/shared_prefs/%s.xml' % (pkg, name))
    try: return {e.get('name'): (e.get('value') if e.get('value') is not None else e.text) for e in ET.fromstring(s[s.index('<'):])}
    except Exception as e: say('  prefs?', e, s[:200]); return {}
def clock(s):
    d, h = s.split(); y, m, dd = d.split('-'); HH, M, S = h.split(':')
    sh('date -s %s%s%s.%s%s%s' % (y, m, dd, HH, M, S)) if API < 23 else sh('date %s%s%s%s%s.%s' % (m, dd, HH, M, y, S))
    if API >= 23: sh('am broadcast -a android.intent.action.TIME_SET')
    time.sleep(3); say('  clock', sh('date').strip())
def launch(p, a='.MainActivity', w=3):
    sh('am start -f 0x10008000 -n %s/%s%s' % (p, a, ' --ez remindSeen true' if 'luach' in p else ''))
    for _ in range(20):
        time.sleep(0.7)
        if p in (re.search(r'mCurrentFocus=.*', sh('dumpsys window windows' if API < 29 else 'dumpsys window')) or [''])[0]: break
    else: say('  ? no focus on', p)
    time.sleep(w)
def top():
    s = sh('dumpsys activity activities'); m = re.search(r'(?:mResumedActivity|ResumedActivity|mFocusedActivity)[:=]\s*ActivityRecord\{\S+ (?:u\d+ )?(\S+)', s); return m.group(1) if m else None
def shade(q):
    for i in range(4):
        sh('cmd statusbar expand-notifications' if API >= 24 else 'service call statusbar 1') if i < 2 else sh('input swipe 100 2 100 %d 400' % (H * 3 // 4)); time.sleep(2)
        if find(q) is not None: return
def start():
    adb('root'); time.sleep(4); adb('wait-for-device')
    sh('settings put global auto_time 0; settings put system screen_off_timeout 1800000; settings put global stay_on_while_plugged_in 3; settings put global hide_error_dialogs 1; settings put global window_animation_scale 0; settings put global transition_animation_scale 0')
    key(MENU); sh('wm dismiss-keyguard'); size()
    say('api', sh('getprop ro.build.version.sdk').strip(), W, H, sh('wm density').strip())
def finish(pkg):
    c = [l for l in sh('logcat -d').split('\n') if ('Process: ' + pkg) in l or ('ANR in ' + pkg) in l]
    check('no crash', c, [])
    if c: open('out/logcat.txt', 'w').write(sh('logcat -d -v time'))
    subprocess.run("montage out/*.png -resize 300x -geometry +6+6 -tile 6x -label '%t' -quality 60 out/sheet.jpg", shell=True)
    if os.path.exists('out/sheet.jpg'):
        import base64
        b = base64.b64encode(open('out/sheet.jpg', 'rb').read()).decode()
        for i in range(0, len(b), 8000): say('SHEET ' + b[i:i + 8000])
    say('RESULT', 'FAILED ' + str(fails) if fails else 'ALL PASSED'); sys.exit(1 if fails else 0)
