from lib import *
import wave, struct, math
P = 'il.ozerishi.recorder'; PART = sys.argv[2]
start(); install(KIT); kit()
D = '/sdcard/Ozer/recordings'
def files(): return sorted(l for l in sh('ls -l %s 2>/dev/null' % D).split('\n') if '.m4a' in l or '.wav' in l)
def mstore(): return sorted(l.split('_display_name=')[1].strip() for l in sh('content query --uri content://media/external/audio/media --projection _display_name:relative_path:_size').split('\n') if 'Ozer/' in l) if API >= 29 else []
def rlog(): return sh('cat /sdcard/Android/data/%s/files/log.txt' % P)
def record(sec=4, mark=False):
    if API < 21:  # uiautomator cannot read a screen whose timer keeps moving: go by the app's log and files
        launch(P); a = len(rlog()); f0 = set(files()); key(12, w=4); shot('rec-on')
        check('recording', 'הקלטה התחילה' in rlog()[a:])
        if mark: key(STAR, w=1); key(12, w=2); check('paused', has('מושהה')); shot('rec-paused'); time.sleep(3); key(12, w=1)
        time.sleep(sec); key(POUND, w=4); shot('rec'); l = rlog()[a:].strip(); say('  ', l); say('  ', files()); say('  meta', meta()[:300])
        return 'הקלטה נשמרה' in l and len(set(files()) - f0) == 1 and has('נשמר')
    launch(P); key(12, w=2)
    if not has('● מקליט'): say('  not recording:', texts()[:14]); say('\n'.join([l for l in sh('logcat -d -v time').split('\n') if re.search(r'OzerRecorder|MediaRecorder|StagefrightRecorder|AudioRecord|AudioFlinger|AudioSource|AACEnc|MPEG4Writer|OMX|audio_hw', l)][-30:])); say(sh('cat /sdcard/Android/data/%s/files/log.txt' % P)[-900:]); key(12, w=3)
    check('recording', has('● מקליט'))
    if mark: time.sleep(1); key(STAR); key(12, w=1.5); check('paused', has('מושהה')); key(12, w=1)
    time.sleep(sec); key(POUND, w=4); shot('rec'); return has('נשמר')
def wav(p, sec=2):
    w = wave.open(p, 'w'); w.setparams((1, 2, 8000, 0, 'NONE', '')); w.writeframes(b''.join(struct.pack('<h', int(8000 * math.sin(i / 5))) for i in range(8000 * sec))); w.close()
def meta(): return sh('cat /data/data/%s/files/meta.json' % P)
def openlist(which=None):
    launch(P)
    for _ in range(3):
        key(7, w=3)
        if has('מקשים: אישור', t=6) or has('ההקלטות', t=3): break
    if which: tap(which); has('מקשים: אישור', t=10); time.sleep(1)
def settings(): launch(P); key(MENU, w=1.5); pick('הגדרות'); time.sleep(1)

def lowrate():
    # goldfish 4.4 microphone: hardware rate 8000, so AudioFlinger refuses anything above 16000
    if API < 21: settings(); tap('איכות AAC', scroll=True); pick('חסכונית'); time.sleep(1); say('  quality', prefs(P, 'recorder').get('quality'))

if PART == 'update':
    install(OLD, P); check('old version', version(P), 'v1.4'); lowrate()
    check('recorded', record(mark=True)); time.sleep(2); check('recorded again', record())
    openlist(); shot('1-old-list'); say('  ', texts())
    key(MENU, w=1.5)
    if find('שינוי שם') is None: r = [n for n in nodes() if 'הקלטה' in tx(n)]; tapn(r[-1]) if r else None; key(MENU, w=1.5)
    if pick('שינוי שם'):
        key(*([DEL] * 40), w=0.05); write('פגישה'); time.sleep(1); b = [n for n in nodes() if tx(n) in ('אישור', 'שמירה', 'המשך')]; tapn(b[0]) if b else say('  no ok', texts())
    settings(); tap('איכות AAC', scroll=True); pick('גבוהה'); tap('ערכת צבע', scroll=True); o = [x for x in nodes() if tx(x).startswith('○')]; tapn(o[-1]) if o else None
    openlist(); shot('2-old-list')
    fa, ma, pa, sa = files(), meta(), prefs(P, 'recorder'), mstore(); say('  files', fa, sa); say('  prefs', pa); say('  meta', ma[:300])
    check('two recordings before', len(fa) or len(sa), 2)
    check('install over', install(NEW, P)); check('new version', version(P), 'v1.5')
    openlist(); shot('3-hub'); say('  ', texts()); check('hub', (has('הקלטות מהמכשיר'), has('הקלטות שיחה')), (True, True)); check('count', has('2 הקלטות'))
    tap('הקלטות מהמכשיר'); time.sleep(3); shot('4-device'); say('  ', texts()); check('renamed one listed', has('פגישה')); check('auto name', has('הקלטה '))
    fb, mb, pb, sb = files(), meta(), prefs(P, 'recorder'), mstore(); check('files identical', (fb, sb), (fa, sa)); check('bookmarks kept', mb, ma)
    ch = {k: (v, pb.get(k)) for k, v in pa.items() if pb.get(k) != v}; say('  changed', ch); check('settings kept', [k for k in ch if 'update' not in k], [])
    tap('פגישה'); time.sleep(1); shot('5-play'); check('plays', has(' / ') or has('השהיה')); finish(P)

