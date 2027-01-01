#!/usr/bin/env python3
"""The emulator lab: real cleanups on an Android 10 Go emulator, and a look at what is gone and what is still there.

Run by .github/workflows/lab.yml. Parts (comma list in PARTS): look, setup, clean, own, leave, early, odd, slow, idle, browsers, launcher.
Everything is written to out/: results.txt, the app's own reports, pictures and short films.
"""
import http.server, os, re, subprocess, sys, threading, time, urllib.parse
from PIL import Image

OUT = 'out'
APP = 'com.tj.optimized'
ME = f'{APP}/{APP}.PressService'
ONE, TWO, THREE = [f'{APP}.lab.{n}' for n in ('one', 'two', 'three')]
HELPER = f'{THREE}/{APP}.lab.Helper'
GROUND = (0x0C, 0x11, 0x13)
os.makedirs(OUT, exist_ok=True)
lines, bad = [], []


def say(s=''):
    print(s, flush=True)
    lines.append(s)
    open(f'{OUT}/results.txt', 'w').write('\n'.join(lines) + '\n')


def check(name, ok, detail=''):
    say(f"{'PASS' if ok else 'FAIL'}  {name}  {detail}")
    if not ok:
        bad.append(name)


def adb(*a, timeout=60):
    try:
        r = subprocess.run(['adb', *a], capture_output=True, timeout=timeout)
        return (r.stdout + r.stderr).decode('utf8', 'replace').replace('\r', '')
    except subprocess.TimeoutExpired:
        return 'TIMEOUT'


def sh(c, timeout=60):
    return adb('shell', c, timeout=timeout)


def until(f, seconds=15, step=.25):
    end = time.time() + seconds
    while time.time() < end:
        v = f()
        if v:
            return v
        time.sleep(step)
    return None


# ------------------------------------------------------------------------------------------------ the tablet

def shot(name):
    p = f'{OUT}/{name}.png'
    with open(p, 'wb') as f:
        f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)
    return p


def ui():
    """Every text and button on the screen. Never during a cleanup: it switches other accessibility services off for a moment."""
    sh('uiautomator dump /sdcard/ui.xml')
    return sh('cat /sdcard/ui.xml; rm -f /sdcard/ui.xml')


def find(text, x=None):
    for a in ('text', 'content-desc'):
        m = re.search(rf'{a}="{text}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x or ui())
        if m:
            a, b, c, d = map(int, m.groups())
            return (a + c) // 2, (b + d) // 2
    return None


def tap(text, wait=1.2):
    p = until(lambda: find(text), 12, .5)
    if not p:
        say(f'      not on the screen: {text}')
        return False
    sh(f'input tap {p[0]} {p[1]}')
    time.sleep(wait)
    return True


def front():
    m = re.search(r'mCurrentFocus=Window\{\S+ \S+ ([^}]+)\}', sh('dumpsys window | grep mCurrentFocus'))
    return m.group(1) if m else ''


def covered():
    """Is Optimized's cover on the display?"""
    return bool(re.search(r'Window #\d+ Window\{\S+ u0 Optimized\}', sh('dumpsys window windows | grep "Window #"')))


def pid(p):
    return sh(f'pidof {p}').strip().split(' ')[0]


def stopped(p):
    m = re.search(r'User 0:.*?stopped=(\w+)', sh(f'dumpsys package {p}'))
    return bool(m) and m.group(1) == 'true'


def services():
    return sh('settings get secure enabled_accessibility_services').strip()


def helper_bound():
    """The running service of the other app that Android is connected to, by its number: the same number later means it never stopped."""
    d = sh('dumpsys activity services ' + HELPER.split('/')[0])
    for r in re.split(r'\n(?=\s*\* ServiceRecord\{)', d):
        m = re.match(r'\s*\* ServiceRecord\{(\w+) u0 [^}]*' + re.escape(HELPER.split('.')[-1]), r)
        if m and 'received=true' in r and 'ConnectionRecord' in r:
            return m.group(1)
    return None


def files(p, cache):
    """name -> checksum of everything an app keeps, or of what lies in its three cache folders."""
    three = [f'/data/data/{p}/cache', f'/data/data/{p}/code_cache', f'/sdcard/Android/data/{p}/cache']
    if cache:
        c = f"find {' '.join(three)} -type f"
    else:
        c = f"find /data/data/{p} /sdcard/Android/data/{p} \\( " + ' -o '.join(f"-path {t}" for t in three) + " \\) -prune -o -type f -print"
    s = sh(f"{c} 2>/dev/null | tr '\\n' '\\0' | xargs -0 -n 50 md5sum 2>/dev/null", timeout=120)
    return {l[34:]: l[:32] for l in s.splitlines() if re.match(r'^[0-9a-f]{32}  /', l)}


# ------------------------------------------------------------------------------------------------ the apps

def choose(cache=(), sleep=(), cache_not=(), installers=False, tune=(), wipe=()):
    """The owner's choice, as the app itself saves it."""
    sh(f'am force-stop {APP}')
    s = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
    for k, v in (('cache', cache), ('sleep', sleep), ('cache_not', cache_not), ('tune', tune)):
        s += f'<set name="{k}">' + ''.join(f'<string>{a}</string>' for a in v) + '</set>\n'
    for w in wipe:
        s += f'<boolean name="wipe_{w}" value="true" />\n'
    s += f'<boolean name="installers" value="{str(installers).lower()}" />\n</map>\n'
    open('/tmp/choice.xml', 'w').write(s)
    adb('push', '/tmp/choice.xml', '/data/local/tmp/choice.xml')
    d = f'/data/data/{APP}'
    sh(f'mkdir -p {d}/shared_prefs; cp /data/local/tmp/choice.xml {d}/shared_prefs/choice.xml; chown -R $(stat -c %u:%g {d}) {d}/shared_prefs; '
       f'chmod 771 {d}/shared_prefs; chmod 660 {d}/shared_prefs/choice.xml; restorecon -R {d}/shared_prefs')


def allow(usage=True, storage=True, service=True, helper=True, own=False):
    sh(f'appops set {APP} GET_USAGE_STATS {"allow" if usage else "default"}')
    for p in ('READ', 'WRITE'):
        sh(f'pm {"grant" if storage else "revoke"} {APP} android.permission.{p}_EXTERNAL_STORAGE')
    sh(f'pm {"grant" if own else "revoke"} {APP} android.permission.WRITE_SECURE_SETTINGS')
    s = ':'.join(([HELPER] if helper else []) + ([ME] if service else []))
    sh(f"settings put secure enabled_accessibility_services '{s}'; settings put secure accessibility_enabled {1 if s else 0}")
    time.sleep(1.5)


def fill(p, mb=6):
    sh('logcat -b main -b system -c')
    sh(f'am start -W --activity-clear-task -n {p}/{APP}.lab.Screen --ei fill {mb}')
    until(lambda: f'{p} filled {mb}' in sh('logcat -d -s lab'), 60, .5)


def rubbish():
    """Leftovers of every kind, and beside them things that only look like it."""
    sh('''cd /sdcard; rm -rf Android/data/com.gone.app Android/data/com.gone.music mtklog debuglogger Pictures/.thumbnails Download/* Documents/*
mkdir -p Android/data/com.gone.app/files Android/data/com.gone.music/files mtklog/mobilelog debuglogger/mobilelog/APLog_1 Pictures/.thumbnails Download Documents DCIM/Camera
for f in Android/data/com.gone.app/files/engine.bin mtklog/mobilelog/main_log debuglogger/mobilelog/APLog_1/main_log Download/old.tmp Documents/Thumbs.db Pictures/.thumbnails/999999.jpg; do head -c 400000 /dev/urandom > $f; done
for f in Android/data/com.gone.music/files/song.mp3 mtklog/mobilelog/new_log debuglogger/mobilelog/APLog_1/new_log debuglogger/settings Download/young.tmp Download/book.pdf DCIM/Camera/a.jpg Documents/letter.odt; do head -c 300000 /dev/urandom > $f; done
touch -d '2026-11-01 10:00' Android/data/com.gone.app/files/engine.bin Android/data/com.gone.music/files/song.mp3 mtklog/mobilelog/main_log debuglogger/mobilelog/APLog_1/main_log debuglogger/settings Download/old.tmp Documents/Thumbs.db Download/book.pdf
touch -d '2026-11-01 10:00' Android/data/com.gone.app/files Android/data/com.gone.app Android/data/com.gone.music/files Android/data/com.gone.music''')
    sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/DCIM/Camera/a.jpg')
    # Android's clock can be ahead of or behind the dates above; what counts is only that they are weeks old.


GONE = ['Android/data/com.gone.app', 'mtklog/mobilelog/main_log', 'debuglogger/mobilelog/APLog_1/main_log', 'Download/old.tmp', 'Documents/Thumbs.db', 'Pictures/.thumbnails/999999.jpg']
KEPT = ['Android/data/com.gone.music/files/song.mp3', 'mtklog/mobilelog/new_log', 'debuglogger/mobilelog/APLog_1/new_log', 'debuglogger/settings', 'Download/young.tmp', 'Download/book.pdf', 'DCIM/Camera/a.jpg', 'Documents/letter.odt']


def there(f):
    return sh(f'[ -e /sdcard/{f} ] && echo yes').strip() == 'yes'


def open_app(wait=2.5):
    sh(f'am start -W -n {APP}/.MainActivity')
    time.sleep(wait)


def saved(key, kind='long'):
    x = sh(f'cat /data/data/{APP}/shared_prefs/choice.xml')
    if kind == 'text':
        m = re.search(rf'<string name="{key}">(.*?)</string>', x, re.S)
        return m.group(1).replace('&#10;', '\n').replace('&quot;', '"').replace('&amp;', '&') if m else ''
    m = re.search(rf'name="{key}" value="(\d+)"', x)
    return int(m.group(1)) if m else 0


BUTTON = None


def button():
    """The big button, looked up once by its name."""
    global BUTTON
    if BUTTON is None:
        BUTTON = find('Clean') or (300, 300)
        say(f'      button at {BUTTON}')
    return BUTTON


def press():
    x, y = button()
    sh(f'input tap {x} {y}')


def clean(name, limit=120, film=None):
    """Presses the button and waits for the end. The app's own report goes to out/."""
    was = saved('last_at')
    if film:
        sh(f'rm -f /sdcard/{film}.mp4')
        rec = subprocess.Popen(['adb', 'shell', f'screenrecord --time-limit {min(170, limit)} --bit-rate 6000000 /data/local/tmp/{film}.mp4'])
        time.sleep(1)
    t = time.time()
    press()
    ok = until(lambda: saved('last_at') != was, limit, .3)
    took = time.time() - t
    if film:
        time.sleep(1.5)
        sh('pkill -INT screenrecord')
        rec.wait(timeout=20)
        time.sleep(1)
        adb('pull', f'/data/local/tmp/{film}.mp4', f'{OUT}/{film}.mp4')
    r = saved('report', 'text')
    open(f'{OUT}/report-{name}.txt', 'w').write(r)
    say(f'      {name}: {took:.1f} s{"" if ok else ", NO END"}')
    return r if ok else ''


MORE = ['com.android.calendar', 'com.android.contacts', 'com.android.gallery3d', 'com.android.deskclock', 'com.android.messaging', 'com.android.dialer']


def pages():
    """Pages of Settings that are still open somewhere."""
    return re.findall(r'Hist #\d+: ActivityRecord\{\S+ u0 (com\.android\.settings/\S+)', sh('dumpsys activity activities'))


def fresh(cache=(), sleep=(), cache_not=(), more=False, **k):
    """Apps full and running, the choice made, everything allowed, the clipboard full, the home screen of the app in front."""
    if more:        # a longer cleanup: Android's own apps are woken, to be put to sleep too
        for p in MORE:
            sh(f'monkey -p {p} -c android.intent.category.LAUNCHER 1')
        sleep = list(sleep) + MORE
    sh('am force-stop com.android.settings')
    allow_args = {a: k.pop(a) for a in list(k) if a in ('usage', 'storage', 'service', 'helper', 'own')}
    for p in (ONE, TWO, THREE):
        fill(p)
    choose(cache, sleep, cache_not, **k)
    allow(**allow_args)
    sh(f"am start -W --activity-clear-task -n {ONE}/{APP}.lab.Screen --es copy secret123")
    time.sleep(1.5)
    open_app()


def paste():
    """What another app can paste now."""
    sh('logcat -b main -b system -c')
    sh(f'am start -W --activity-clear-task -n {THREE}/{APP}.lab.Screen')
    until(lambda: 'clip has=' in sh('logcat -d -s lab'), 8, .3)
    m = re.findall(r'clip has=(\w+) text=(.*?) pasted=\[(.*?)\]', sh('logcat -d -s lab'))
    return m[-1] if m else None


def blank(c):
    """Nothing there: no clip at all, or the blank one that Optimized leaves. And pasting writes nothing."""
    return c is not None and c[2] == '' and (c[0], c[1]) in (('false', 'null'), ('true', ''))


# ------------------------------------------------------------------------------------------------ the parts

def part_look():
    choose()
    allow(usage=False, storage=False, service=False, helper=False)
    d = []
    for i in range(4):
        sh(f'am force-stop {APP}')
        d.append(int(re.search(r'TotalTime: (\d+)', sh(f'am start -W -n {APP}/.MainActivity')).group(1)))
        time.sleep(1)
    say(f'      cold start {sorted(d)} ms')
    time.sleep(1.5)
    shot('look-1-first')
    sh(f'am start -W -n {APP}/.SettingsActivity'); time.sleep(1.5)
    shot('look-2-settings-first')
    fresh(cache=[ONE, TWO], sleep=[TWO, 'com.android.camera2'])
    shot('look-3-ready')
    sh(f'am start -W -n {APP}/.SettingsActivity'); time.sleep(2)
    shot('look-4-settings')
    sh('input swipe 300 850 300 200 400'); time.sleep(1.2)
    shot('look-5-settings-below')
    sh('input keyevent BACK'); time.sleep(1.2)
    tap('Clear cache.*?'); time.sleep(1.5)
    shot('look-6-cache')
    tap('Sleep'); time.sleep(1)
    shot('look-7-sleep')
    sh('input swipe 300 850 300 100 300; input swipe 300 850 300 100 300'); time.sleep(1.5)
    shot('look-8-sleep-below')
    x = ui()
    check('the launcher stand-in is locked awake', 'Its accessibility service is on' in x)
    sh('input keyevent BACK'); time.sleep(1.2)
    sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); time.sleep(3)
    shot('look-9-side')
    sh('settings put system user_rotation 0'); time.sleep(2)