install(NEW, P); check('version', version(P), 'v1.5')
if PART == 'main':
    lowrate(); check('record, bookmark, pause, resume, save', record(mark=True)); record(2)
    openlist(); shot('1-hub'); say('  focus', ftext()); check('focus on first button', 'הקלטות מהמכשיר' in (ftext() or ''))
    key(DOWN); check('arrow to calls', 'הקלטות שיחה' in (ftext() or '')); key(UP); key(CENTER, w=3); has('מקשים: אישור', t=10); shot('2-device'); t = texts(); say('  ', t)
    check('rows: hebrew date and name', [any('תשפ' in x for x in t), any('הקלטה 2' in x for x in t), any('הקלטה 1' in x for x in t)], [True] * 3)
    key(CENTER, w=1) if API < 21 else tap('הקלטה 2'); shot('3-play'); check('player', has(' / ')); key(POUND, w=1)
    keys_to('הקלטה 2', DOWN, 8) or keys_to('הקלטה 2', UP, 8); key(MENU, w=1.5); shot('4-actions'); pick('פרטים'); shot('4-details'); check('details', has('משך')); key(BACK)
    keys_to('הקלטה 2', DOWN, 8) or keys_to('הקלטה 2', UP, 8); key(MENU, w=1.5); pick('מחיקה'); time.sleep(1); b = [n for n in nodes() if tx(n) == 'מחק']; tapn(b[0]) if b else check('confirm', False); time.sleep(2)
    check('one left', has('(1)')); key(BACK, w=2); check('back to hub', has('הקלטה אחת')); shot('5-hub-after')
    settings(); tap('תאריך ברשימת', scroll=True); pick('לועזי'); openlist('הקלטות מהמכשיר'); shot('6-greg'); check('gregorian', any(re.search(r'\d\d\.\d\d\.20\d\d', x) for x in texts()))
    settings(); tap('אודות', scroll=True); time.sleep(1); shot('7-about'); check('about window', has('אודות - מקליט קול')); check('version in about', has('גרסה v1.5')); check('no repo link', find('github'), None); key(BACK)
    tap('עדכון גרסה', scroll=True); time.sleep(6); shot('8-update'); say('  update:', texts()[-5:]); key(BACK)
    sh('am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:' + P); time.sleep(3); shot('9-icon')