def part_setup():
    """The one-time setup by hand, as the owner does it."""
    choose(cache=[ONE])
    allow(usage=False, storage=False, service=False, helper=True)
    open_app()
    press(); time.sleep(1.5)
    shot('setup-1-question')
    tap('SET IT UP') or tap('Set it up')
    time.sleep(1.5)
    tap('Press the buttons for you', 2.5)
    shot('setup-2-accessibility')
    check('the list of accessibility services opens', 'com.android.settings' in front(), front())
    tap('Optimized', 2); shot('setup-3-service')
    tap('Use service', 2) or tap('Off', 2); shot('setup-4-allow')
    tap('ALLOW', 2) or tap('Allow', 2) or tap('OK', 2)
    check('the service is on, the other one still too', ME.split('/')[0] in services() and HELPER in services(), services())
    for _ in range(3):
        if APP in front():
            break
        sh('input keyevent BACK'); time.sleep(1.2)
    tap('See how big caches are', 2.5); shot('setup-5-usage')
    check('usage access opens at Optimized itself', 'UsageAccess' in front(), front())
    tap('Permit usage access', 1.5)
    sh('input keyevent BACK'); time.sleep(1.5)
    tap('See leftover files', 2); shot('setup-6-files')
    tap('ALLOW', 1.5) or tap('Allow', 1.5)
    shot('setup-7-done')
    check('both permissions are there', 'allow' in sh(f'appops get {APP} GET_USAGE_STATS') and
          'WRITE_EXTERNAL_STORAGE: granted=true' in sh(f'dumpsys package {APP}'))
    sh('input keyevent BACK'); time.sleep(2)
    shot('setup-8-home')


def part_clean():
    """One whole cleanup: what was ticked is done, and nothing else."""
    fresh(cache=[ONE, TWO], sleep=[TWO, 'com.android.settings', THREE])
    rubbish()
    data = {p: files(p, False) for p in (ONE, TWO, THREE)}
    cache3 = files(THREE, True)
    sh('mkdir -p /sdcard/Movies; dd if=/dev/zero of=/sdcard/Movies/big.bin bs=1M count=60 2>/dev/null')
    before = {p: len(files(p, True)) for p in (ONE, TWO, THREE)}
    say(f'      cache files before: {before}; kept files: {[len(d) for d in data.values()]}')
    check('there is something to paste first', (paste() or ('', '', ''))[2] == 'secret123')
    open_app()
    shot('clean-1-ready')
    r = clean('clean', film='clean')
    shot('clean-2-done')
    after = {p: files(p, True) for p in (ONE, TWO, THREE)}
    check('the caches of the ticked apps are empty', not after[ONE] and not after[TWO], f'{len(after[ONE])}, {len(after[TWO])} files left')
    check('an app that was not ticked keeps its cache', after[THREE] == cache3)
    for p in (ONE, TWO, THREE):
        check(f'{p[-5:]}: logins, history, files unchanged', files(p, False) == data[p])
    check('the app to sleep is asleep', stopped(TWO))
    check('the other apps are not', not stopped(ONE) and not stopped(THREE))
    check('the app with an accessibility service was ticked for sleep, but left awake', not stopped(THREE) and ('1 kept awake' in r or '2 kept awake' in r))
    check('Settings itself was not put to sleep', not stopped('com.android.settings'))
    check('the other accessibility service is still on and connected', HELPER in services() and helper_bound(), services())
    for f in GONE:
        check(f'gone: {f}', not there(f))
    for f in KEPT:
        check(f'kept: {f}', there(f))
    named = [l.strip() for l in r.splitlines() if 'big' in l or 'looked at' in l]
    check('the biggest file is named, and still there', any(' Movies/big.bin, ' in l for l in named) and there('Movies/big.bin'), str(named))
    check('the report says how much was looked at', bool(re.search(r'leftovers: looked at \d+ entries in \d+ ms', r)))
    sh('rm -f /sdcard/Movies/big.bin')
    check('the cover is gone', not covered())
    check('Optimized is in front again', APP + '/' in front(), front())
    c = paste()
    check('nothing can be pasted or seen', blank(c), str(c))
    check('the app opens and works after it', 'filled 0' in sh('logcat -d -s lab') and bool(pid(THREE)))
    sh(f'am start -W -n {TWO}/{APP}.lab.Screen'); time.sleep(1)
    check('a sleeping app wakes up when it is opened', not stopped(TWO) and bool(pid(TWO)))
    film('clean')
    open_app()
    r = clean('again')
    check('a second cleanup does not visit what is done already', 'apps: 1 to visit' in r or 'apps: 0 to visit' in r, next((l for l in r.splitlines() if 'to visit' in l), ''))