if PART == 'calls':
    num = '0545678950'
    say('  ', sh('content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:test --bind account_name:s:test'))
    q = sh('content query --uri content://com.android.contacts/raw_contacts --projection _id'); say('  ', q.strip()); i = (re.findall(r'_id=(\d+)', q) or ['1'])[-1]
    for m, v in (('name', 'דוגמה'), ('phone_v2', num)):
        say('  ', sh("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:%s --bind mimetype:s:vnd.android.cursor.item/%s --bind data1:s:'%s'%s" % (i, m, v, ' --bind data2:i:2' if m != 'name' else '')).strip())
    wav('d.wav'); sh('mkdir -p /sdcard/CallRecord /sdcard/MyCalls')
    adb('push', 'd.wav', '/sdcard/CallRecord/0501234567_20261221093000.wav'); adb('push', 'd.wav', '/sdcard/CallRecord/%s_20261220080000.wav' % num); adb('push', 'd.wav', '/sdcard/MyCalls/0529999999_20261219080000.wav')
    if API >= 29:
        for f in sh('find /sdcard/CallRecord /sdcard/MyCalls -name "*.wav"').split(): sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://' + f)
        sh('content call --uri content://media --method scan_volume --arg external_primary'); time.sleep(4)
    if API >= 23 and '--revoke' in sys.argv:
        for p in ('READ_EXTERNAL_STORAGE', 'WRITE_EXTERNAL_STORAGE', 'READ_MEDIA_AUDIO', 'READ_CONTACTS'): sh('pm revoke %s android.permission.%s' % (P, p))
    settings(); scroll_to('הקלטות של החייגן'); shot('1-settings'); say('  ', [t for t in texts() if 'חייגן' in t or 'שיחות' in t or 'תיקיות' in t])
    openlist('הקלטות שיחה'); time.sleep(3); shot('2-calls')
    for _ in range(3):
        g = [n for n in nodes() if (n.get('resource-id') or '').endswith('permission_allow_button') or tx(n) in ('Allow', 'ALLOW')]
        if not g: break
        say('  permission:', texts()); shot('2-perm'); tapn(g[0], 2)
    t = texts(); say('  ', t); shot('2-calls-after'); check('dialer recordings: contact and number', (has('דוגמה'), has('0501234567')), (True, True))
    if has('0501234567', t=1): tap('0501234567'); time.sleep(1); check('dialer recording plays', has(' / ')); shot('3-play'); key(POUND)
    settings(); tap('הקלטות של החייגן', scroll=True); shot('4-folder'); say('  ', texts()); pick('בחירת תיקייה בסייר'); time.sleep(3); shot('5-browse'); say('  ', texts())
    if API < 21:
        pick('MyCalls/'); shot('5-in'); pick('בחירת התיקייה הזו')
    else:
        x = scroll_to('MyCalls', n=6)
        if x is None: key(BACK); say('  system picker: folder not reached')
        else:
            tapn(x, 2); shot('5-in'); b = [n for n in nodes() if (tx(n).upper() in ('SELECT', 'USE THIS FOLDER') or tx(n).upper().startswith('ALLOW ACCESS'))]; tapn(b[0], 2) if b else say('  ?', texts()); a = [n for n in nodes() if tx(n).upper() == 'ALLOW']; tapn(a[0], 2) if a else None
    check('chosen folder shown', scroll_to('MyCalls') is not None); openlist('הקלטות שיחה'); time.sleep(2); shot('6-chosen'); check('only the chosen folder', (has('0529999999'), find('0501234567') is None), (True, True))
    if API >= 28:
        settings(); check('call recording: not available', has('x') or scroll_to('לא זמין באנדרואיד 9') is not None); finish(P)
    if API >= 23:
        for p in ('READ_EXTERNAL_STORAGE', 'WRITE_EXTERNAL_STORAGE', 'PROCESS_OUTGOING_CALLS', 'READ_PHONE_STATE'): sh('pm grant %s android.permission.%s' % (P, p))
    say('== call recording'); settings(); tap('הקלטת שיחות אוטומטית', scroll=True); time.sleep(1.5); shot('7-toggle'); say('  ', texts()); check('explanation', has('ניסיוני')); key(BACK)
    sh('dumpsys media.audio_flinger'); say('  source', prefs(P, 'recorder'))
    say('  incoming', adb('emu', 'gsm', 'call', num).strip()); time.sleep(5); say('  ', adb('emu', 'gsm', 'accept', num).strip()); time.sleep(1); key(5); time.sleep(4); shot('8-incall'); time.sleep(4); say('  ', adb('emu', 'gsm', 'cancel', num).strip()); time.sleep(5)
    c = sh('ls -l %s/calls' % D); say('  ', c); check('incoming call recorded under the contact', bool(re.search(r'דוגמה\. \d\d\.\d\d\.\d\d\.m4a', c)))
    say('  outgoing', sh('am start -a android.intent.action.CALL -d tel:0521112222').strip()); time.sleep(3); say('  ', adb('emu', 'gsm', 'list').strip()); adb('emu', 'gsm', 'accept', '0521112222'); time.sleep(7); shot('9-outgoing'); adb('emu', 'gsm', 'cancel', '0521112222'); time.sleep(5); key(HOME, w=2); say('  top', sh('dumpsys window windows | grep mCurrentFocus').strip())
    c = sh('ls -l %s/calls' % D); say('  ', c); check('outgoing call recorded under the number', '0521112222.' in c)
    say('  source', prefs(P, 'recorder').get('call_source')); say('  log', sh('tail -12 /sdcard/Ozer/*log*.txt'))
    openlist('הקלטות שיחה'); time.sleep(3); shot('10-calls'); t = texts(); say('  ', t); check('in the calls list', ('דוגמה' in str(t), '0521112222' in str(t)), (True, True))
    openlist('הקלטות מהמכשיר'); check('not in the device list', '0521112222' in str(texts()), False)
    say('== off by default'); 
finish(P)