def film(name):
    """No picture of the film may show a page of Settings: the cover lies over all of them, from the press to the result."""
    p = f'{OUT}/{name}.mp4'
    d = f'/tmp/{name}'
    os.makedirs(d, exist_ok=True)
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', p, '-vsync', '0', f'{d}/%05d.png'])
    n, odd = 0, []
    for f in sorted(os.listdir(d)):
        i = Image.open(f'{d}/{f}').convert('RGB')
        n += 1
        w, h = i.size
        pts = [i.getpixel((int(w * x), int(h * y))) for x, y in ((.02, .35), (.98, .35), (.02, .62), (.98, .62), (.5, .66))]
        if sum(max(abs(a - b) for a, b in zip(q, GROUND)) > 14 for q in pts) >= 2:
            odd.append(f)
    for f in odd[:3]:
        Image.open(f'{d}/{f}').save(f'{OUT}/{name}-odd-{f}')
    k = sorted(os.listdir(d))
    for j, f in enumerate(k[len(k) // 6::max(1, len(k) // 6)][:5]):
        Image.open(f'{d}/{f}').save(f'{OUT}/{name}-film-{j}.png')
    check(f'{name}: Settings is never seen during a cleanup', n > 20 and not odd, f'{n} pictures, {len(odd)} odd')


def part_own():
    """With the one adb command the service is on only while a cleanup runs."""
    fresh(cache=[ONE, TWO], sleep=[TWO], service=False, own=True)
    check('off before', ME not in services())
    r = clean('own')
    check('it worked', stopped(TWO) and not files(ONE, True), r.splitlines()[-1] if r else '')
    time.sleep(2)
    check('off again, the other service untouched', ME not in services() and services() == HELPER and helper_bound(), services())
    check('accessibility itself stays on for the other one', sh('settings get secure accessibility_enabled').strip() == '1')
    sh('input keyevent HOME'); time.sleep(2)
    say(f"      services of ours still there: {sh('dumpsys activity services ' + APP).count('ServiceRecord')}, process {pid(APP) or 'none'} (Android ends it when it needs the memory)")
    fresh(cache=[ONE], sleep=[TWO], service=False, helper=False, own=True)
    clean('own-alone')
    time.sleep(2)
    say(f"      with no other service: list '{services()}', on {sh('settings get secure accessibility_enabled').strip()}")
    check('works when no other service is there', stopped(TWO))


def tap_stop(name):
    i = Image.open(shot(name)).convert('RGB')
    # The Stop pill is the first lighter plate below the middle of the screen.
    w, h = i.size
    ys = [q for q in range(int(h * .5), int(h * .72)) if max(abs(a - b) for a, b in zip(i.getpixel((w // 2 - 60, q)), (0x16, 0x1D, 0x20))) < 6]
    runs = []           # a letter of the app's name can have a dot of that colour, and the boxes further down have it too: the first plate as high as a button
    for q in ys:
        if runs and q - runs[-1][-1] <= 1:
            runs[-1].append(q)
        else:
            runs.append([q])
    ys = next((r for r in runs if len(r) >= 12), [])
    yy = sum(ys) // len(ys) if ys else 640
    say(f'      Stop at y {yy}')
    sh(f'input tap {w // 2} {yy}')


def part_leave():
    """The owner stops it, or goes somewhere else, in the middle of a cleanup: the cover goes, and nothing more is pressed."""
    apps = dict(cache=[ONE, TWO, THREE], sleep=[ONE, TWO], more=True)

    def middle(name, act, wait=1.6):
        fresh(**apps)
        was = saved('last_at')
        press()
        ok = until(covered, 10, .1)
        time.sleep(wait)
        act()
        t = time.time()
        gone = until(lambda: not covered(), 8, .15)
        s = time.time() - t
        end = until(lambda: saved('last_at') != was, 12, .3)
        r = saved('report', 'text')
        open(f'{OUT}/report-leave-{name}.txt', 'w').write(r)
        time.sleep(1)
        shot(f'leave-{name}')
        check(f'{name}: the cover came, and went by itself', bool(ok and gone), f'{s:.1f} s after it')
        check(f'{name}: the cleanup ended there', bool(end) and 'all visited' not in r, next((l for l in r.splitlines() if 'apps: over' in l), 'no end'))
        check(f'{name}: the other accessibility service is still connected', HELPER in services() and helper_bound())
        time.sleep(5)       # Android holds back pages asked for right after Home for five seconds
        left = pages()
        if left:        # is Android about to take it down, and does it?
            d = sh('dumpsys activity activities')
            say('      ' + ' | '.join(l.strip() for l in d.splitlines() if 'com.android.settings/' in l or 'state=' in l and 'finishing=true' in l or 'mFinishingActivities' in l or 'mStoppingActivities' in l)[:900])
            i = d.find('InstalledAppDetails')
            say('      ' + ' | '.join(re.findall(r'(?:state|finishing|visible|task|taskAffinity)=\S+', d[i:i + 6000]))[:500])
            for n in range(6):
                time.sleep(5)
                if not pages():
                    say(f'      gone {5 * n + 10} s after it')
                    break
        check(f'{name}: no page of Settings is left open or comes later', not left, str(left))
        return r

    x, y = 300, 0
    img = Image.open(shot('leave-0'))
    say(f'      screen {img.size}')

    def stop():
        tap_stop('leave-running')

    middle('stop', stop)
    check('stop: Optimized shows what was done until then', APP + '/' in front(), front())
    middle('home', lambda: sh('input keyevent HOME'))
    check('home: the home screen is in front', APP not in front() and 'settings' not in front(), front())

    def back():     # once; a Back that Android loses between two windows is pressed again, as anybody would
        sh('input keyevent BACK')
        if not until(lambda: not covered(), 3, .15):
            say('      Back pressed once more')
            sh('input keyevent BACK')
    middle('back', back)
    check('back: Optimized is in front', APP + '/' in front(), front())
    middle('screen-off', lambda: sh('input keyevent POWER'))
    sh('input keyevent WAKEUP; wm dismiss-keyguard'); time.sleep(2)
    shot('leave-screen-on-again')
    check('screen off: Optimized is in front when it is on again', APP + '/' in front(), front())
    middle('another-app', lambda: sh(f'am start -n com.android.camera2/com.android.camera.CameraLauncher; am start -n {THREE}/{APP}.lab.Screen'))


def busy(n=12):
    """The processor kept busy, so that Settings is about as slow as on the tablet. Ends with calm()."""
    p = subprocess.Popen(['adb', 'shell', f'for i in $(seq {n}); do (while :; do :; done) & done; sleep 170; kill $(jobs -p)'])
    time.sleep(2)
    return p


def calm(p):
    p.kill()
    sh('pkill -9 -f "while :"; for x in $(ps -A -o PID,NAME | grep " sh$" | awk "{print \\$1}"); do kill -9 $x; done')


def part_earlyslow():
    """The same on a slow tablet, where the first page of Settings takes seconds to come."""
    part_early((('home', (.3, 1, 2, 3)), ('back', (.3, .8, 1.3, 2, 3)), ('app', (1,))), True)


def part_early(when=(('home', (0, .1, .2, .35, .6)), ('back', (0, .1, .15, .2, .25, .3, .35, .6)), ('app', (0, .2))), slow=False):
    """The owner is gone again at once after the press, before the first page of Settings is there."""
    apps = dict(cache=[ONE, TWO, THREE], sleep=[ONE, TWO], more=True)
    acts = {'home': 'input keyevent HOME', 'app': f'input keyevent HOME; am start -n {THREE}/{APP}.lab.Screen', 'back': 'input keyevent BACK'}
    for name, act in [(f'{n}-{t}', f'sleep {t}; {acts[n]}') for n, times in when for t in times]:
        fresh(**apps)
        x, y = button()
        load = busy() if slow else None
        sh(f'input tap {x} {y}; {act}')
        time.sleep(12 if slow else 9)
        if load:
            calm(load)
            time.sleep(1.5)
        if name.startswith('back') and covered():
            sh('input keyevent BACK')
            say(f'      {name}: this Back was lost between two windows; pressed once more')
            time.sleep(6)
        ours = APP + '/' in front()
        check(f'{name}: nothing of it is seen any more', bool(front()) and ours == name.startswith('back') and 'settings' not in front() and not covered() and not pages(), f'{front()} {pages()}')
        r = saved('report', 'text')
        check(f'{name}: the press had started a cleanup, and it ended', 'apps: over' in r, next((l for l in r.splitlines() if 'apps: over' in l), 'no report'))
        shot(f'leave-{name}')


def part_odd():
    """Things go wrong in the middle of a cleanup: the cover never stays."""
    apps = dict(cache=[ONE, TWO, THREE], sleep=[ONE, TWO], more=True)

    def middle(name, act, wait=1.6, ends=True):
        fresh(**apps)
        was = saved('last_at')
        press()
        ok = until(covered, 10, .1)
        time.sleep(wait)
        act()
        gone = until(lambda: not covered(), 45, .2)
        end = until(lambda: saved('last_at') != was, 45, .3) if ends else True
        r = saved('report', 'text')
        open(f'{OUT}/report-odd-{name}.txt', 'w').write(r)
        time.sleep(1)
        shot(f'odd-{name}')
        check(f'{name}: the cover went', bool(ok and gone))
        check(f'{name}: the cleanup came to an end', bool(end), next((l for l in r.splitlines() if 'apps: over' in l), ''))
        return r

    middle('process killed', lambda: sh(f'kill -9 {pid(APP)}'), ends=False)
    check('process killed: the tablet can be used', bool(front()), front())
    middle('service switched off', lambda: sh(f"settings put secure enabled_accessibility_services '{HELPER}'"))
    r = middle('Settings killed', lambda: sh('kill -9 $(pidof com.android.settings)'))
    r = middle('turned', lambda: sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'))
    check('turned: it went on to the end', 'all visited' in r and not files(ONE, True))
    sh('settings put system user_rotation 0'); time.sleep(2)
    # An app that is removed while the cleanup is on its way to it.
    r = middle('app removed', lambda: adb('uninstall', TWO), wait=.4)
    adb('install', '-r', '-t', '-g', '/tmp/apks/two.apk')
    # No permission for anything but the service.
    fresh(cache=[ONE], sleep=[TWO], usage=False, storage=False)
    shot('odd-no-permissions')
    r = clean('no-permissions')
    check('without sizes and files it still clears and puts to sleep', stopped(TWO) and not files(ONE, True))
    shot('odd-no-permissions-done')
    fresh(cache=[ONE], sleep=[TWO], service=False)
    press(); time.sleep(1.5)
    shot('odd-question')
    tap('CLEAN WITHOUT IT') or tap('Clean without it')
    time.sleep(2)
    shot('odd-without')
    check('without the switch it empties the clipboard and says what is missing', blank(paste()) and not stopped(TWO))


def part_slow():
    """The processor kept busy, so that Settings is about as slow as on the tablet; more apps, and time per app."""
    apps = dict(cache=[ONE, TWO, THREE], sleep=[ONE, TWO], more=True)
    fresh(**apps)
    clean('fast')
    fresh(**apps)
    p = busy()
    r = clean('slow', limit=160, film='slow')
    check('slow: every app was done', stopped(ONE) and stopped(TWO) and not files(ONE, True) and not files(TWO, True) and not files(THREE, True))
    calm(p)
    film('slow')
    shot('slow-done')


def part_idle():
    """What it costs when nobody uses it."""
    fresh(cache=[ONE, TWO], sleep=[TWO])
    clean('idle')
    sh('input keyevent HOME'); time.sleep(20)
    p = pid(APP)

    def cpu():
        s = sh(f'cat /proc/{p}/stat').split(')')[-1].split()
        return int(s[11]) + int(s[12]) if len(s) > 12 else None

    def wakes():
        s = sh(f'for t in /proc/{p}/task/*; do echo "$(cat $t/comm | tr " " _)-${{t##*/}} $(cat $t/schedstat)"; done')
        return {l.split()[0]: (int(l.split()[1]) / 1e6, int(l.split()[3])) for l in s.splitlines() if len(l.split()) == 4 and l.split()[3].isdigit()}

    def pss():
        m = re.search(r'TOTAL\s+(\d+)', sh(f'dumpsys meminfo {APP}'))
        return int(m.group(1)) / 1024 if m else None

    # Three half minutes: in the first Android may still let go of what the cleanup asked it for, which wakes a binder thread once for each such thing. None of the app's own ever wakes.
    halves = []
    for _ in range(3):
        w = wakes()
        time.sleep(30)
        w2 = wakes()
        halves.append({t: n - w.get(t, (0, 0))[1] for t, (_, n) in w2.items() if n > w.get(t, (0, 0))[1]})
    others = lambda d: {t: n for t, n in d.items() if not t.startswith('Profile_Saver')}       # that one is Android's own, once after the start of any app
    check('lying there right after a cleanup: nothing of its own wakes up', all(t.startswith('Binder') for d in halves for t in others(d)) and sum(others(halves[0]).values()) < 10, str(halves))
    check('half a minute with the tablet lying there: not one wake-up', sum(others(halves[2]).values()) <= 1, str(halves[2]))
    a, w = cpu(), wakes()
    # An ordinary minute of somebody using the tablet, Settings included.
    for _ in range(5):
        sh('am start -W -a android.settings.SETTINGS; input swipe 300 800 300 300 200; input swipe 300 300 300 800 200; input keyevent HOME; input keyevent APP_SWITCH; input keyevent HOME')
        time.sleep(4)
    b, w2 = cpu(), wakes()
    d = {t: (round(ms - w.get(t, (0, 0))[0], 1), n - w.get(t, (0, 0))[1]) for t, (ms, n) in w2.items() if n > w.get(t, (0, 0))[1]}
    ms = sum(x for x, _ in d.values())
    say(f'      in half a minute of using the tablet: {ms:.1f} ms of processor time, {sum(n for _, n in d.values())} wake-ups: {d}')
    # Android tells every accessibility service when a window changes, whether it listens or not; that is all that is left.
    check('nearly nothing while the tablet is used', a is not None and b is not None and ms < 100, f'{ms / 30:.1f} ms for each change of the screen')
    d = sh('dumpsys accessibility')
    m = re.search(r'Service\[label=Optimized[^\]]*\]', d)
    say(f'      {m.group(0)[:300] if m else "service not listed"}')
    check('other apps are not told of a service that is on', bool(m) and 'feedbackType[]' in m.group(0))
    say(f'      memory with the screen closed {pss():.1f} MB')
    check('no timer, no wake lock, no notification', APP not in sh('dumpsys alarm | grep -v "^ *Top\\|u0a.*wakeups"') and APP not in sh('dumpsys power | grep WAKE_LOCK') and APP not in sh('dumpsys notification --noredact | grep NotificationRecord'))
    sh(f'am force-stop {APP}'); allow()
    time.sleep(3)
    time.sleep(15)
    say(f'      memory of the service alone, app never opened {pss() or 0:.1f} MB')
    empty = re.search(r'TOTAL\s+(\d+)', sh(f'dumpsys meminfo {THREE}'))
    open(f'{OUT}/meminfo.txt', 'w').write(sh(f'dumpsys meminfo {APP}') + '\n\n' + sh(f'dumpsys meminfo {THREE}'))
    say(f'      for comparison, an app with an empty service and one bare screen: {int(empty.group(1)) / 1024 if empty else 0:.1f} MB')
    open_app()
    say(f'      memory with the home screen open {pss():.1f} MB')
    p = pid(APP)
    a = cpu() if p else None
    time.sleep(10)
    b = cpu() if p else None
    both = a is not None and b is not None
    check('the open home screen stands still', both and b - a <= 1, f'{b - a} hundredths of a second in 10 s' if both else f'not measured: {a}, {b}')


# ------------------------------------------------------------------------------------------------ the browsers

class Site(http.server.BaseHTTPRequestHandler):
    seen = []

    def do_GET(self):
        if self.path == '/' or self.path.startswith('/page'):
            Site.seen.append((time.time(), self.path, self.headers.get('Cookie')))
            body = (f'<html><title>Lab {self.path}</title><body style="font-size:40px">{self.path}<br>cookie {self.headers.get("Cookie")}<br><p id=p></p>'
                    '<script>p.textContent="kept "+localStorage.k; localStorage.k="stored"; new Image().src="/ls?"+p.textContent</script>'
                    + ''.join(f'<img width=60 src="/pic{i}">' for i in range(12)) + '</body></html>').encode()
            self.send_response(200)
            self.send_header('Content-Type', 'text/html')
            self.send_header('Set-Cookie', 'login=tj-lab-user; Max-Age=31536000; Path=/')
        elif self.path == '/type':
            Site.seen.append((time.time(), self.path, None))
            body = (b'<html><meta name=viewport content="width=device-width"><title>Lab type</title><body><textarea id=t autofocus style="width:95%;height:300px;font-size:30px" '
                    b'oninput="new Image().src=\'/ls?typed=\'+encodeURIComponent(this.value)"></textarea></body></html>')
            self.send_response(200)
            self.send_header('Content-Type', 'text/html')
        elif self.path.startswith('/ls?'):
            Site.seen.append((time.time(), self.path, None))
            body = b''
            self.send_response(204)
        else:
            body = os.urandom(3_000_000 if self.path == '/big3' else 300_000)
            Site.seen.append((time.time(), self.path, None))
            self.send_response(200)
            self.send_header('Content-Type', 'image/png')
            self.send_header('Cache-Control', 'max-age=86400')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def log_message(self, *a):
        pass


SITE = None


def site():
    global SITE
    if SITE is None:        # one server for the whole run: a second one could not have the port
        SITE = http.server.ThreadingHTTPServer(('127.0.0.1', 8123), Site)
        threading.Thread(target=SITE.serve_forever, daemon=True).start()
    Site.seen.clear()
    adb('reverse', 'tcp:8123', 'tcp:8123')


def first_time(p, name):
    """The browser's first start, with its welcome pages."""
    for k in ('chrome-command-line', 'brave-command-line'):
        sh(f"echo '_ --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/{k}; chmod 644 /data/local/tmp/{k}")
    sh(f'am start -W $(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p} | tail -1)')
    time.sleep(25)
    shot(f'browser-{name}-0-first')
    if name == 'brave':
        for _ in range(5):      # its welcome pages
            x = ui()
            q = next((find(t, x) for t in ('Continue', 'Not now', 'Skip', 'Next', 'No thanks', 'Maybe later', 'Start browsing', 'Got it') if find(t, x)), None)
            if not q:
                break
            sh(f'input tap {q[0]} {q[1]}')
            time.sleep(3)


def popups():
    """Frames of the small windows over an app: the menu of a long press is one."""
    out = []
    for w in re.split(r'\n\s*Window #\d+ ', sh('dumpsys window windows')):
        if 'PopupWindow' in w.split('\n', 1)[0] and 'mHasSurface=true' in w:
            m = re.search(r'mFrame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]', w) or re.search(r'frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]', w)
            if m:
                out.append(tuple(map(int, m.groups())))
    return out


def menu(name, x=200, y=200):
    """Press and hold in a text box; when a menu comes, its first word is tapped: "Paste", when there is one. Says whether a menu came."""
    before = popups()
    sh(f'input swipe {x} {y} {x} {y} 900')
    time.sleep(1.5)
    shot(name)
    new = [f for f in popups() if f not in before and f[2] - f[0] > 60]
    if new:
        l, t, r, b = max(new, key=lambda f: f[2] - f[0])
        sh(f'input tap {l + min(45 * D, (r - l) / 2):.0f} {(t + b) // 2}')
        time.sleep(1.5)
        shot(name + '-tapped')
    return bool(new)


def part_browserspaste():
    """What can still be pasted in a web page and offered in an address bar after a cleanup: an app's old web view, Kestrel, Brave."""
    site()
    keyboard(LATIN)
    choose()
    allow()
    link = 'https://example.com/secret-link'

    def typed():
        q = [q for _, q, _ in Site.seen if q.startswith('/ls?typed=')]
        return urllib.parse.unquote(q[-1][10:]) if q else ''

    # The tablet's own web view, inside an app.
    copy('web-copy')
    typing(True); sh('input tap 200 200'); time.sleep(1)
    m = menu('paste-view-1-menu')
    check('web view, before: its menu pastes', m and field() == 'web-copy', f'{m} {field()!r}')
    open_app()
    clean('paste-view')
    typing(True); sh('input tap 200 200'); time.sleep(1)
    m = menu('paste-view-2-after')
    check('web view, after the press: its menu pastes nothing', 'copy' not in field(), f'{m} {field()!r}')
    k = key_paste(True)
    check('web view, after the press: a paste key writes nothing', 'copy' not in k, f'{paste()} {k!r}')
    open_app()

    for p in [p for p in re.findall(r'package:(\S+)', sh('pm list packages -3')) if 'kestrel.browser' in p or 'brave' in p]:
        name = 'kestrel' if 'kestrel' in p else 'brave'
        first_time(p, name)
        tap('LATER', 2)

        def page():
            n = len(Site.seen)
            sh(f'am start -W -a android.intent.action.VIEW -d http://127.0.0.1:8123/type {p}')
            until(lambda: any(q == '/type' for _, q, _ in Site.seen[n:]), 90, .5)
            time.sleep(6)

        def bar(tag):
            m = re.search(r'resource-id="[^"]*(?:url_bar|url|address)[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui())
            sh(f'input tap {(int(m[1]) + int(m[3])) // 2} {(int(m[2]) + int(m[4])) // 2}' if m else 'input tap 300 60'); time.sleep(3)
            shot(f'paste-{name}-{tag}')
            return bool(re.search(r'secret-link|you copied', ui()))

        copy(link)
        page()
        say(f"      {name}, before: the address bar {'offers' if bar('1-bar') else 'does not offer'} the copied link")
        page()
        Site.seen.clear()
        sh('input tap 200 200'); time.sleep(2)
        m = menu(f'paste-{name}-2-menu')
        was = typed()
        check(f'{name}, before: its menu pastes', m and was == link, f'{m} {was!r}')
        sh('input keyevent 279'); time.sleep(2)
        say(f"      {name}, before: a paste key {'pastes too' if typed() != was else 'does nothing'}")
        now = typed()
        open_app()
        clean(f'paste-{name}')
        sh(f'am start -W $(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p} | tail -1)'); time.sleep(3)
        shot(f'paste-{name}-3-back')
        Site.seen.clear()
        sh('input tap 200 200'); time.sleep(2)
        sh('input keyevent 279'); time.sleep(2)
        check(f'{name}, after the press: a paste key writes nothing', typed() in ('', now), typed())       # a tap on the old text makes the keyboard mark it, and the page is told the same text again
        page()
        Site.seen.clear()
        sh('input tap 200 200'); time.sleep(2)
        m = menu(f'paste-{name}-4-menu')
        check(f'{name}, after the press: its menu pastes nothing', not typed(), f'{m} {typed()!r}')
        check(f'{name}, after the press: the address bar does not offer the link', not bar('5-bar'))
        sh('input keyevent HOME')


def part_browsersbar2():
    part_browsersbar(True)


def part_browsersbar(more=False):
    """Brave's address bar offers a "Link you copied". Does it after a cleanup, and does it still open the old link? Beside it: what a clip of nothing would do instead of no clip."""
    site()
    keyboard(LATIN)
    choose(); allow()
    p = next(p for p in re.findall(r'package:(\S+)', sh('pm list packages -3')) if 'brave' in p)
    say('      ' + ' '.join(re.findall(r'versionName=\S+', sh(f'dumpsys package {p}'))[:1]))
    first_time(p, 'brave')
    again = lambda: (sh(f'am start -W $(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p} | tail -1)'), time.sleep(3))

    def page():
        n = len(Site.seen)
        sh(f'am start -W -a android.intent.action.VIEW -d http://127.0.0.1:8123/type {p}')
        until(lambda: any(q == '/type' for _, q, _ in Site.seen[n:]), 90, .5)
        time.sleep(5)

    def bar(tag):
        """Opens the address bar; where the line with the copied link stands, or None."""
        x = ui()
        m = re.search(r'resource-id="[^"]*url_bar[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
        sh(f'input tap {(int(m[1]) + int(m[3])) // 2} {(int(m[2]) + int(m[4])) // 2}' if m else 'input tap 300 60'); time.sleep(3)
        shot(f'bar-{tag}')
        return find('[^"]*you copied[^"]*')

    def trial(tag, how, reload=False, pasted=0):
        link = f'http://127.0.0.1:8123/page-{tag}'
        copy(link)
        page()
        a = bar(f'{tag}-1-before')
        if pasted:          # the page has pasted it before the press, by its menu and by a paste key
            page()
            sh('input tap 200 200'); time.sleep(2)
            menu(f'bar-{tag}-1-paste')
            if pasted > 1:
                sh('input keyevent 279'); time.sleep(2)
        if how == 'press':
            open_app(); clean(f'bar-{tag}')
        else:
            sh(f'am start -W --activity-clear-task -n {ONE}/{APP}.lab.Screen --ez {how} true'); time.sleep(1.2)
        if reload:
            page()
        else:
            again()
        if pasted:
            sh('input tap 200 200'); time.sleep(2)
            n = len(Site.seen)
            sh('input keyevent 279'); time.sleep(2)
            m = menu(f'bar-{tag}-2-menu')
            wrote = [urllib.parse.unquote(r[10:]) for _, r, _ in Site.seen[n:] if r.startswith('/ls?typed=')]
            check(f'{tag}, after the press: a paste key and the menu write nothing in the page', all(len(w) <= (0 if reload else pasted) * len(link) for w in wrote), str(wrote[-1:]))
        q = bar(f'{tag}-2-after')
        opened = ''
        if q:
            sh(f'input tap 565 {q[1]}'); time.sleep(1.5)
            shot(f'bar-{tag}-3-eye')
            q = find('[^"]*you copied[^"]*') or find(f'[^"]*page-{tag}[^"]*') or q
            sh(f'input tap 200 {q[1]}'); time.sleep(5)
            opened = 'and it OPENS THE OLD LINK' if any(f'page-{tag}' in r for _, r, _ in Site.seen) else 'and it opens nothing'
            shot(f'bar-{tag}-4-tapped')
        say(f"      {tag} ({how}{', page loaded again' if reload else ''}): before {'offered' if a else 'not offered'}; after {'STILL OFFERED ' + opened if opened else 'not offered'}")
        check(f'{tag}, after the press: the address bar does not have the old link', not q)
        return opened

    if more:
        for i in range(2):
            for reload, pasted in ((True, 2), (False, 2), (True, 1), (False, 1)):
                trial(f'pasted{pasted}{int(reload)}{i}', 'press', reload, pasted)
        trial('blankpasted', 'blank', True, 2)
        return
    for i in range(2):
        for how, reload in (('press', False), ('press', True), ('blank', False), ('blank', True)):
            trial(f'{how}{int(reload)}{i}', how, reload)

    # A clip of nothing in other places: an app's old web page by a paste key, an ordinary text box, Swoop's strip.
    copy('web-copy')
    say(f"      web view before: {key_paste(True)!r}")
    sh(f'am start -W --activity-clear-task -n {ONE}/{APP}.lab.Screen --ez blank true'); time.sleep(1.2)
    say(f"      web view with a clip of nothing: {key_paste(True)!r}; another app sees {paste()}")
    typing(); m = menu('bar-text-box'); say(f"      an ordinary text box: a menu {'comes' if m else 'does not come'}, wrote {field()!r}")


def part_browsers():
    site()
    have = [p for p in re.findall(r'package:(\S+)', sh('pm list packages -3')) if 'kestrel.browser' in p or 'brave' in p]
    say(f'      browsers here: {have}')
    for want in ('kestrel', 'brave'):
        check(f'{want} is there to be tested', any(want in p for p in have))

    def go(p, path):
        n = len(Site.seen)
        sh(f'am start -W -a android.intent.action.VIEW -d http://127.0.0.1:8123{path} {p}')
        ok = until(lambda: any(q == path for _, q, _ in Site.seen[n:]), 90, .5)
        time.sleep(6)
        return [x for x in Site.seen[n:]] if ok else None

    for p in have:
        name = 'kestrel' if 'kestrel' in p else 'brave'
        first_time(p, name)
        a = go(p, '/page1')
        b = go(p, '/page2')
        shot(f'browser-{name}-1-before')
        check(f'{name}: the login cookie is set', bool(b) and any(c and 'login=tj-lab-user' in c for _, q, c in b if q == '/page2'), str(b and b[0]))
        sh(f'input keyevent HOME; sleep 4; am force-stop {p}')
        data, cache = files(p, False), files(p, True)
        size = sum(int(x) for x in re.findall(r'(\d+)\s+\S+cache', sh(f'du -sk /data/data/{p}/cache /data/data/{p}/code_cache /sdcard/Android/data/{p}/cache 2>/dev/null')))
        say(f'      {name}: {len(data)} files of its own, cache {len(cache)} files, {size} kB')
        # Asleep first: whatever changes now was changed by the cleanup.
        choose()
        allow()
        open_app()
        r = clean(f'{name}-asleep')
        now = files(p, False)
        diff = [f for f in data if now.get(f) != data[f]] + [f for f in now if f not in data]
        check(f'{name}: cookies, history, logins, tabs: not one file changed', not diff, str(diff[:5]))
        left = files(p, True)
        check(f'{name}: the cache is empty', len(left) == 0, f'{len(left)} files left {list(left)[:3]}; {next((l for l in r.splitlines() if p in l and "cache" in l), "")}')
        shot(f'browser-{name}-2-cleaned')
        r = clean(f'{name}-again')
        check(f'{name}: what cannot go is not promised again', '1 caches empty already' in r or '2 caches empty already' in r, next((l for l in r.splitlines() if 'to visit' in l), ''))
        c = go(p, '/page3')
        shot(f'browser-{name}-3-after')
        check(f'{name}: still logged in', bool(c) and any(k and 'login=tj-lab-user' in k for _, q, k in c if q == '/page3'), str(c and c[0]))
        check(f'{name}: what the site stored is still there', bool(c) and any('kept%20stored' in q for _, q, _ in c), str([q for _, q, _ in c or [] if q.startswith('/ls')]))
        # And once with the browser open behind it, as it will mostly be.
        open_app()
        clean(f'{name}-running')
        check(f'{name}: left running, not stopped', not stopped(p))
        d = go(p, '/page4')
        shot(f'browser-{name}-4-running')
        check(f'{name}: works on and is still logged in after a cleanup behind its back', bool(d) and any(k and 'login=tj-lab-user' in k for _, q, k in d if q == '/page4'), str(d and d[0]))
        sh('input keyevent HOME')


def words(x=None, most=110):
    """What a page shows, short: name of the thing, its words, whether it can be pressed or is ticked. Only for the lab's own pages."""
    out = []
    for m in re.finditer(r'<node [^>]*>', x or ui()):
        g = lambda a: (re.search(rf' {a}="([^"]*)"', m.group(0)) or ['', ''])[1]
        t, i = g('text') or g('content-desc'), g('resource-id').split('/')[-1]
        if t or g('checkable') == 'true' or g('scrollable') == 'true' or 'button' in i or 'spinner' in i:
            out.append(f"[{g('class').split('.')[-1]} {i} '{t[:60]}'{' c' if g('clickable') == 'true' else ''}{' TICKED' if g('checked') == 'true' else ' box' if g('checkable') == 'true' else ''}"
                       f"{'' if g('enabled') == 'true' else ' grey'}{' scrolls' if g('scrollable') == 'true' else ''} {g('bounds')}]")
    return '\n         '.join(out[:most])


def browsers_here():
    return [p for p in re.findall(r'package:(\S+)', sh('pm list packages -3')) if 'kestrel.browser' in p or 'brave' in p]


def visit_page(p, path):
    n = len(Site.seen)
    sh(f'am start -W -a android.intent.action.VIEW -d http://127.0.0.1:8123{path} {p}')
    ok = until(lambda: any(q == path for _, q, _ in Site.seen[n:]), 90, .5)
    time.sleep(5)
    return Site.seen[n:] if ok else []


def part_browserspages():
    """The way to each browser's own "Clear browsing data" page, step by step, with the names and words of everything on it. Nothing is cleared."""
    site()
    for p in browsers_here():
        name = 'kestrel' if 'kestrel' in p else 'brave'
        say(f'      {p} ' + ' '.join(re.findall(r'versionName=\S+', sh(f'dumpsys package {p}'))[:1]))
        first_time(p, name)
        visit_page(p, '/page1'); visit_page(p, '/page2')
        def step(tag):
            time.sleep(2.5); shot(f'pages-{name}-{tag}')
            say(f'      {name} {tag}: {front()}\n         ' + words())
        step('1-browser')
        x = ui()
        m = re.search(r'resource-id="[^"]*/menu_button"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
        if m:
            sh(f'input tap {(int(m[1]) + int(m[3])) // 2} {(int(m[2]) + int(m[4])) // 2}')
        else:
            tap('Menu')
        step('2-menu')
        if not find('History'):
            sh('input swipe 300 800 300 300 400'); step('2b-menu-below')
        tap('History'); step('3-history')
        for t in ('Delete browsing data[^"]*', 'Clear browsing data[^"]*', 'Clear data'):
            q = find(t)
            if q:
                sh(f'input tap {q[0]} {q[1]}'); break
        step('4-clear')
        if name == 'brave':
            if find('More options'):
                tap('More options'); step('5-more')
            if find('Advanced'):
                tap('Advanced'); step('6-advanced')
            sh('input swipe 300 850 300 300 400'); step('7-below')
            sh('input swipe 300 300 300 850 400'); time.sleep(1)
            tap('Time range'); step('8-range')
            sh('input keyevent BACK')
        sh('input keyevent HOME')


def history_of(p):
    """The pages this browser has on its list, read from its own files behind its back."""
    import glob, shutil, sqlite3
    src = f'/data/data/{p}/databases/browser.db' if 'kestrel' in p else f'/data/data/{p}/app_chrome/Default/History'
    sh(f'rm -rf /data/local/tmp/h; mkdir -p /data/local/tmp/h; cp {src}* /data/local/tmp/h/; chmod -R 777 /data/local/tmp/h')
    shutil.rmtree('/tmp/h', ignore_errors=True)
    adb('pull', '/data/local/tmp/h', '/tmp/h')
    try:
        d = sqlite3.connect('/tmp/h/' + src.split('/')[-1])
        return sorted(r[0] for r in d.execute('select url from ' + ('history' if 'kestrel' in p else 'urls')))
    except sqlite3.Error as e:
        return [f'{e}: ' + ' '.join(glob.glob('/tmp/h/*'))]


def part_browsersbrave():
    erase('brave')


def part_browserskestrel():
    erase('kestrel')


def kestrel_asks(p):
    """The lab's Kestrel is a build from some days ago, and asks at every start whether to install the newer one. The report names that; then it is kept from
    the network, as on a tablet where it is up to date."""
    sh(f'am start -W $(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p} | tail -1)')
    time.sleep(4)
    x = ui()
    say('      Kestrel asks at its start: ' + str('alertTitle' in x))
    if 'alertTitle' in x:
        sh('input keyevent HOME'); time.sleep(2)
        choose(cache_not=[p], wipe=['kestrel']); allow(); open_app()
        r = clean('kestrel-asks')
        check('kestrel: its question is not answered, and the report says so', 'shows a question of its own' in r and len(history_of(p)) >= 3, next((l for l in r.splitlines() if 'history' in l and 'ms' in l), ''))
        say('      its files about updates: ' + sh(f'find /data/data/{p} -iname "*update*" | head').replace('\n', ' '))
    sh(f'am force-stop {p}; find /data/data/{p} -iname "*update*" -prune -exec rm -rf {{}} +; svc wifi disable; svc data disable')
    time.sleep(2)


def erase(name):
    """The history of a browser through its own pages: gone is the list of visited pages, and nothing else."""
    site()
    p = next(iter(x for x in browsers_here() if name in x), None)
    check(f'{name} is there to be tested', bool(p))
    if not p:
        return
    first_time(p, name)
    for i in (1, 2, 3):
        a = visit_page(p, f'/page{i}')
    check(f'{name}: logged in', any(c and 'login=tj-lab-user' in c for _, q, c in a if q == '/page3'))
    sh('input keyevent HOME'); time.sleep(8)
    was = history_of(p)
    check(f'{name}: pages on its list before', sum('/page' in u for u in was) >= 3, str(was))

    if name == 'kestrel':
        kestrel_asks(p)

    def line(r):
        for l in r.splitlines():
            if 'history' in l or 'to visit' in l or 'apps: over' in l or 'in front' in l:
                say('         ' + l)

    def login(tag, path):
        c = visit_page(p, path)
        shot(f'{name}-{tag}')
        check(f'{name}, {tag}: still logged in', any(k and 'login=tj-lab-user' in k for _, q, k in c if q == path), str(c and c[0]))
        check(f'{name}, {tag}: what the site stored is still there', any('kept%20stored' in q for _, q, _ in c), str([q for _, q, _ in c if q.startswith('/ls')]))

    # The switch in the settings, as the owner finds it.
    choose(cache=[ONE], cache_not=[p]); allow()
    sh(f'am start -W -n {APP}/.SettingsActivity'); time.sleep(2)
    line_ = f"Erase {name.capitalize()}'s history"
    check(f'{name}: the switch is there and off', bool(find(line_)) and 'wipe_' not in sh(f'cat /data/data/{APP}/shared_prefs/choice.xml'))
    shot(f'{name}-0-settings')
    tap(line_); time.sleep(1)
    x = sh(f'cat /data/data/{APP}/shared_prefs/choice.xml')
    check(f'{name}: switched on by hand, and its cache ticked with it', f'name="wipe_{name}" value="true"' in x and p not in x and x.count('wipe_') == 1, x[-400:])
    shot(f'{name}-0-settings-on')

    # The switch off: nothing of this happens.
    choose(cache=[ONE], cache_not=[p]); allow(); open_app()
    r = clean(f'{name}-off'); check(f'{name}, switched off: nothing in its history', 'history' not in r and len(history_of(p)) >= 3, str(history_of(p)))

    # The whole thing, with two apps to be worked in Settings after it. The browser starts from nothing and loads its last page again.
    sh(f'am force-stop {p}')
    fresh(cache=[ONE], sleep=[TWO], wipe=[name])
    r = clean(f'{name}-erased', 200, film=f'{name}-erased')
    line(r); film(f'{name}-erased')
    time.sleep(1); shot(f'{name}-1-erased')
    check(f'{name}: erased, says the report', f'{p}: history done' in r, next((l for l in r.splitlines() if f'{p}: history' in l), ''))
    check(f'{name}: Optimized is in front again', APP in front(), front())
    check(f'{name}: the other apps had their turn', stopped(TWO) and not files(ONE, True) and 'all visited' in r)
    now = history_of(p)
    check(f'{name}: its list is empty', not now, str(now))
    check(f'{name}: left running, not stopped', not stopped(p))

    # Nothing new: not opened again.
    sh('input keyevent HOME'); time.sleep(12)
    open_app()
    r = clean(f'{name}-again', 200); line(r)
    check(f'{name}: not used since, so left alone', 'was not used since its history was erased' in r)

    login('after', '/page4')
    shot(f'{name}-2-after')
    if name == 'kestrel':
        tap('Menu'); tap('History'); tap('Clear data'); time.sleep(3)
        x = words(); say('         ' + x); shot('kestrel-3-panel')
        check('kestrel: its list of sites to stay signed in to is as it was', bool(re.search(r"TICKED[^\n]*\n[^\n]*'127\.0\.0\.1'", x)))
        sh('input keyevent BACK; sleep 1; input keyevent BACK')

    # Used again, and to sleep after it.
    sh('input keyevent HOME'); time.sleep(3)
    choose(sleep=[p], wipe=[name]); allow(); open_app()
    r = clean(f'{name}-asleep', 200); line(r)
    check(f'{name}: erased again, then asleep', f'{p}: history done' in r and stopped(p) and not [u for u in history_of(p) if '/page' in u], str(history_of(p)))
    login('asleep', '/page5')

    # Home, Back and Stop in the middle.
    # Home at many moments: one in a few falls into the very milliseconds of a press, which brings the browser back up.
    for i in range(8):
        visit_page(p, f'/page8?{i}')
        sh('input keyevent HOME'); time.sleep(2)
        choose(cache_not=[p], wipe=[name]); allow(); open_app(); button()
        was = saved('last_at')
        press()
        until(lambda: p in front(), 30, .05)
        time.sleep(.3 + .23 * i)
        sh('input keyevent HOME')
        until(lambda: saved('last_at') != was, 30, .3)
        time.sleep(1.2)
        r = saved('report', 'text')
        say('      ' + ' | '.join(l.strip() for l in r.splitlines() if 'history' in l)[-300:])
        check(f'{name}, home at moment {i}: the home screen stays', APP not in front() and p not in front(), front())

    for act in ('home', 'left open', 'back', 'stop') + (('back on its page',) if name == 'brave' else ()):
        if act != 'left open':
            visit_page(p, f'/page6?{act[:4]}')
        sh('input keyevent HOME'); time.sleep(3)
        choose(cache_not=[p], wipe=[name]); allow(); open_app(); button()
        was = saved('last_at')
        press()
        if act == 'left open':      # Home left it on its page with the boxes, or in its list
            until(lambda: saved('last_at') != was, 60, .5)
            time.sleep(1.5)
            r = saved('report', 'text'); line(r)
            check(f'{name}, left on that page before: erased all the same', f'{p}: history done' in r and not history_of(p), str(history_of(p)))
            continue
        ok = until(lambda: p in front(), 30, .1)
        if act == 'back on its page':
            ok = until(lambda: 'SettingsActivity' in front(), 20, .05)
        else:
            time.sleep(.6)
        if act == 'stop':
            tap_stop(f'{name}-stopping')
        else:
            sh('input keyevent ' + act[:4].upper())
        t = time.time()
        until(lambda: saved('last_at') != was, 30, .3)
        time.sleep(1.5)
        r = saved('report', 'text'); line(r); shot(f'{name}-{act}')
        say(f'      {act}: {time.time() - t:.1f} s, in front {front()}, covered {covered()}')
        check(f'{name}, {act} in the middle: it ends', ok and saved('last_at') != was and not covered())
        if act == 'back on its page':
            check(f'{name}, {act}: stopped there, nothing erased', 'stopped by hand' in r and any('/page6' in u for u in history_of(p)), str(history_of(p)))
        check(f'{name}, {act} in the middle: {"the home screen stays" if act == "home" else "Optimized is in front"}', (APP not in front() and p not in front()) if act == 'home' else APP in front(), front())
    login('end', '/page7')


def part_ghosts():
    """Names of files that are gone: off Android's list. Everything that is there stays on it, and stays there."""
    rubbish()
    db = next(iter(sh('ls /data/data/com.android.providers.media*/databases/external*.db /data/user/0/com.google.android.providers.media*/databases/external*.db 2>/dev/null').split()), '')
    sh("""cd /sdcard; rm -rf Pictures/Trip 'Pictures/Trip 2026' Movies/*; mkdir -p Pictures/Trip 'Pictures/Trip 2026' Movies Pictures/.thumbnails Movies/.thumbnails
screenrecord --time-limit 2 /data/local/tmp/v.mp4
for i in 1 2 3 4 5; do for f in DCIM/Camera/g$i.jpg DCIM/Camera/live$i.jpg Pictures/Trip/b$i.jpg "Pictures/Trip 2026/c$i.jpg"; do screencap -p > "$f"; done; done
for f in Movies/Show.mp4 Movies/Show.mp4.bak.mp4 Movies/Old.mp4; do cat /data/local/tmp/v.mp4 > $f; done; head -c 50000 /dev/urandom > Documents/Report.pdf
find /sdcard/DCIM /sdcard/Pictures /sdcard/Movies /sdcard/Documents -type f | while read -r f; do am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$(echo "$f" | sed 's/ /%20/g')" >/dev/null; done""", timeout=180)

    def rows():
        x = sh('content query --uri content://media/external/file --projection _id:_data')
        return {m.group(2).replace('/storage/emulated/0/', ''): int(m.group(1)) for m in re.finditer(r'_id=(\d+), _data=(.*)', x)}
    until(lambda: 'Documents/Report.pdf' in rows() and 'Movies/Old.mp4' in rows(), 40, 2)
    time.sleep(3)
    a = rows()
    say(f'      {len(a)} names on the list; the database {db}')
    check('Android has them all on its list', all(f in a for f in ('DCIM/Camera/g1.jpg', 'Pictures/Trip/b5.jpg', 'Pictures/Trip 2026/c5.jpg', 'Movies/Show.mp4', 'Movies/Old.mp4')), str(sorted(a)))
    say('      made older: ' + sh(f"sqlite3 {db} 'update files set date_added = date_added - 86400; select count(*) from files;'").strip())
    thumb = {f: f"{'Movies' if 'mp4' in f else 'Pictures'}/.thumbnails/{a.get(f, 0)}.jpg" for f in ('DCIM/Camera/g1.jpg', 'DCIM/Camera/live1.jpg', 'Movies/Old.mp4', 'Movies/Show.mp4.bak.mp4')}
    for t in thumb.values():
        sh(f'head -c 9000 /dev/urandom > /sdcard/{t}')
    sh('cd /sdcard; rm -rf DCIM/Camera/g*.jpg Pictures/Trip Movies/Show.mp4 Movies/Old.mp4')
    live = sorted(x for x in sh('cd /sdcard; find DCIM Pictures Movies Documents -type f').splitlines())
    b = rows()
    check('files removed behind its back are still on its list', 'DCIM/Camera/g1.jpg' in b and 'Movies/Old.mp4' in b)
    choose(); allow(); open_app()
    r = clean('ghosts')
    for l in r.splitlines():
        if 'traces' in l or 'leftovers' in l:
            say('         ' + l)
    c = rows()
    gone = [f for f in b if f not in c]
    say(f'      off the list: {sorted(gone)}')
    must = [f'DCIM/Camera/g{i}.jpg' for i in range(1, 6)] + [f'Pictures/Trip/b{i}.jpg' for i in range(1, 6)] + ['Movies/Old.mp4']
    check('the names of files that are gone are off the list', all(f not in c for f in must), str([f for f in must if f in c]))
    still = sorted(x for x in sh('cd /sdcard; find DCIM Pictures Movies Documents -type f').splitlines())
    rest = [f for f in live if f not in still and 'thumbnails' not in f and f not in GONE]
    check('not one file is gone that was there', not rest, str(rest))
    lost = [f for f in b if f not in c and f in still]
    check('everything that is there is still on the list', not lost, str(lost))
    check('with the same numbers as before', all(c[f] == b[f] for f in c if f in b))
    check('beside a name that begins the same nothing was asked', 'left because something that is there begins the same' in r and 'Movies/Show.mp4.bak.mp4' in c and 'Pictures/Trip 2026/c1.jpg' in c)
    check('the previews of what is gone went with them', not there(thumb['DCIM/Camera/g1.jpg']) and not there(thumb['Movies/Old.mp4']))
    check('the previews of what is there stay', there(thumb['DCIM/Camera/live1.jpg']) and there(thumb['Movies/Show.mp4.bak.mp4']))
    r = clean('ghosts-again')
    check('a second time there is nothing to ask', bool(re.search(r'traces: looked at', r)), next((l for l in r.splitlines() if 'traces' in l), ''))


def part_launcher():
    """Beside the owner's own launcher, with its accessibility service on and as the home screen."""
    if 'com.tj.launcher' not in sh('pm list packages'):
        check('the launcher is there to be tested', False)
        return
    svc = 'com.tj.launcher/com.tj.launcher.TjAccessibilityService'
    home = sh('cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN com.tj.launcher').strip().splitlines()[-1]
    say(f'      home {home}: ' + sh(f'cmd package set-home-activity {home}').strip())
    global HELPER
    HELPER = svc
    fresh(cache=[ONE, TWO], sleep=[TWO, 'com.tj.launcher'])
    sh('input keyevent HOME'); time.sleep(5)
    shot('launcher-1-home')
    check('the launcher is the home screen', 'com.tj.launcher' in front(), front())
    open_app()
    button()        # looks at the screen's words, and for that Android connects every accessibility service anew: not between the two looks below
    time.sleep(3)
    p, conn = pid('com.tj.launcher'), helper_bound()
    r = clean('launcher', film='launcher')
    check('the cleanup worked', stopped(TWO) and not files(ONE, True) and not files(TWO, True), next((l for l in r.splitlines() if 'apps: over' in l), ''))
    check('the launcher was ticked for sleep and left awake', not stopped('com.tj.launcher') and '1 kept awake' in r)
    check('the launcher runs on, the same as before', pid('com.tj.launcher') == p, f"{p} -> {pid('com.tj.launcher')}")
    now = helper_bound()
    check('its accessibility service is on and was connected all along', svc.split('/')[0] in services() and bool(conn) and now == conn, f'{services()} connected {conn} -> {now}')
    film('launcher')
    # Home during a cleanup goes to the launcher at once.
    fresh(cache=[ONE, TWO], sleep=[TWO], more=True)
    press(); until(covered, 10, .1); time.sleep(1.5)
    sh('input keyevent HOME')
    check('Home during a cleanup: the cover goes', bool(until(lambda: not covered(), 6, .15)))
    time.sleep(1)
    check('and the launcher is in front', 'com.tj.launcher' in front(), front())
    shot('launcher-2-home')


MAIL, K9, BRAVE = 'net.thunderbird.android', 'com.fsck.k9', 'com.brave.browser_beta'


def code(p):
    """How far Android has turned this app into machine code, in its own words. What an install leaves says "speed-profile" too, though nothing is
    compiled yet; it can be read by everybody, and what was made from the owner's use can not."""
    x = sh('dumpsys package dexopt')
    if f'[{p}]' not in x:
        return '?'
    c = ' '.join(sorted(set(re.findall(r'\[status=([^\]]*)\]', re.search(rf'\[{re.escape(p)}\]\n((?:\s+.*\n?)*?)(?=\s*\[[\w.]+\]\n|\Z)', x).group(1)))))
    apk = sh(f'pm path {p}').strip().splitlines()[0].replace('package:', '')
    mode = sh(f'stat -c %a {os.path.dirname(apk)}/oat/*/*.odex').split()
    return c + (' (empty)' if c == 'speed-profile' and mode and mode[0][-1] in '4567' else '')


def use(p):
    """A little use of the app, so that Android learns which parts of it are needed, and then makes it write that down."""
    a = sh(f'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {p} | tail -1').strip()
    sh(f'am start -W -n {a}')
    time.sleep(8)
    for _ in range(3):
        sh('input swipe 300 800 300 250 200; sleep 1; input swipe 300 250 300 800 200; sleep 1')
    sh(f'for i in $(pidof {p}); do kill -s USR1 $i; done')
    time.sleep(3)
    sh('input keyevent HOME')
    return a


def tuned_lines():
    return [l.strip() for l in saved('report', 'text').splitlines() if ' tune ' in l or 'tune:' in l]


def pick(**k):
    choose(**k)
    allow()         # stopping an app switches its service off


def to_result():
    was = saved('last_at')
    press()
    return bool(until(lambda: saved('last_at') != was, 100, .2))


def part_tune():
    """Tuning: only ticked apps, never a browser, after the cleanup and not in its way; undo."""
    global BRAVE            # beta, nightly or the ordinary one: whichever its newest release holds
    have = sh('pm list packages')
    check('the mail apps are there', MAIL in have and K9 in have)
    BRAVE = next((l[8:].strip() for l in have.splitlines() if l.startswith('package:com.brave.browser')), BRAVE)
    check('Brave is there', BRAVE in have, BRAVE)
    prefs = lambda: sh(f'cat /data/data/{APP}/shared_prefs/choice.xml')

    pick(cache=[ONE], sleep=[TWO], tune=[MAIL, BRAVE, ONE, 'com.android.calendar'])
    say(f'      as installed: mail {code(MAIL)}, Brave {code(BRAVE)}, one {code(ONE)}')
    # The list as a new owner sees it: nothing is tuned yet, whatever the install wrote down.
    sh(f'am start -W -f 0x10008000 -n {APP}/.SettingsActivity'); time.sleep(2)
    sh('input swipe 300 850 300 200 400'); time.sleep(1.2)
    tap('Tune for speed', 3)
    shot('tune-0-list-new')
    x = ui()
    check('a new app is not called tuned', 'Open it once first' in x and '"Tuned' not in x)
    # Never opened: nothing Android could go by.
    open_app()
    clean('tune-0-unopened')
    time.sleep(5)
    check('an app that was never opened is left alone', code(MAIL) != 'speed-profile' and MAIL not in ' '.join(tuned_lines()), f'{code(MAIL)} {tuned_lines()}')
    start = use(MAIL)
    use(BRAVE)
    before = code(BRAVE)

    def starts(n=6):
        d = []
        for _ in range(n):
            sh(f'am force-stop {MAIL}'); time.sleep(1.5)
            d.append(int(re.search(r'TotalTime: (\d+)', sh(f'am start -W -n {start}')).group(1)))
            time.sleep(2)
        sh('input keyevent HOME')
        return sorted(d)

    a = starts()
    fill(ONE)
    sh(f'am start -n {TWO}/{APP}.lab.Screen'); time.sleep(2)
    open_app()
    runs = pid(MAIL)
    p = busy()
    t = time.time()
    clean('tune-1')
    result = time.time() - t
    time.sleep(.5)
    was = code(MAIL)
    shot('tune-1-after-the-cleanup')
    check('the result is there before the tuning is done', was != 'speed-profile' and stopped(TWO) and not files(ONE, True), f'{result:.1f} s, mail {was}')
    check('the screen is free: the cover has gone', not covered() and APP in front(), front())
    until(lambda: any(ONE in l for l in tuned_lines()) and any(MAIL in l for l in tuned_lines()), 160, 1)
    calm(p)
    say(f'      cleanup {result:.1f} s; ' + '; '.join(tuned_lines()))
    shot('tune-2-tuned')
    check('the mail app is tuned', code(MAIL) == 'speed-profile', code(MAIL))
    check('it ran on meanwhile', bool(runs) and pid(MAIL) == runs, f'{runs} {pid(MAIL)}')
    check('Brave is not touched, though it was ticked', code(BRAVE) == before and BRAVE not in ' '.join(tuned_lines()), f'{before} -> {code(BRAVE)}')
    check("Android's own app is not touched", 'calendar' not in ' '.join(tuned_lines()))
    b = starts()
    say(f'      mail app, start to screen: {a} ms before, {b} ms tuned')
    open_app()
    clean('tune-3-again')
    time.sleep(6)
    check('nothing is asked for again on the same day', MAIL not in ' '.join(tuned_lines()), str(tuned_lines()))
    names = sh(f'for t in /proc/{pid(APP)}/task/*; do cat $t/comm; done')
    check('nothing is left running', 'tune' not in names.split(), names.replace('\n', ' '))
    # The list, and the undo.
    sh(f'am start -W -f 0x10008000 -n {APP}/.SettingsActivity'); time.sleep(2)
    sh('input swipe 300 850 300 200 400'); time.sleep(1.2)
    shot('tune-4-settings')
    tap('Tune for speed', 3)
    shot('tune-5-list')
    x = ui()
    check('Brave cannot be ticked', 'Browser. Tuning could slow it down' in x or bool(sh('input swipe 300 850 300 200 400') or 'Browser. Tuning' in ui()))
    tap('Thunderbird', .6)
    shot('tune-6-undoing')
    check('unticked: undone at once', bool(until(lambda: code(MAIL) != 'speed-profile', 60, 1)), code(MAIL))
    until(lambda: f'ours {MAIL}' not in prefs(), 30, .5)       # a slow machine is still at it
    time.sleep(.5)
    shot('tune-7-undone')
    check('and forgotten', f'ours {MAIL}' not in prefs() and 'Tuned by Android' not in ui())
    # What Android has tuned by itself stays as it is, ticked and unticked.
    sh(f'cmd package compile -m speed-profile -f {MAIL}')
    say(f'      by Android itself: {code(MAIL)}')
    pick(tune=[MAIL])
    open_app()
    to_result()
    until(lambda: any(MAIL in l for l in tuned_lines()), 60, .5)
    mine = f'ours {MAIL}' in prefs()
    sh(f'am start -W -f 0x10008000 -n {APP}/.SettingsActivity'); time.sleep(2)
    sh('input swipe 300 850 300 200 400'); time.sleep(1.2)
    tap('Tune for speed', 3)
    tap('Thunderbird', 8)
    shot('tune-7-android')
    check("Android's own tuning is never undone", not mine and MAIL not in re.sub(r'(?s)<string name="report">.*?</string>|<long[^>]*>', '', prefs()) and code(MAIL) == 'speed-profile' and 'Tuned by Android' in ui(), f'{mine} {code(MAIL)}')


def part_tunestop(ways=('stop', 'home')):
    """Stop ends it after the app in hand; so does going away."""
    use(K9)
    for how in ways:
        sh(f'cmd package compile -m quicken -f {MAIL}; cmd package compile -m quicken -f {K9}')
        use(MAIL)
        fill(ONE)
        pick(cache=[ONE], tune=[K9, MAIL])
        open_app()
        p = busy(3)
        ended = to_result()
        time.sleep(1)
        was = code(K9)
        t = time.time()
        if how == 'stop':
            tap('Stop', .1)
        elif how == 'home':
            sh('input keyevent HOME')
        else:
            d = f'/data/data/{ONE}/cache'
            sh(f'dd if=/dev/zero of={d}/again bs=1M count=6 2>/dev/null; chown $(stat -c %u {d}):$(stat -c %g {d}) {d}/again')
            at = saved('last_at')
            press()
            if how != 'clean again':
                time.sleep(4)
                shot('tune-8-held')
                sh('input tap 300 653')
            again = bool(until(lambda: saved('last_at') != at, 170, .2))
            took = time.time() - t
            r = saved('report', 'text')
            say(f'      the second cleanup took {took:.1f} s: ' + ' | '.join(l.strip() for l in r.splitlines() if ONE in l or 'apps: over' in l))
            if how == 'clean again':
                check('a second cleanup while Android tunes waits for it, and works', again and 'all visited' in r and 'FAILED' not in r and not files(ONE, True), f'K-9 then {was}')
            else:
                check('and can be stopped while it waits', again and took < 12 and 'stopped by hand' in r and not covered() and not pages(), f'{took:.1f} s {pages()}')
        until(lambda: tuned_lines() or how.endswith('and stop'), 120, 1)
        calm(p)
        time.sleep(15)
        l = tuned_lines()
        say(f'      {how}: K-9 {was} then, {code(K9)} later, Thunderbird {code(MAIL)}; ' + '; '.join(l))
        shot(f'tune-8-{how}')
        if how == 'clean again':
            check('and the tuning goes on after it', any(MAIL in x for x in l) and code(MAIL) == code(K9) == 'speed-profile', str(l))
        elif how != 'clean again and stop':
            check(f'{how}: only the app in hand is finished', ended and was != 'speed-profile' and len(l) == 1 and K9 in l[0] and code(K9) == 'speed-profile' != code(MAIL), str(l))


def part_tuneagain():
    """Another cleanup while Android tunes: it waits for the app in hand, can be stopped meanwhile, and the tuning goes on after it."""
    part_tunestop(('clean again', 'clean again and stop'))


def part_tunefull():
    """Little storage: a gigabyte has to stay free."""
    use(MAIL)
    sh(f'cmd package compile -m quicken -f {MAIL}')
    fill(ONE)
    pick(cache=[ONE], tune=[MAIL])
    free = int(sh('df -k /data | tail -1').split()[3])
    sh(f'dd if=/dev/zero of=/data/local/tmp/full bs=1M count={max(0, free // 1024 - 850)} 2>/dev/null; sync', timeout=180)
    say('      free: ' + sh('df -h /data | tail -1').strip())
    open_app()
    clean('tune-9-little-room')
    time.sleep(4)
    shot('tune-9-little-room')
    check('with less than 1 GB free it cleans, but tunes nothing', code(MAIL) != 'speed-profile' and not files(ONE, True) and 'less than 1 GB' in saved('report', 'text'), f'{code(MAIL)} {tuned_lines()}')
    sh('rm -f /data/local/tmp/full')


def part_update():
    """This version goes over the one that is out: every choice stays, the service stays on, and a cleanup works without setting anything up again."""
    old = '/tmp/out-now/' + os.listdir('/tmp/out-now')[0]
    v = lambda: re.search(r'versionName=(\S+)', sh(f'dumpsys package {APP}')).group(1)
    adb('uninstall', APP)
    say(f'      {os.path.basename(old)}: ' + adb('install', old).strip()[-60:])
    before = v()
    choose(cache=[ONE], sleep=[TWO])
    allow()
    fill(ONE); fill(TWO)
    open_app()
    clean('update-0-before')
    was = sh(f'cat /data/data/{APP}/shared_prefs/choice.xml')
    say('      over it: ' + adb('install', '-r', '/tmp/apks/optimized.apk').strip()[-60:])
    time.sleep(3)
    check('it goes over the version that is out', v() != before, f'{before} -> {v()}')
    check('the choices are the same', sh(f'cat /data/data/{APP}/shared_prefs/choice.xml') == was)
    # Right after an install Android now and then lists it by its class ("com.tj.optimized.PressS…") instead of its label: connected all the same.
    check('the service is on and connected', bool(until(lambda: re.search(r'label=(Optimized|com\.tj\.optimized\.Press)', sh('dumpsys accessibility')), 20, .5)) and APP in services(), services())
    check('both permissions are still there', 'allow' in sh(f'appops get {APP} GET_USAGE_STATS') and 'WRITE_EXTERNAL_STORAGE: granted=true' in sh(f'dumpsys package {APP}'))
    fill(ONE); fill(TWO)
    open_app()
    r = clean('update-1-after')
    check('a cleanup works', 'all visited' in r and not files(ONE, True) and stopped(TWO))
    shot('update-1-after')


def much(p, mb=60):
    """Data of this size, as if the app had written it, without ever opening it."""
    d = f'/data/data/{p}'
    sh(f'mkdir -p {d}/files; dd if=/dev/zero of={d}/files/much bs=1M count={mb} 2>/dev/null; chown -R $(stat -c %u:%g {d}) {d}/files; restorecon -R {d}/files; sync')


def part_named():
    """Night mode leaves the result alone, the list of apps fills after a quick tap, and the report names large apps nobody opens. The first two on the
    version that is out as well, to see that they show the difference. The first part of its emulator: no test app may have been opened before."""
    apks = (('out', '/tmp/out-now/' + os.listdir('/tmp/out-now')[0]), ('new', '/tmp/apks/optimized.apk'))
    for which, apk in apks:
        adb('uninstall', APP)
        say(f'      {which}: ' + adb('install', apk).strip()[-60:])
        choose()
        allow()
        open_app()
        clean(f'named-{which}-night')
        time.sleep(1.5)
        kept = []
        was = ui()
        say('      the result: ' + ' | '.join(x for x in re.findall(r'text="([^"]+)"', was)[:6]))
        for on in ('yes', 'no'):
            sh(f'cmd uimode night {on}'); time.sleep(3)
            kept.append(re.findall(r'text="([^"]+)"', ui())[:2] == re.findall(r'text="([^"]+)"', was)[:2])
        shot(f'named-{which}-night')
        if which == 'new':
            check('the result stays when night mode comes and goes', all(kept), str(kept))
        else:
            say(f'      {which}: the result stays: {kept}')
        sh(f'am start -W -f 0x10008000 -n {APP}/.AppsActivity --ei tab 0'); time.sleep(3)
        at = until(lambda: find('Tune'), 15, .5)
        if not at:
            check(f'{which}: the list of apps shows its tab Tune', False)
            continue
        lists = []
        p = busy(8)
        for d in (0, .3, .6, .9, 1.2, 1.6):
            sh(f'am start -W -n {APP}/.AppsActivity -f 0x10008000 --ei tab 0; sleep 2; input keyevent HOME; sleep 2; '
               f'(sleep {d}; input tap {at[0]} {at[1]}) & am start -n {APP}/.AppsActivity -f 0x30000000; wait')
            time.sleep(7)
            x = ui()
            lists.append('Lab One' in x if 'Android prepares the parts' in x else None)      # None: the tap came too early to count
            if lists[-1] is False:
                shot(f'named-{which}-list-{d}')
        calm(p)
        if which == 'new':
            check('the list is there however quick the tap', False not in lists and True in lists, str(lists))
        else:
            say(f'      {which}: the list is there: {lists}')
    for p in (ONE, TWO, THREE):
        much(p)
    sh('settings put global auto_time 0; date @$(($(date +%s) + 70 * 86400))')
    say('      the clock of the emulator: ' + sh('date').strip())
    sh(f'am start -W -n {TWO}/{APP}.lab.Screen'); time.sleep(3)
    open_app()
    clean('named-idle')
    r = until(lambda: (lambda x: x if 'big apps' in x else None)(saved('report', 'text')), 20, .5) or ''
    open(f'{OUT}/report-named-idle.txt', 'w').write(r)
    say('      ' + '\n      '.join(l for l in r.splitlines() if 'over after' in l or 'big' in l or 'opened' in l))
    check('a large app that nobody opened is named', bool(re.search(r'Lab One, \d+ MB, never opened', r)))
    check('one opened today is not, nor one with an accessibility service', 'Lab Two' not in r and 'Lab Three' not in r)
    check('nothing was done to it', sh(f'stat -c %s /data/data/{ONE}/files/much').strip() == str(60 << 20) and '1 apps' not in r and 'apps: 0 to visit' in r)
    sh(f'rm -f /data/data/{ONE}/files/much /data/data/{TWO}/files/much /data/data/{THREE}/files/much; date @{int(time.time())}')


def part_hints():
    """The hints beside the apps to put to sleep: when they were opened, what they did unseen."""
    s = http.server.ThreadingHTTPServer(('127.0.0.1', 8124), Site)
    threading.Thread(target=s.serve_forever, daemon=True).start()
    say('      network: ' + ' '.join(sorted(set(re.findall(r'type: (\w+)', sh('dumpsys connectivity'))))))
    adb('uninstall', TWO)
    # Installed eight days ago, and never opened. Android dates network use by the time of the network, so the clock goes back only for the install.
    sh('settings put global auto_time 0; date @$(($(date +%s) - 8 * 86400))')
    adb('install', '-r', '-t', '-g', '/tmp/apks/two.apk')
    sh('date @$(($(date +%s) + 8 * 86400)); settings put global auto_time 1')
    say('      two: ' + ' '.join(re.findall(r'(?:firstInstallTime|lastUpdateTime)=.*', sh(f'dumpsys package {TWO}'))) + ', now ' + sh('date').strip())
    choose()
    allow()
    sh(f'am start -W -n {ONE}/{APP}.lab.Screen'); time.sleep(2)
    sh('input keyevent HOME')
    sh(f'am start-foreground-service -n {ONE}/{APP}.lab.Awake --ei show 1')
    time.sleep(130)
    sh(f'am startservice -n {ONE}/{APP}.lab.Awake --ei show 0'); time.sleep(2)

    def sleep_list(name):
        sh(f'am force-stop {APP}; dumpsys usagestats flush')
        sh(f'am start -W -f 0x10008000 -n {APP}/.SettingsActivity'); time.sleep(2)
        tap('Put to sleep', 4)
        shot(name)
        x = ui()
        sh('input swipe 300 850 300 250 400'); time.sleep(1.5)
        shot(name + '-below')
        return x + ui()

    x = sleep_list('hints-1')
    line = re.search(r'text="([^"]*Background this week[^"]*)"', x)
    check('minutes with a running service are told', bool(re.search(r'opened today(&#10;|\n)Background this week: 2 min"', x)), line.group(1) if line else 'no such line')
    check('nothing is called unused yet', 'Busy, but not opened' not in x)
    # Now that app loads something, with nobody looking.
    adb('reverse', 'tcp:8124', 'tcp:8124')
    sh(f'dumpsys deviceidle whitelist +{TWO}; am startservice -n {TWO}/{APP}.lab.Awake --es load http://10.0.2.2:8124/big3')
    ok = until(lambda: f'{TWO} loaded' in sh('logcat -d -s lab'), 40, 1)
    say('      ' + (sh(f'logcat -d -s lab | grep "{TWO} loaded"').strip() if ok else 'nothing was loaded'))
    time.sleep(20)
    u = re.search(r'userId=(\d+)', sh(f'dumpsys package {TWO}')).group(1)
    say(f'      Android counted for {u}: ' + ' | '.join(' '.join(x.split()) for x in re.findall(rf'ident=.*uid={u} .*\n(?:.*\n){{1,3}}', sh('dumpsys netstats poll; dumpsys netstats detail')))[:500])
    x = sleep_list('hints-2')
    say('      lines: ' + ' | '.join(l for l in re.findall(r'text="([^"]+)"', x) if 'Background' in l or 'opened' in l)[:600])
    check('a busy app that was not opened for a week stands on top', 'Busy, but not opened for a week' in x and bool(re.search(r'never opened(&#10;|\n)Background this week: [\d.]+ .?B loaded"', x)))
    # Without the permission the list works, and says what is missing.
    allow(usage=False)
    x = sleep_list('hints-3-no-permission')
    check('without Usage access: no hints, and a word on how to get them', 'Background this week' not in x and 'switched on in the settings' in x)


def part_late():
    """Android holds a page back for five seconds when it is asked for in the moment of Home. It is closed again; the owner's own pages are not."""
    def info(p):
        sh(f'am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{p} -f 0x10000000')
    for own in (False, True):
        for t in (.3, .4, .5, .6, .8, 1, 1.3, 1.6):
            fresh(cache=[ONE, TWO, THREE], sleep=[ONE, TWO], own=own, service=not own)
            x, y = button()
            sh(f'input tap {x} {y}; sleep {t}; input keyevent HOME')
            until(lambda: not covered(), 5, .1)
            r = saved('report', 'text')
            if 'may still come' in r:
                break
        else:
            check('a page was asked for in the moment of Home', False, r)
            continue
        say(f'      own {own}, Home after {t} s')
        gone_at = time.time()
        time.sleep(3.2)
        info(ONE)
        until(lambda: 'settings' in front(), 5, .1)
        say(f'      its page came {time.time() - gone_at:.1f} s after the cover went; {services()}; ' + ' | '.join(l.strip() for l in r.splitlines() if 'app' in l.lower())[:700])
        check(f'own {own}: a page that comes late is closed again', bool(until(lambda: front() and 'settings' not in front() and not pages(), 5, .2)), f'{front()} {pages()}')
        time.sleep(8)
        check(f'own {own}: the service is as it was before', (f'{APP}/' in services()) != own, services())
        info(ONE); time.sleep(4)
        check(f'own {own}: a page the owner opens later stays', 'settings' in front(), front())
        sh('input keyevent BACK')


def part_calls():
    """Another app comes up at every moment of a longer cleanup, as an alarm or a call does: it always wins."""
    part_homes('lab.three', f'am start -n {THREE}/{APP}.lab.Screen')


def part_calls2():
    """The same at other moments."""
    part_homes('lab.three', f'am start -n {THREE}/{APP}.lab.Screen', .68)


def part_homes(home='launcher3', act='input keyevent HOME', first=.5):
    """Home at every moment of a longer cleanup: it always wins, and nothing comes up over the launcher afterwards."""
    for k in range(14):
        t = first + k * .37
        fresh(cache=[ONE, TWO, THREE], sleep=[ONE, TWO], more=True)
        was = saved('last_at')
        x, y = button()
        sh('logcat -G 8M; logcat -b main -b system -c')
        sh(f'input tap {x} {y}; sleep {t:.2f}; log -t lab leaving; {act}; log -t lab left')
        went = until(lambda: not covered(), 5, .1)
        time.sleep(7)       # Android holds a page back for five seconds when it is asked for right after Home
        r = saved('report', 'text')
        check(f'{home} after {t:.2f} s', bool(went) and home in front() and not pages() and saved('last_at') != was, f"{front()} {pages()} {next((l.strip() for l in r.splitlines() if 'apps: over' in l), 'no report')}")
        if home not in front():
            shot(f'homes-{t:.2f}')
            open(f'{OUT}/report-homes-{t:.2f}.txt', 'w').write(r)
            open(f'{OUT}/log-homes-{t:.2f}.txt', 'w').write(sh('logcat -d -v time -b main,system,events', 60))


def part_homeslauncher2():
    """The same at other moments."""
    part_homeslauncher(.62)


def part_homeslauncher3():
    """And at others."""
    part_homeslauncher(.75)


def part_homeslauncher(first=.5):
    """The same with the owner's launcher as the home screen."""
    global HELPER
    home = sh('cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN com.tj.launcher').strip().splitlines()[-1]
    say(f'      home {home}: ' + sh(f'cmd package set-home-activity {home}').strip())
    HELPER = 'com.tj.launcher/com.tj.launcher.TjAccessibilityService'
    fresh(cache=[ONE])
    sh('input keyevent HOME'); time.sleep(5)
    part_homes('com.tj.launcher', first=first)


# ------------------------------------------------------------------------------------------------ the owner's keyboard and its copies

SWOOP = 'app.swoop.keyboard'
KEYS = f'{SWOOP}/.KeysService'
LATIN = 'com.android.inputmethod.latin/.LatinIME'
CLIPS = f'/data/data/{SWOOP}/files/clipboard.txt'
D = 170 / 160


def keyboard(k=KEYS):
    """This keyboard is the one in use, shown even though the emulator has a real one."""
    sh('settings put secure show_ime_with_hard_keyboard 1')
    until(lambda: k.split('/')[0] in sh('ime list -a -s'), 30, 1)
    sh(f'ime enable {k}; ime set {k}')
    ok = until(lambda: sh('settings get secure default_input_method').strip().split('/')[0] == k.split('/')[0], 10, .5)
    if not ok:
        say('      the keyboard could not be chosen: ' + sh('settings get secure default_input_method').strip())
    return ok


def copy(text, app=ONE, sensitive=False):
    """A copy, made by an app in front as the owner makes it."""
    sh(f"am start -W --activity-clear-task -n {app}/{APP}.lab.Screen --es copy '{text}'" + (' --ez sensitive true' if sensitive else ''))
    time.sleep(1.2)


def typing(web=False, app=THREE):
    """An empty text box with the keyboard under it."""
    sh('logcat -b main -b system -c')
    sh(f'am start -W --activity-clear-task -n {app}/{APP}.lab.Screen --ez {"web" if web else "typing"} true')
    ok = until(lambda: 'ready to type' in sh('logcat -d -s lab') and 'mInputShown=true' in sh('dumpsys input_method'), 15, .4)
    time.sleep(2.5)      # the first words on the strip come from the disk
    if not ok:
        say('      no keyboard on the screen')
    return ok


def field():
    """What stands in the text box now."""
    m = re.findall(r'field=\[(.*?)\]', sh('logcat -d -s lab'), re.S)
    return m[-1] if m else ''


def keys_top():
    """The top edge of the keyboard's window."""
    for b in re.split(r'\n\s*Window #\d+ ', sh('dumpsys window windows')):
        if 'InputMethod' in b.split('\n', 1)[0]:
            m = re.search(r'mFrame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b) or re.search(r'frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
            if m:
                return int(m.group(2))
    return None


def strip(name):
    """Where the boxes above the keys are: (y, the clipboard button's x, the first box's x). The buttons are spread out when no box is shown."""
    p = shot(name)
    top = keys_top()
    if top is None:
        return None
    y = round(top + (22 + 5 + 17) * D)
    i = Image.open(p).convert('RGB')
    left = (5 + 3 * 40 + 3) * D
    w = i.size[0]
    box = max(abs(a - b) for a, b in zip(i.getpixel((round(left + 6 * D), y)), i.getpixel((2, y)))) > 6
    return y, round((5 + 60) * D) if box else w // 2, round(left + 40 * D)


def offered(name):
    """Taps the first box above the keys, and says what that wrote."""
    typing()
    s = strip(name)
    if not s:
        return '?'
    sh(f'input tap {s[2]} {s[0]}')
    time.sleep(.8)
    return field()


def panel(name, card=0, x=80, dy=28):
    """Opens the keyboard's own clipboard and taps a card; says what that wrote."""
    typing()
    s = strip(name + '-keys')
    if not s:
        return '?'
    sh(f'input tap {s[1]} {s[0]}')
    time.sleep(.8)
    p = shot(name)
    top = keys_top()
    sh(f'input tap {round((x + card * 282) * D)} {round(top + (22 + 44 + 6 + dy) * D)}')
    time.sleep(.8)
    return field()


def held():
    """The copies in the keyboard's own file."""
    return [l for l in sh(f'cat {CLIPS} {CLIPS}.tmp 2>/dev/null').splitlines() if l[:2] in ('P ', 'N ')]


def key_paste(web=False):
    """Paste by a paste key, which asks no menu first: whatever an app would still give."""
    typing(web)
    if web:
        sh('input tap 200 200')
        time.sleep(1.5)
    sh('input keyevent 279')
    time.sleep(1)
    return field()


def part_swoopold():
    """What the owner saw: the versions that are out, one press, and what can still be pasted."""
    old = '/tmp/out-now/' + sorted(os.listdir('/tmp/out-now'))[-1]
    adb('uninstall', APP)
    say(f'      {os.path.basename(old)}: ' + adb('install', old).strip()[-40:] + '; Swoop: ' + adb('install', '-r', '/tmp/swoop-old/' + os.listdir('/tmp/swoop-old')[0]).strip()[-40:])
    keyboard()
    choose(cache=[ONE])
    allow()
    typing()
    for t in ('first-copy', 'second-copy', 'third-copy'):
        copy(t)
    time.sleep(1)
    say(f'      before: file {held()}')
    a = offered('swoopold-1-strip')
    b = panel('swoopold-2-panel')
    say(f"      before: the first box writes '{a}', the first card '{b}', a paste key '{key_paste()}', in a web page '{key_paste(True)}'")
    copy('fourth-copy')
    open_app()
    r = clean('swoopold')
    shot('swoopold-3-result')
    say('      ' + ' | '.join(l.strip() for l in r.splitlines() if 'clipboard' in l) + f' ; cell: {re.findall("Clipboard, ([^" + chr(34) + "]*)", ui())}')
    say(f'      after: file {held()}')
    say(f"      after: Android's own clipboard {paste()}")
    say(f"      after: a paste key writes '{key_paste()}', in a web page '{key_paste(True)}'")
    a = offered('swoopold-4-strip')
    b = panel('swoopold-5-panel')
    say(f"      after: the first box writes '{a}', the first card '{b}'")
    check('the last copy is still offered above the keys', a == 'fourth-copy', a)
    check('the list in the keyboard is still there', 'copy' in b and len(held()) >= 3, b)



def swoop(new=True):
    """The keyboard that is out, or the new one; nothing left of the one before."""
    d = '/tmp/swoop-new' if new else '/tmp/swoop-old'
    adb('uninstall', SWOOP)
    say(f'      {"new" if new else "old"} Swoop: ' + adb('install', f'{d}/{sorted(f for f in os.listdir(d) if f.endswith(".apk"))[0]}').strip()[-20:] + ' '
        + ' '.join(re.findall(r'versionName=(\S+)', sh(f'dumpsys package {SWOOP}'))[:1]))
    return keyboard()


def cell():
    """What the Clipboard box says."""
    m = re.search(r'content-desc="Clipboard, ([^"]*)"', ui())
    return m.group(1) if m else '?'


def noted(r):
    return ' | '.join(l.strip() for l in r.splitlines() if 'clipboard' in l)


def gone(name, tag):
    """Nothing can be pasted: not from Android, not above the keys, not from the keyboard's list; and its file holds nothing."""
    check(f'{name}: the keyboard keeps no file of copies', not held(), str(held()))
    c = paste()
    check(f"{name}: Android's clipboard is empty", blank(c), str(c))
    k = key_paste()
    check(f'{name}: a paste key writes nothing', k == '', k)
    a, b = offered(f'{tag}-strip'), panel(f'{tag}-panel')
    check(f'{name}: not above the keys', 'copy' not in a, a)
    check(f"{name}: not in the keyboard's list", 'copy' not in b, b)


def part_swoop():
    """One press takes every copy: Android's, and all that the owner's keyboard keeps."""
    if not swoop():
        check('Swoop is the keyboard in use', False)
        return
    choose(cache=[ONE])
    allow()
    typing()
    copy('first-copy')
    copy('second-copy')
    typing()
    s = strip('swoop-0-strip')
    sh(f'input tap {s[1]} {s[0]}'); time.sleep(.8)
    top = keys_top()
    sh(f'input tap {round(262 * D)} {round(top + (22 + 44 + 6 + 17) * D)}'); time.sleep(.8)
    shot('swoop-1-pinned')
    copy('third-copy')
    copy('hidden-copy', sensitive=True)
    time.sleep(1)
    h = held()
    check('before: copies are kept, one is pinned, the hidden one is not in the file', any(l[0] == 'P' and 'second' in l for l in h) and len(h) == 3 and 'hidden' not in str(h), str(h))
    check('before: the last one is offered above the keys', offered('swoop-2-strip') == 'hidden-copy')
    open_app()
    check('before: the box says so', cell() == 'Holds a copy', cell())
    r = clean('swoop')
    shot('swoop-3-result')
    check('the box says Emptied', cell() == 'Emptied', cell())
    check('the report names both', r.count('Android nothing left, Swoop nothing left') == 2, noted(r))
    gone('after the press', 'swoop-4')
    sh(f'kill -9 {pid(SWOOP)}'); time.sleep(3)
    gone('after a new start of the keyboard', 'swoop-5')
    open_app()
    check('the box says Empty now', cell() == 'Empty', cell())
    # Everything goes on as before.
    copy('next-copy')
    time.sleep(1)
    check('the next copy is offered', offered('swoop-6-strip') == 'next-copy')
    check('and kept', 'next-copy' in str(held()) and panel('swoop-6-panel') == 'next-copy', str(held()))
    copy('other-copy')
    time.sleep(1)
    check('a copy that takes its place on the clipboard leaves the list alone', 'next-copy' in str(held()) and 'other-copy' in str(held()), str(held()))
    sh(f'am start -W --activity-clear-task -n {ONE}/{APP}.lab.Screen --ez clear true'); time.sleep(1.2)
    a = offered('swoop-7-strip')
    check("another app empties Android's clipboard: the last copy is not offered any more", 'copy' not in a, a)
    check('and the list stays', panel('swoop-7-panel') == 'other-copy' and len(held()) == 2, str(held()))
    sh('logcat -b main -b system -c')
    sh(f'am start -W --activity-clear-task -n {TWO}/{APP}.lab.Screen --ez stranger true')
    until(lambda: sh('logcat -d -s lab').count('stranger named') == 2, 10, .5)
    m = re.findall(r'stranger named=(\w+) answer=(\d)', sh('logcat -d -s lab'))
    check('no other app can order that', sorted(m) == [('false', '0'), ('true', '0')] and len(held()) == 2, f'{m} {held()}')
    open_app()
    check("Android's clipboard is empty, Swoop's list is not: the box does not say Empty", cell() == 'Holds a copy', cell())
    r = clean('swoop-again')
    check('emptied', cell() == 'Emptied' and not held(), f'{cell()} {held()}')
    # A copy that another app brings while the result is on the screen.
    sh(f'am startservice -n {TWO}/{APP}.lab.Awake --es copy late-copy'); time.sleep(1.5)
    shot('swoop-8-late')
    check('a copy that comes in later is told', cell() == 'Holds a new copy', cell())
    r = clean('swoop-late')
    check('and goes with the next press', cell() == 'Emptied' and not held(), f'{cell()} {held()}')
    say(f'      crashes of Swoop: {sh("logcat -d -b crash").count("Process: " + SWOOP)}')
    check('Swoop never crashed', f'Process: {SWOOP}' not in sh('logcat -d -b crash'))


def part_swoopodd():
    """The keyboard is not running, not the one in use, asleep, older, or not there; and its history is switched off."""
    swoop()
    choose()
    allow()
    typing()

    def two():
        typing(); copy('first-copy'); copy('last-copy'); time.sleep(1)

    two()
    open_app(); button()
    p = pid(SWOOP)
    was = saved('last_at')
    x, y = button()
    sh(f'kill -9 {p}; input tap {x} {y}')
    until(lambda: saved('last_at') != was, 30, .2)
    r = saved('report', 'text')
    check('its process had just ended: all gone', bool(p) and cell() == 'Emptied' and not held(), f'{cell()} {held()} {noted(r)}')
    gone('its process had just ended', 'odd-1')

    two()
    f = f'/data/data/{SWOOP}/shared_prefs/settings.xml'
    say('      ' + sh(f'ls /data/data/{SWOOP}/shared_prefs').replace('\n', ' '))
    sh(f"am start -W -n {SWOOP}/.SetupActivity"); time.sleep(2)
    for _ in range(6):
        if find('Clipboard history'):
            break
        sh('input swipe 300 800 300 300 300'); time.sleep(.8)
    tap('Clipboard history', 1)
    shot('odd-2-switched-off')
    typing(); copy('memory-copy'); time.sleep(1)
    h = held()
    check('history off: the older ones are in the file still, the new one only in memory', len(h) == 2 and 'memory' not in str(h), str(h))
    check('history off: it is offered', offered('odd-2-strip') == 'memory-copy')
    open_app()
    r = clean('odd-2')
    check('history off: all gone', cell() == 'Emptied' and not held(), f'{cell()} {held()} {noted(r)}')
    a = offered('odd-2-strip-after')
    check('history off: not above the keys', 'copy' not in a, a)
    swoop()
    choose(); allow()

    two()
    keyboard(LATIN)
    open_app()
    r = clean('odd-3')
    check('another keyboard is in use: all gone', cell() == 'Emptied' and not held(), f'{cell()} {held()} {noted(r)}')
    keyboard()
    gone('and with Swoop back in use', 'odd-3')

    two()
    sh(f'am force-stop {SWOOP}'); time.sleep(1.5)
    check('it is asleep, and its file is there', stopped(SWOOP) and len(held()) == 2, str(held()))
    open_app()
    r = clean('odd-4')
    check('asleep: all gone', cell() == 'Emptied' and not held(), f'{cell()} {held()} {noted(r)}')

    swoop(new=False)
    two()
    open_app()
    shot('odd-5-before')
    check('an older Swoop: the box does not say that all is well', cell() == 'Holds a copy', cell())       # Android's own clipboard holds one too
    sh(f'am start -W --activity-clear-task -n {ONE}/{APP}.lab.Screen --ez clear true'); time.sleep(1)
    open_app()
    x = ui()
    check("an older Swoop, and Android's clipboard empty: that is no 'All clean'", 'Clipboard, Update Swoop' in x and 'All clean' not in x, cell())
    r = clean('odd-5')
    shot('odd-5-result')
    x = ui()
    check('an older Swoop: it is said plainly', 'Clipboard, Update Swoop' in x and 'still has its own copies' in x and len(held()) == 2, f'{cell()} {noted(r)}')
    c = paste()
    check("an older Swoop: Android's clipboard is emptied all the same", blank(c), str(c))
    say('      updated over it: ' + adb('install', '-r', '/tmp/swoop-new/' + os.listdir('/tmp/swoop-new')[0]).strip()[-20:])
    time.sleep(3)
    h = held()
    open_app()
    r = clean('odd-6')
    check('after the update of Swoop: all gone', len(h) == 2 and cell() == 'Emptied' and not held(), f'{h} -> {cell()} {held()} {noted(r)}')

    # Asleep, with copies in its file, before the press: nobody claims to know.
    two()
    sh(f'am start -W --activity-clear-task -n {ONE}/{APP}.lab.Screen --ez clear true'); time.sleep(1)
    keyboard(LATIN); sh(f'am force-stop {SWOOP}'); time.sleep(1)
    open_app()
    x = ui()
    check('asleep, before the press: the box does not say Empty', 'Clipboard, Swoop is asleep' in x and 'All clean' not in x and stopped(SWOOP), cell())
    clean('odd-6b')
    check('and after it, all is gone', cell() == 'Emptied' and not held(), f'{cell()} {held()}')
    keyboard()

    # It hangs: no answer comes.
    two()
    open_app()
    p = pid(SWOOP)
    sh(f'kill -STOP {p}')
    t = time.time()
    r = clean('odd-6c')
    took = time.time() - t
    sh(f'kill -CONT {p}')
    shot('odd-6c-silent')
    x = ui()
    check('it hangs: the end comes all the same, and it is said', 'did not answer' in r and took < 25 and ('No answer from Swoop' in x or cell() in ('Emptied', 'Holds a new copy')), f'{took:.0f} s {cell()} {noted(r)}')
    time.sleep(3)
    open_app()
    r = clean('odd-6d')
    check('and the next press empties it', cell() == 'Emptied' and not held(), f'{cell()} {held()} {noted(r)}')

    adb('uninstall', SWOOP); time.sleep(1)
    copy('last-copy')
    open_app()
    check('without Swoop: the box knows of the copy', cell() == 'Holds a copy', cell())
    r = clean('odd-7')
    x = cell()
    c = paste()
    check('without Swoop: emptied as before', x == 'Emptied' and blank(c), f'{x} {noted(r)} {c}')
    check('Swoop never crashed', f'Process: {SWOOP}' not in sh('logcat -d -b crash'))


def middle(v):
    v = sorted(v)
    return v[len(v) // 2] if v else 0


def compare(n, kinds, most):
    say(f'      {"":26}{"out":>8}{"new":>8}   (middle value; ms, and KB for memory)')
    for k in kinds:
        a, b = n['out', k], n['new', k]
        say(f'      {k:26}{middle(a):>8}{middle(b):>8}   {sorted(a)} {sorted(b)}')
    for k in kinds:
        a, b = middle(n['out', k]), middle(n['new', k])
        check(f'{k}: no more than before', len(n['out', k]) > 0 and len(n['new', k]) > 0 and b - a <= most[k], f'{a} -> {b}')


def ticks(p):
    """What a process has used of the processor, in ms."""
    f = sh(f'cat /proc/{p}/stat').rsplit(')', 1)[-1].split()
    return (int(f[11]) + int(f[12])) * 10 if len(f) > 12 else 0


def part_swoopcost():
    """The keyboard that is out against the new one, in turns on the same emulator. Cold: chosen while its process does not exist and a text box waits. Warm: it runs, and a text box is opened."""
    kinds = ('cold: until it is shown', 'cold: processor', 'cold: memory', 'warm: until it is shown', 'warm: processor for 5', 'an idle half minute')
    n = {(w, k): [] for w in ('out', 'new') for k in kinds}
    shown = lambda: 'mInputShown=true' in sh('dumpsys input_method | grep mInputShown')
    for lap in range(4):
        for w in ('out', 'new') if lap % 2 == 0 else ('new', 'out'):
            swoop(new=w == 'new')
            typing()
            for i in range(5):
                keyboard(LATIN)
                sh(f'am force-stop {SWOOP}')
                sh(f'am start -W --activity-clear-task -n {THREE}/{APP}.lab.Screen --ez typing true')
                until(shown, 15, .1); time.sleep(2)
                sh(f'ime enable {KEYS}')
                t = time.time()
                sh(f'ime set {KEYS}')
                until(lambda: keys_top() is not None and pid(SWOOP) and re.search(r'mCurId=' + re.escape(SWOOP), sh('dumpsys input_method')) and shown() and 'mVisibleBound=true' in sh('dumpsys input_method'), 20, .05)
                took = int((time.time() - t) * 1000)
                time.sleep(5)
                p = pid(SWOOP)
                if i or lap:        # the very first start after the install is another matter
                    n[w, kinds[0]].append(took)
                    n[w, kinds[1]].append(ticks(p))
                    m = re.search(r'TOTAL\s+(\d+)', sh(f'dumpsys meminfo {p}'))
                    if m:
                        n[w, kinds[2]].append(int(m.group(1)))
            p = pid(SWOOP)
            c = ticks(p)
            for i in range(5):
                sh('input keyevent HOME'); time.sleep(1)
                t = time.time()
                sh(f'am start -W --activity-clear-task -n {THREE}/{APP}.lab.Screen --ez typing true')
                until(shown, 20, .05)
                n[w, kinds[3]].append(int((time.time() - t) * 1000))
                time.sleep(1)
            n[w, kinds[4]].append(ticks(p) - c)
            if lap > 1:
                sh('input keyevent HOME'); time.sleep(2)
                c = ticks(p); time.sleep(30)
                n[w, kinds[5]].append(ticks(p) - c)
    compare(n, kinds, dict(zip(kinds, (100, 80, 2000, 60, 60, 20))))


def part_swoopcostme():
    """Optimized: the version that is out against the new one, both beside the same keyboard (1.2 was the first that asks it)."""
    apks = {'out': '/tmp/out-now/' + os.listdir('/tmp/out-now')[0], 'new': '/tmp/apks/optimized.apk'}
    kinds = ('opened', 'emptied', 'cleaned', 'an idle half minute')
    n = {(w, k): [] for w in apks for k in kinds}
    for lap in range(4):
        for w in ('out', 'new') if lap % 2 == 0 else ('new', 'out'):
            adb('uninstall', APP); adb('install', apks[w])
            swoop()
            choose(); allow()
            open_app(4)
            for i in range(5):
                sh(f'input keyevent HOME; am force-stop {APP}'); time.sleep(1)
                m = re.search(r'TotalTime: (\d+)', sh(f'am start -W -n {APP}/.MainActivity'))
                if m and i:
                    n[w, 'opened'].append(int(m.group(1)))
                time.sleep(1.2)
            typing(); copy('first-copy'); copy('last-copy')
            open_app(); button()
            for i in range(2):
                m = re.search(r'over after (\d+) ms', clean(f'cost-{lap}-{w}-{i}'))
                if m:
                    n[w, 'emptied'].append(int(m.group(1)))
                sh('input keyevent HOME'); time.sleep(1); open_app()
            fresh(cache=[ONE, TWO], sleep=[ONE, TWO])
            m = re.search(r'over after (\d+) ms', clean(f'cost-{lap}-{w}-apps'))
            if m:
                n[w, 'cleaned'].append(int(m.group(1)))
            if lap > 1:
                sh('input keyevent HOME'); time.sleep(4)
                p = pid(APP)
                c = ticks(p) if p else 0
                time.sleep(30)
                n[w, 'an idle half minute'].append(ticks(p) - c if p else 0)
    compare(n, kinds, {'opened': 50, 'emptied': 400, 'cleaned': 500, 'an idle half minute': 20})


# ------------------------------------------------------------------------------------------------

say(sh('getprop ro.build.fingerprint; getprop ro.product.cpu.abi; getprop ro.config.low_ram; wm size; wm density; settings get system font_scale').replace('\n', ' | '))
sh('settings put global window_animation_scale 1; settings put global transition_animation_scale 1; settings put global animator_duration_scale 1; settings put global hide_error_dialogs 1')
sh('logcat -b crash -c')      # from here on a crash stays until the end of its part has read it
for name in os.environ.get('PARTS', 'look').split(','):
    say(f'\n== {name}')
    t = time.time()
    try:
        globals()['part_' + name]()
    except Exception as e:
        import traceback
        say(traceback.format_exc())
        shot(f'{name}-broke')
        check(f'{name} ran to its end', False, repr(e))
    crash = sh('logcat -d -b crash')
    if APP + '\n' in crash or f'Process: {APP},' in crash or f'ANR in {APP}' in sh('logcat -d -s ActivityManager'):
        open(f'{OUT}/crash-{name}.txt', 'w').write(crash)
        check(f'{name}: no crash', False)
    sh('logcat -b crash -c')
    say(f'      ({time.time() - t:.0f} s)')
say(f'\n{len(bad)} failed: {bad}' if bad else '\nall passed')
sys.exit(1 if bad else 0)
