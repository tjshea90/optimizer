#!/usr/bin/env python3
"""Measures, on an Android 10 Go emulator, what could make the tablet faster. Parts (comma list in PARTS):
compile, quiet, web, ram, sleep, cache, page, storage, stay. Results: out/results.txt (tables), out/raw.csv (every sample).
Everything it changes, it changes inside the emulator."""
import glob, http.server, os, re, statistics as st, subprocess, threading, time, traceback
os.makedirs('out', exist_ok=True)
PROBE = 'com.tj.optimized.probe'
HOGS = [f'com.tj.optimized.hog{i}' for i in range(1, 6)]
SLOW = int(os.environ.get('SLOW') or 40)
ROUNDS = int(os.environ.get('ROUNDS') or 0)
lines = []


def say(s=''):
    print(s, flush=True)
    lines.append(str(s))
    open('out/results.txt', 'w').write('\n'.join(lines) + '\n')


def raw(*a):
    open('out/raw.csv', 'a').write(','.join(str(x) for x in a) + '\n')


def adb(*a, timeout=120):
    try:
        r = subprocess.run(['adb', *a], capture_output=True, timeout=timeout)
        return (r.stdout + r.stderr).decode('utf8', 'replace').replace('\r', '').strip()
    except subprocess.TimeoutExpired:
        return 'TIMEOUT'


def sh(c, timeout=120):
    return adb('shell', c, timeout=timeout)


def until(f, secs, step=.5):
    end = time.time() + secs
    while time.time() < end:
        v = f()
        if v:
            return v
        time.sleep(step)
    return None


def num(k, s, d=None):
    m = re.search(k, s, re.M)
    return float(m[1]) if m else d


def med(v, n=0):
    v = [x for x in v if x is not None]
    if not v:
        return '-'
    if len(v) < 4:
        return f'{st.median(v):.{n}f} ({min(v):.{n}f}-{max(v):.{n}f})'
    q = st.quantiles(v, n=4)
    return f'{st.median(v):.{n}f} [{q[0]:.{n}f}-{q[2]:.{n}f}]'


def shot(name):
    with open(f'out/{name}.png', 'wb') as f:
        f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)


# ------------------------------------------------------------------ the emulator's processors, slowed from outside (the method of the Launcher repository's lab)
CG = '/sys/fs/cgroup/speedlab'
vcpus = []


def root(c):
    return subprocess.run(['sudo', 'bash', '-c', c], capture_output=True, text=True)


def bench():
    return sh('S=$(date +%s%N); i=0; while [ $i -lt 60000 ]; do i=$((i+1)); done; E=$(date +%s%N); echo $(((E-S)/1000000))')


def throttle(q):
    """q percent of each virtual processor's time; None = full speed."""
    if not vcpus:
        pid = subprocess.run(['pgrep', '-f', 'qemu-system'], capture_output=True, text=True).stdout.split()[0]
        root(f'mkdir -p {CG}; echo {pid} > {CG}/cgroup.procs')
        for t in glob.glob(f'/proc/{pid}/task/*'):
            try:
                g = int(open(t + '/stat').read().rsplit(')', 1)[1].split()[40])     # guest time: only a processor's thread has it
            except (OSError, ValueError, IndexError):
                continue
            if g > 100:
                vcpus.append(os.path.basename(t))
        for i in range(len(vcpus)):
            root(f'mkdir -p {CG}/v{i}; echo threaded > {CG}/v{i}/cgroup.type')
        root(f'echo +cpu > {CG}/cgroup.subtree_control')
        for i, t in enumerate(vcpus):
            root(f'echo {t} > {CG}/v{i}/cgroup.threads')
    for i in range(len(vcpus)):
        root(f'echo "{"max" if q is None else q * 100} 10000" > {CG}/v{i}/cpu.max')
    say(f'      processors: {len(vcpus)} at {q or 100} %; fixed work {bench()} ms')


# ------------------------------------------------------------------ measuring
ACT = {}


def act(p):
    if p not in ACT:
        a = sh(f'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER {p} | tail -1')
        ACT[p] = a if '/' in a else None
    return ACT[p]


def busy():
    """Milliseconds all processors together have worked since Android started."""
    f = sh('head -1 /proc/stat').split()
    return (sum(int(x) for x in f[1:4]) + int(f[6]) + int(f[7])) * 10


def cpu(p):
    """Main thread and all threads of an app, ms: from schedstat, or in steps of 10 ms from stat where the kernel has no schedstat."""
    r = sh(f"P=$(pidof {p} | cut -d' ' -f1); [ -n \"$P\" ] && {{ cat /proc/$P/task/$P/schedstat; echo ==; cat /proc/$P/task/*/schedstat; echo ==; cat /proc/$P/task/$P/stat; echo ==; cat /proc/$P/stat; }} 2>/dev/null").split('==')
    if len(r) < 4:
        return None, None

    def ns(x):
        return [int(i.split()[0]) for i in x.strip().splitlines() if re.match(r'\d+ \d+ \d+$', i.strip())]

    def ticks(x):
        i = x.rsplit(')', 1)[-1].split()
        return (int(i[11]) + int(i[12])) * 10 if len(i) > 12 else None
    m, t = ns(r[0]), ns(r[1])
    return (m[0] / 1e6, sum(t) / 1e6) if m and m[0] and t else (ticks(r[2]), ticks(r[3]))


def start(p, wait=5, fresh=True):
    if fresh:
        sh(f'am force-stop {p}')
        time.sleep(.8)
    sh('logcat -c')
    b = busy()
    r = sh(f'am start -W -n {act(p)}')
    time.sleep(wait)
    m, a = cpu(p)
    b = busy() - b
    d = [int(x[0] or 0) * 1000 + int(x[1]) for x in
         re.findall(r'Displayed \S+?(?: for user 0)?: \+(?:(\d+)s)?(\d+)ms', sh('logcat -d -v brief -s ActivityTaskManager ActivityManager'))]
    t = num(r'TotalTime: (\d+)', r)
    return dict(ms=max(d) if d else t, total=t, cold='LaunchState: COLD' in r, main=m, all=a, busy=b)


def pss(p):
    return (num(r'TOTAL\s+(\d+)', sh(f'dumpsys meminfo {p}')) or 0) / 1024


def probe(do, i, wait=600, **k):
    """Asks the ordinary app to do something and returns the lines that it writes to the log."""
    x = ''.join(f' --ez {a} {str(b).lower()}' if isinstance(b, bool) else f' --ei {a} {b}' if isinstance(b, int) else f' --es {a} {b}' for a, b in k.items())
    said = sh(f'am start --activity-clear-task -n {PROBE}/{PROBE}.Probe --es do {do} --es id {i}{x}')     # without the flag Android may only bring the old one to the front
    r = until(lambda: re.findall(rf'SPROBE.*?: ({do} {i} .*)', sh('logcat -d -s SPROBE')), wait, 1)
    time.sleep(.5)
    if not r:
        say(f'      NO ANSWER to {do} {i}: ' + said[-200:].replace('\n', ' / ') + ' ' + sh('logcat -d | grep -E "SPROBE|avc.*probe|dex2oat|DexOpt" | tail -5')[-900:])
    return re.findall(rf'SPROBE.*?: ({do} {i} .*)', sh('logcat -d -s SPROBE')) if r else []


def dexopt(p):
    return sh(f"dumpsys package dexopt | sed -n '/\\[{p}\\]/,/^  \\[/p'")


def status(p):
    return ' '.join(sorted(set(re.findall(r'\[status=([^\]]*)\]', dexopt(p))))) or '?'


def reason(p):
    return ' '.join(sorted(set(re.findall(r'\[reason=([^\]]*)\]', dexopt(p))))) or '?'


def odex(p):
    d = os.path.dirname(sh(f'pm path {p}').split('\n')[0].replace('package:', ''))
    f = sh(f'ls -l {d}/oat/*/')
    if d.startswith('/system'):      # a system app that was compiled later keeps its machine code here
        f = re.sub(r'\.dex', '.odex', sh(f"ls -l /data/dalvik-cache/*/system@{'@'.join(d.split('/')[2:])}@*")) + '\n' + ('' if 'classes' in sh(f"ls /data/dalvik-cache/*/ | grep {d.split('/')[-1]}@") else f)
    return sum(int(x) for x in re.findall(r'\s(\d+)\s+\d{4}-\d\d-\d\d \d\d:\d\d\s+\S+\.(?:odex|vdex|art)', f)) / 1e6


def here(*names):
    return [p for p in names if p in PK and act(p)]


def install():
    for a in sorted(glob.glob('/tmp/apks/*.apk')):
        t = time.time()
        r = adb('install', '-r', '-g', a, timeout=400)
        say(f'      install {os.path.basename(a)} {os.path.getsize(a) >> 20} MB: {r.splitlines()[-1][:120] if r else "?"} {time.time() - t:.0f} s')


INTO = {'io.github.tjshea90.ytlite': 'input tap 571 54; sleep 3'}      # from the first screen to one that scrolls (its settings)


def use(p):
    """A little use of the app, so that Android collects a profile, and then makes it write the profile down."""
    sh(f'am start -W -n {act(p)}')
    time.sleep(9)
    sh(INTO.get(p, 'true'))
    for _ in range(3):
        sh('input swipe 300 800 300 250 200; sleep 1; input swipe 300 250 300 800 200; sleep 1')
    sh('input swipe 500 500 80 500 200')
    time.sleep(3)
    sh(f'for i in $(pidof {p}); do kill -s USR1 $i; done')
    time.sleep(3)
    sh('input keyevent HOME')


BIG = ['org.telegram.messenger.web', 'org.telegram.messenger', 'net.thunderbird.android', 'com.fsck.k9', 'io.github.tjshea90.ytlite',
       'com.google.samples.apps.nowinandroid.demo']
BRAVE = 'com.brave.browser_beta'


# ------------------------------------------------------------------ the parts
def part_compile():
    """Can an ordinary app have Android compile another app, and what does that bring?"""
    rounds, per = ROUNDS or 4, 4
    apps = here(*BIG, BRAVE, *os.environ.get('SYS', '').split(','))
    if BRAVE in apps:
        brave()
    say('      just installed: ' + '; '.join(f'{p}: {status(p)} ({reason(p)}) {odex(p):.1f} MB' for p in apps))
    for p in apps:
        for _ in range(3):
            use(p)
            sh(f'am force-stop {p}')
            time.sleep(1)
        say(f'      {p}: profile {sh(f"stat -c %s /data/misc/profiles/cur/0/{p}/primary.prof")} bytes; the ordinary app sees: {probe("state", f"a{len(lines)}", 20, pkg=p)[:1]}')
    table = ['| app | state | start to screen, ms | processor time in the first 5 s, ms | memory, MB | machine code, MB |', '|' + ' - |' * 6]
    for n, p in enumerate(apps):
        got = {'as installed': [], 'compiled': [], 'whole': []}
        size, mem = {}, {}
        for r in range(rounds):
            for s in (['as installed', 'compiled'] if r % 2 == 0 else ['compiled', 'as installed']):
                sh(f'am force-stop {p}')
                sh(f'cmd package compile -m quicken -f {p}', 600)     # what an install without a profile leaves behind
                if s == 'compiled':
                    if r == 0:
                        throttle(SLOW)
                    b, t = busy(), time.time()
                    x = probe('compile', f'c{n}{r}', 300, pkg=p, filter='speed-profile')
                    if r == 0:
                        say(f'      {x[:1]}; all processors {busy() - b} ms, {time.time() - t:.0f} s at the slowed speed; Android says {status(p)} ({reason(p)}); the ordinary app sees '
                            f'{probe("state", f"b{n}{r}", 20, pkg=p)[:1]}')
                        b, t = busy(), time.time()
                        x = probe('compile', f'n{n}{r}', 300, pkg=p, filter='speed-profile', force=False)
                        say(f'      asked once more, nothing new to do: {x[:1]}; all processors {busy() - b} ms, {time.time() - t:.0f} s')
                        throttle(None)
                size[s] = odex(p)
                throttle(SLOW)
                start(p)
                for _ in range(per):
                    d = start(p)
                    got[s].append(d)
                    raw('compile', p, s, r, d['ms'], d['main'], d['all'], d['busy'])
                if r == 0:
                    shot(f'compile-{p}-{s}')
                mem[s] = pss(p)
                throttle(None)
        sh(f'cmd package compile -m verify -f {p}', 600)
        b, t = busy(), time.time()
        sh(f'cmd package compile -m speed -f {p}', 900)
        say(f'      whole app compiled at full speed: {time.time() - t:.0f} s, processors {busy() - b} ms')
        size['whole'] = odex(p)
        throttle(SLOW)
        start(p)
        for _ in range(6):
            d = start(p)
            got['whole'].append(d)
            raw('compile', p, 'whole', 9, d['ms'], d['main'], d['all'], d['busy'])
        mem['whole'] = pss(p)
        throttle(None)
        for s in got:
            table.append(f"| {p} | {s} | {med([x['ms'] for x in got[s]])} | {med([x['all'] for x in got[s]])} | {mem[s]:.0f} | {size[s]:.1f} |")
            say(table[-1])
        sh(f'am force-stop {p}')
    say(f'\nRESULT compile ({rounds * per} starts per state, whole: 6; processors at {SLOW} %)\n' + '\n'.join(table))


def bound():
    return ''.join(re.findall(r'Bound services:\{[^\n]*', sh('dumpsys accessibility')))[:160]


def part_quiet():
    """Does an accessibility service that is on, but listens to nothing, slow other apps? And one that is on but not listed?"""
    apps = here('com.google.samples.apps.nowinandroid.demo', 'io.github.tjshea90.ytlite', 'net.thunderbird.android', 'com.android.settings')
    arms = {'none': '', 'listed': f'{PROBE}/{PROBE}.Loud', 'unlisted': f'{PROBE}/{PROBE}.Quiet'}
    for p in apps:
        if p != 'com.android.settings':
            say(f'      {p}: ' + sh(f'cmd package compile -m speed -f {p}', 900))
        sh(f'am start -W -n {act(p)}')
        time.sleep(8)
        sh(INTO.get(p, 'true'))
        sh('input swipe 300 820 300 260 180; sleep 1')
        shot('quiet-' + p)
        sh(f'am force-stop {p}')
    throttle(SLOW)
    table = ['| app | accessibility service | main thread, 12 swipes, ms | all threads, ms | slow frames, % | 90th percentile frame, ms | start to screen, ms |', '|' + ' - |' * 7]
    order = list(arms)
    for p in apps:
        got = {a: [] for a in arms}
        for r in range(ROUNDS or 9):
            for a in order[r % 3:] + order[:r % 3]:
                sh(f"settings put secure enabled_accessibility_services '{arms[a]}'; settings put secure accessibility_enabled {1 if arms[a] else 0}")
                time.sleep(2.5)
                if r == 0:
                    say(f'      {a}: {bound()}')
                d = start(p, 5)
                sh(INTO.get(p, 'true'))
                m0, a0 = cpu(p)
                sh(f'dumpsys gfxinfo {p} reset >/dev/null')
                sh('for i in 1 2 3 4 5 6; do input swipe 300 820 300 260 180; input swipe 300 260 300 820 180; done; sleep 1', 90)
                m1, a1 = cpu(p)
                g = sh(f'dumpsys gfxinfo {p}')
                if m0 is None or m1 is None:
                    continue
                x = dict(main=m1 - m0, all=a1 - a0, slow=num(r'Janky frames: \d+ \(([\d.]+)%', g), p90=num(r'90th percentile: (\d+)ms', g), ms=d['ms'])
                got[a].append(x)
                raw('quiet', p, a, r, *x.values())
        for a in arms:
            table.append(f'| {p} | {a} | ' + ' | '.join(med([x[k] for x in got[a]]) for k in ('main', 'all', 'slow', 'p90', 'ms')) + ' |')
            say(table[-1])
        sh(f'am force-stop {p}')
    throttle(None)
    sh("settings put secure enabled_accessibility_services ''; settings put secure accessibility_enabled 0")
    say(f'\nRESULT quiet ({ROUNDS or 9} rounds, processors at {SLOW} %)\n' + '\n'.join(table))


def some():
    return here('com.android.settings', 'com.android.deskclock', 'com.android.contacts', 'com.android.calendar', 'com.android.camera2', 'com.android.gallery3d', 'com.android.documentsui', *BIG)[:9]


def mem():
    return (num(r'MemAvailable:\s+(\d+)', sh('cat /proc/meminfo')) or 0) / 1024


def ballast(on):
    """The emulator's Android is smaller than the tablet's. BALLAST MB of memory that cannot be compressed bring the free memory down to what the tablet has (median 481 MB)."""
    n = int(os.environ.get('BALLAST') or 0)
    if on and n:
        sh(f'dd if=/dev/urandom of=/dev/ballast bs=1M count={n}', 300)
        say(f'      ballast {sh("ls -l /dev/ballast").split()[4]} bytes, free {mem():.0f} MB')
    elif not on:
        sh('rm -f /dev/ballast')


def part_ram():
    """A "RAM cleaner": it ends all background apps. Then the same apps are opened again."""
    apps = some()
    say('      apps: ' + ' '.join(apps))
    ballast(True)
    throttle(SLOW)
    got = {'left alone': [], 'RAM cleaned': []}
    for p in apps:
        start(p, 3)
    for r in range(ROUNDS or 8):
        for a in (list(got) if r % 2 == 0 else list(got)[::-1]):
            for p in apps:
                start(p, 2, fresh=False)
            sh('input keyevent HOME')
            time.sleep(2)
            m0 = mem()
            if a == 'RAM cleaned':
                probe('kill', f'k{r}', 20)
                sh('input keyevent HOME')
            time.sleep(3)
            m1 = mem()
            x = [start(p, 3, fresh=False) for p in apps]
            d = dict(before=m0, after=m1, ms=sum(i['ms'] or 0 for i in x), cold=sum(i['cold'] for i in x), busy=sum(i['busy'] for i in x), end=mem())
            got[a].append(d)
            raw('ram', a, r, *d.values())
    table = ['| | free before, MB | free after, MB | apps opened again: all together, ms | started from nothing | processor time, ms | free at the end, MB |', '|' + ' - |' * 7]
    for a in got:
        table.append(f'| {a} | ' + ' | '.join(med([x[k] for x in got[a]]) for k in ('before', 'after', 'ms', 'cold', 'busy', 'end')) + ' |')
    throttle(None)
    ballast(False)
    say(f'\nRESULT ram ({len(apps)} apps, {ROUNDS or 8} rounds, processors at {SLOW} %)\n' + '\n'.join(table))


def vm():
    s = sh('cat /proc/vmstat')
    return {k: num(rf'^{k} (\d+)', s) or 0 for k in ('pgmajfault', 'pswpin', 'pswpout')}


def part_sleep():
    """Apps that stay in the background with a service: awake against asleep (force stopped). Everything else the same."""
    mb = int(os.environ.get('HOG_MB') or 80)
    apps = some()
    say(f'      apps: {" ".join(apps)}; 5 stand-ins of {mb} MB')
    ballast(True)
    throttle(SLOW)
    got = {'awake': [], 'asleep': []}
    for r in range(ROUNDS or 4):
        for a in (list(got) if r % 2 == 0 else list(got)[::-1]):
            for p in apps + HOGS:
                sh(f'am force-stop {p}')
            for h in HOGS:
                sh(f'am start -W -n {h}/{PROBE}.Probe --es do hog --ei mb {mb} --ez alarm true')
                time.sleep(3)
            sh('input keyevent HOME')
            time.sleep(3)
            if a == 'asleep':
                for h in HOGS:
                    sh(f'am force-stop {h}')
            time.sleep(3)
            m0, v, b = mem(), vm(), busy()
            time.sleep(40)
            idle = (busy() - b) / 40
            for p in apps:
                start(p, 2, fresh=False)
            x = [start(p, 2, fresh=False) for _ in range(3) for p in apps]
            w = vm()
            d = dict(free=m0, idle=idle, ms=sum(i['ms'] or 0 for i in x), cold=sum(i['cold'] for i in x), busy=sum(i['busy'] for i in x), fault=w['pgmajfault'] - v['pgmajfault'],
                     swin=(w['pswpin'] - v['pswpin']) / 256, alive=sum(bool(sh(f'pidof {h}')) for h in HOGS))
            got[a].append(d)
            raw('sleep', a, r, *d.values())
            say(f'      {a}: ' + str({k: round(i) for k, i in d.items()}))
    table = [f'| background apps | free, MB | processor time per idle second, ms | {3 * len(apps)} switches together, ms | started from nothing | processor time, ms | page faults from storage | '
             'read back from compressed memory, MB | stand-ins alive at the end |', '|' + ' - |' * 9]
    for a in got:
        table.append(f'| {a} | ' + ' | '.join(med([x[k] for x in got[a]]) for k in ('free', 'idle', 'ms', 'cold', 'busy', 'fault', 'swin', 'alive')) + ' |')
    throttle(None)
    ballast(False)
    say(f'\nRESULT sleep ({ROUNDS or 4} rounds, processors at {SLOW} %)\n' + '\n'.join(table))


def clear(p):
    """What Settings' "Clear cache" removes."""
    for d in (f'/data/data/{p}/cache', f'/data/data/{p}/code_cache', f'/sdcard/Android/data/{p}/cache'):
        sh(f'find {d} -mindepth 1 -delete')


def part_cache():
    """The first start after "Clear cache" against a start with the cache in place."""
    apps = here(*BIG, BRAVE)
    table = ['| app | cache | cache size, MB | start to screen, ms | processor time in the first 6 s, ms |', '|' + ' - |' * 5]
    throttle(SLOW)
    for p in apps:
        for _ in range(3):
            start(p, 8)
        got = {'kept': [], 'cleared': []}
        size = num(r'^(\d+)\s', sh(f'du -skc /data/data/{p}/cache /data/data/{p}/code_cache | tail -1')) or 0
        for r in range(ROUNDS or 8):
            for a in (list(got) if r % 2 == 0 else list(got)[::-1]):
                sh(f'am force-stop {p}')
                if a == 'cleared':
                    clear(p)
                d = start(p, 6)
                got[a].append(d)
                raw('cache', p, a, r, d['ms'], d['all'], d['busy'])
                if a == 'cleared':
                    start(p, 6)
        for a in got:
            table.append(f"| {p} | {a} | {size / 1024:.1f} | {med([x['ms'] for x in got[a]])} | {med([x['all'] for x in got[a]])} |")
            say(table[-1])
    throttle(None)
    say(f'\nRESULT cache ({ROUNDS or 8} rounds, processors at {SLOW} %)\n' + '\n'.join(table))


PAGE = ('<html><title>lab</title>' + ''.join(f'<link rel=stylesheet href=/c{i}.css>' for i in range(2)) + ''.join(f'<script src=/s{i}.js></script>' for i in range(5)) + '<body>'
        + ''.join(f'<img width=100 height=80 src=/i{i}.bmp>' for i in range(30))
        + "<script>onload=()=>setTimeout(()=>{const t=performance.timing;fetch('/done?ms='+(t.loadEventStart-t.navigationStart))},0)</script></body></html>")


def picture(n):
    px = bytes((n * 40 + k) % 256 for k in range(100 * 80 * 3))

    def i4(x):
        return x.to_bytes(4, 'little')
    return b'BM' + i4(54 + len(px)) + i4(0) + i4(54) + i4(40) + i4(100) + i4(80) + b'\1\0\x18\0' + i4(0) + i4(len(px)) + bytes(16) + px


class Site(http.server.BaseHTTPRequestHandler):
    """A page like many: 5 scripts, 2 style sheets, 30 pictures, all of which a browser may keep. Every answer takes 120 ms and comes at about 8 Mbit/s, like a phone's hotspot."""
    protocol_version = 'HTTP/1.1'
    done, asked, up = [], [], None

    def do_GET(self):
        p, keep, typ, body = self.path, True, 'text/plain', b''
        if p.startswith('/done'):
            Site.done.append(float(p.split('=')[1]))
            keep, body = False, b'ok'
        elif p.startswith('/page'):
            keep, typ, body = False, 'text/html', PAGE.encode()
        elif p.startswith('/long'):
            keep, typ = False, 'text/html'
            body = ('<html><title>lab</title><body>' + ''.join(f'<div><h4>Row {i}</h4><p>Some words about <a href=/x{i}>number {i}</a> and <b>more</b>.</p><button>Press {i}</button></div>' for i in range(3000))
                    + PAGE[PAGE.index('<script>onload'):]).encode()
        elif p.endswith('.js'):
            typ = 'text/javascript'
            body = (f'var a{p[2]}=0;' + ''.join(f'function f{p[2]}_{i}(x){{return x*{i}+a{p[2]};}}\n' for i in range(4000)) + f'for(let i=0;i<4000;i++)a{p[2]}+=i;').encode()
        elif p.endswith('.css'):
            typ, body = 'text/css', ''.join(f'.c{i}{{color:#{i:06x};margin:{i % 9}px}}\n' for i in range(3000)).encode()
        elif p.endswith('.bmp'):
            typ, body = 'image/bmp', picture(int(p[2:-4]))
        Site.asked.append(p)
        time.sleep(0 if p.startswith('/long') else .12 + len(body) / 1e6)
        try:
            self.send_response(200)
            self.send_header('Content-Type', typ)
            self.send_header('Content-Length', str(len(body)))
            self.send_header('Cache-Control', 'max-age=864000' if keep else 'no-store')
            self.end_headers()
            self.wfile.write(body)
        except OSError:
            pass

    def log_message(self, *a):
        pass


def part_page():
    """The browser: a page seen before, with the browser's cache and after "Clear cache"."""
    p = brave()

    def go(n):
        sh(f'am force-stop {p}')
        time.sleep(1)
        k, b = len(Site.done), busy()
        Site.asked.clear()
        sh(f'am start -W -a android.intent.action.VIEW -d http://127.0.0.1:8123/page{n} {p}')
        until(lambda: len(Site.done) > k, 90, .3)
        time.sleep(2)
        return dict(ms=Site.done[-1] if len(Site.done) > k else None, asked=len(Site.asked), busy=busy() - b)
    throttle(SLOW)
    for _ in range(3):
        go('w')
    shot('page-1')
    got = {'kept': [], 'cleared': []}
    for r in range(ROUNDS or 8):
        for a in (list(got) if r % 2 == 0 else list(got)[::-1]):
            if a == 'cleared':
                sh(f'am force-stop {p}')
                clear(p)
            d = go(f'{r}{a}')
            got[a].append(d)
            raw('page', a, r, *d.values())
            if a == 'cleared':
                go('again')
    throttle(None)
    say(f'\nRESULT page (Brave, 8 Mbit/s and 120 ms per request, {ROUNDS or 8} rounds, processors at {SLOW} %)\n| browser cache | page complete, ms | requests | processor time, ms |\n| - | - | - | - |\n'
        + '\n'.join(f'| {a} | ' + ' | '.join(med([x[k] for x in got[a]]) for k in ('ms', 'asked', 'busy')) + ' |' for a in got))


def brave():
    """Starts the web server and takes Brave past its welcome pages."""
    p = BRAVE
    if not Site.up:
        Site.up = http.server.ThreadingHTTPServer(('127.0.0.1', 8123), Site)
        threading.Thread(target=Site.up.serve_forever, daemon=True).start()
    adb('reverse', 'tcp:8123', 'tcp:8123')
    for k in ('chrome-command-line', 'brave-command-line'):
        sh(f"echo '_ --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/{k}; chmod 644 /data/local/tmp/{k}")
    start(p, 25)
    shot('page-0')
    for _ in range(6):
        sh('uiautomator dump /sdcard/u.xml')
        x, m = sh('cat /sdcard/u.xml'), None
        for t in ('Continue', 'Not now', 'Skip', 'Next', 'No thanks', 'Maybe later', 'Start browsing', 'Got it'):
            m = re.search(rf'text="{t}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
            if m:
                break
        if not m:
            break
        a, b, c, d = map(int, m.groups())
        sh(f'input tap {(a + c) // 2} {(b + d) // 2}')
        time.sleep(3)
    return p


def part_web():
    """The same question as in part_quiet, for the browser: a long page is loaded and scrolled."""
    p = brave()
    arms = {'none': '', 'listed': f'{PROBE}/{PROBE}.Loud', 'unlisted': f'{PROBE}/{PROBE}.Quiet'}
    throttle(SLOW)
    got, order = {a: [] for a in arms}, list(arms)
    for r in range(ROUNDS or 9):
        for a in order[r % 3:] + order[:r % 3]:
            sh(f"settings put secure enabled_accessibility_services '{arms[a]}'; settings put secure accessibility_enabled {1 if arms[a] else 0}; am force-stop {p}")
            time.sleep(2.5)
            k, b0 = len(Site.done), busy()
            sh(f'am start -W -a android.intent.action.VIEW -d http://127.0.0.1:8123/long{r}{a} {p}')
            until(lambda: len(Site.done) > k, 90, .3)
            time.sleep(5)
            b1 = busy()
            sh('for i in 1 2 3 4 5 6; do input swipe 300 820 300 260 180; input swipe 300 260 300 820 180; done; sleep 1', 90)
            x = dict(ms=Site.done[-1] if len(Site.done) > k else None, load=b1 - b0, scroll=busy() - b1)
            got[a].append(x)
            raw('web', a, r, *x.values())
        if r == 0:
            shot('web')
    throttle(None)
    sh("settings put secure enabled_accessibility_services ''; settings put secure accessibility_enabled 0")
    say(f'\nRESULT web (Brave, a page of 3000 rows, {ROUNDS or 9} rounds, processors at {SLOW} %)\n| accessibility service | page complete, ms | processor time until 5 s later, ms | processor time of 12 swipes, ms |\n| - | - | - | - |\n'
        + '\n'.join(f'| {a} | ' + ' | '.join(med([x[k] for x in got[a]]) for k in ('ms', 'load', 'scroll')) + ' |' for a in got))


def disk(col):
    return int(int(sh('df -k /data | tail -1').split()[col]) / 1024)


def part_storage():
    """What Android's nightly compile does when storage is short. The nightly job is started by hand; the clock is moved 12 days ahead, so apps count as unused."""
    apps = here(*BIG)[:4]
    total = disk(1)
    low = min(total * 5 // 100, 500)
    say(f'      /data {total} MB, free {disk(3)} MB; Android calls it low under {low} MB; an app is unused after {sh("getprop pm.dexopt.downgrade_after_inactive_days")} days')
    for p in apps:
        use(p)
    for p in apps:
        sh(f'am force-stop {p}')
        sh(f'cmd package compile -m speed-profile -f {p}', 600)
    say('      compiled: ' + '; '.join(f'{p} {status(p)} {odex(p):.1f} MB' for p in apps))
    sh('settings put global auto_time 0; date @$(($(date +%s)+12*86400)); am broadcast -a android.intent.action.TIME_SET')
    say('      date now ' + sh('date'))
    used = apps[0]
    sh(f'am start -W -n {act(used)}')
    time.sleep(5)
    sh('input keyevent HOME')

    def fill(to):
        sh('rm -f /data/local/tmp/fill*')
        n, i = disk(3) - to, 0
        while n > 0:
            sh(f'fallocate -l {min(n, 1000)}M /data/local/tmp/fill{i}', 400)
            n, i = n - 1000, i + 1
    out = ['| free storage | ' + ' | '.join(p + (' (used today)' if p == used else ' (not used for 12 days)') for p in apps) + ' |', '|' + ' - |' * (len(apps) + 1)]
    for name, to, before in (('plenty', None, 'speed-profile'), ('under twice the low mark', int(low * 1.6), 'speed-profile'), ('under the low mark', int(low * .8), 'verify')):
        if to:
            fill(to)
        for p in apps:
            sh(f'cmd package compile -m {before} -f {p}', 600)
        a = [f'{status(p)} {odex(p):.1f}' for p in apps]
        sh('logcat -c')
        r = sh('cmd package bg-dexopt-job', 900)
        out.append(f'| {name}: {disk(3)} MB | ' + ' | '.join(f'{x} -> {status(p)} {odex(p):.1f} MB' for x, p in zip(a, apps)) + ' |')
        say(out[-1] + ' ' + r[-80:])
        say('        ' + ' / '.join(sh('logcat -d -v brief -s BackgroundDexOptService').splitlines()[:6])[:700])
    sh('rm -f /data/local/tmp/fill*')
    say('\nRESULT storage\n' + '\n'.join(out))


def part_stay():
    """After nothing, a force stop, and Android's own "Background restriction": does an app with a service and an alarm run on, and does it come back once it was opened again?"""
    sh(f'appops set {PROBE} GET_USAGE_STATS allow')
    res, h = [], HOGS[0]
    for name, front in (('foreground service', True), ('background service', False)):
        for a in ('nothing', 'force stop', 'restricted'):
            sh(f'am force-stop {h}; cmd appops set {h} RUN_ANY_IN_BACKGROUND {"ignore" if a == "restricted" else "allow"}; logcat -c')
            seen = []
            for again in (False, True):
                sh(f'am start -W -n {h}/{PROBE}.Probe --es do hog --ei mb 40 --ez alarm true --ez front {str(front).lower()}')
                time.sleep(4)
                sh('input keyevent HOME; logcat -c')
                if a == 'force stop' and not again:
                    sh(f'am force-stop {h}')
                time.sleep(150)
                seen.append(f"runs {bool(sh(f'pidof {h}'))}, service {'Hog' in sh(f'dumpsys activity services {h}')}, alarms {len(re.findall('alarm', sh('logcat -d -s SPROBE')))}")
            res.append(f'| {name} | {a} | {seen[0]} | {seen[1]} |')
            say(res[-1])
            if a == 'nothing' and front:
                say('      what an app with Usage access sees: ' + ' / '.join(probe('usage', 'u1', 20))[:1800])
    sh(f'cmd appops set {h} RUN_ANY_IN_BACKGROUND default; am force-stop {h}')
    say('\nRESULT stay (150 s after leaving the app)\n| kind | what was done | then | after it was opened once more |\n| - | - | - | - |\n' + '\n'.join(res))


CHECK = r'''(unset LD_PRELOAD LD_LIBRARY_PATH; C=/system/bin/cmd; for p in $($C package list packages -3 | cut -d: -f2); do f=$($C package path $p | head -1 | cut -d: -f2); f=${f%/*}/oat/arm/base.odex; if [ ! -e $f ]; then echo "unknown $p"; elif [ -r $f ]; then echo "NOT TUNED $p"; else echo "tuned $p"; fi; done)'''


def part_browser():
    """Brave started much slower after a compile from its profile. Which state is good for it, and why? "shared" is what Chromium asks Android for by itself."""
    p = brave()
    for _ in range(3):
        use(p)
    arms = {'as installed': '-m quicken', 'from its profile': '-m speed-profile', 'shared': '-r shared'}
    got, order = {a: [] for a in arms}, list(arms)
    d = os.path.dirname(sh(f'pm path {p}').split('\n')[0].replace('package:', ''))
    for r in range(ROUNDS or 3):
        for a in order[r % 3:] + order[:r % 3]:
            sh(f'am force-stop {p}')
            t = time.time()
            x = sh(f'cmd package compile {arms[a]} -f {p}', 900)
            t = time.time() - t
            if r == 0:
                say(f'      {a}: {x} in {t:.0f} s at full speed; {status(p)} ({reason(p)}) {odex(p):.1f} MB; ' + ' / '.join(sh(f'ls -l {d}/oat/*/').splitlines()[1:]))
            throttle(SLOW)
            start(p, 15)
            if r == 0:
                shot('browser-' + a.split()[-1])
                say('        ' + '\n        '.join(sh("logcat -d | grep -iE 'DexFixer|dex2oat|dexopt| art | oat|OatFile|ActivityTaskManager: Displayed|Verification of|Slow' | head -30").splitlines())[:4500])
            for _ in range(3):
                x = start(p, 12)
                got[a].append(x)
                raw('browser', a, r, x['ms'], x['main'], x['all'], x['busy'])
            say(f'      {a}, round {r}: {[x["ms"] for x in got[a][-3:]]} ms, main thread {[round(x["main"] or 0) for x in got[a][-3:]]}; afterwards {status(p)} ({reason(p)}) {odex(p):.1f} MB, {pss(p):.0f} MB of memory')
            throttle(None)
    say(f'\nRESULT browser ({3 * (ROUNDS or 3)} starts per state, processors at {SLOW} %)\n| Brave | start to screen, ms | main thread in the first 12 s, ms | all threads, ms |\n| - | - | - | - |\n'
        + '\n'.join(f'| {a} | ' + ' | '.join(med([x[k] for x in got[a]]) for k in ('ms', 'main', 'all')) + ' |' for a in got))


def part_check():
    """The one line for the owner's terminal app: which apps still have no machine code of their own? Tried as an ordinary app's user."""
    apps = here(*BIG)
    for p in apps:
        use(p)
    sh(f'am force-stop {apps[0]}; cmd package compile -m speed-profile -f {apps[0]}', 600)
    line = CHECK.replace('/oat/arm/', '/oat/x86/')
    uid = num(r'userId=(\d+)', sh(f'dumpsys package {PROBE}'))
    open('out/check.sh', 'w').write(line + '\n')
    adb('push', 'out/check.sh', '/data/local/tmp/check.sh')
    sh('chmod 755 /data/local/tmp/check.sh')
    say(f'\nRESULT check (compiled: {apps[0]}; only used: {apps[1:]})')
    say(sh(f'su {uid:.0f} sh /data/local/tmp/check.sh', 200))
    say('-- in the ordinary app domain: ' + sh(f'su {uid:.0f} runcon u:r:untrusted_app:s0:c512,c768 sh /data/local/tmp/check.sh 2>&1 | head -12', 200))


SAVER_HOME = 'com.tj.launcher'


def part_saver():
    """Battery Saver on and off, with the home screen (or another app) in front: how much work does the change itself make, and how much of it is
    the dark theme that Android 10 switches together with it? Key: enable_night_mode in the global setting battery_saver_constants."""
    sh('dumpsys battery unplug; dumpsys battery set level 60; settings put global low_power_sticky 0; settings put global low_power 0')
    sh(f'pm grant {SAVER_HOME} android.permission.WRITE_SECURE_SETTINGS; cmd package set-home-activity {SAVER_HOME}/{SAVER_HOME}.RouterActivity')
    sh('settings put secure ui_night_mode 1')
    time.sleep(3)
    throttle(SLOW)

    def night():
        return (re.search(r'-(notnight|night)-', sh('am get-config')) or [None, '?'])[1]

    def policy():
        d = sh('dumpsys power')
        i = d.find('Battery saver policy')
        return d[i:i + 6000]

    fronts = {'home screen': f'am start -W -n {SAVER_HOME}/com.android.launcher3.Launcher'}
    if 'com.tj.tiklive' in PK:
        fronts['TikLive player screen'] = 'am start -W -n com.tj.tiklive/.PlayerActivity'
    fronts['Android settings'] = 'am start -W -a android.settings.SETTINGS'
    rows, pol = [], {}
    for front, go in fronts.items():
        got = {}
        for r in range(ROUNDS or 6):
            for way in (('as Android does it', 'theme left alone') if r % 2 == 0 else ('theme left alone', 'as Android does it')):
                sh('settings put global low_power 0')
                sh('settings delete global battery_saver_constants' if way.startswith('as') else 'settings put global battery_saver_constants enable_night_mode=false')
                sh(go)
                time.sleep(7)
                top = sh("dumpsys activity activities | grep -m1 mResumedActivity | grep -oE '[a-zA-Z0-9_.]+/[a-zA-Z0-9_.]+'")
                app = top.split('/')[0]
                for on in (1, 0):
                    sh('logcat -b events -c')
                    n0, b0, (m0, a0) = night(), busy(), cpu(app)
                    t = time.time()
                    sh(f'settings put global low_power {on}; sleep 6')
                    b1, (m1, a1) = busy(), cpu(app)
                    ev = sh('logcat -b events -d')
                    rel = len(re.findall(r'am_relaunch(?:_resume)?_activity.*' + re.escape(app), ev))
                    n1 = night()
                    key = (way, 'on' if on else 'off')
                    got.setdefault(key, []).append((b1 - b0, None if None in (m0, m1) else m1 - m0, None if None in (a0, a1) else a1 - a0, rel, n0 != n1))
                    raw('saver', front, way, on, r, b1 - b0, m0, m1, a0, a1, rel, n0, n1, f'{time.time() - t:.1f}')
                    if r == 0:
                        shot(f'saver-{front.split()[0].lower()}-{"as" if way.startswith("as") else "left"}-{on}')
                        if on:
                            pol[way] = policy()
                # the same six seconds with nothing changed
                b0, (m0, a0) = busy(), cpu(app)
                sh('settings get global low_power; sleep 6')
                b1, (m1, a1) = busy(), cpu(app)
                got.setdefault(('nothing changed', '-'), []).append((b1 - b0, None if None in (m0, m1) else m1 - m0, None if None in (a0, a1) else a1 - a0, 0, False))
        rows.append((front, top, got))
    # what the owner would notice: an app opened right after the switch (Launcher does that when it goes back to its own side)
    opened = {}
    apps = [p for p in ('com.tj.tiklive', 'io.github.tjshea90.ytlite', 'com.android.settings') if p in PK]
    for r in range((ROUNDS or 6) + 2):
        for app in apps:
            ways = ['as Android does it', 'theme left alone', 'no switch']
            for way in ways[r % 3:] + ways[:r % 3]:
                sh('settings delete global battery_saver_constants' if way.startswith('as') else 'settings put global battery_saver_constants enable_night_mode=false')
                sh(f'settings put global low_power 1; am force-stop {app}')
                sh(fronts['home screen'])
                time.sleep(7)
                go = f'am start -W -n {act(app)}'
                b0 = busy()
                o = sh(go if way == 'no switch' else f'settings put global low_power 0; {go}')
                ms = num(r'TotalTime: (\d+)', o)
                time.sleep(4)
                opened.setdefault((app, way), []).append((ms, busy() - b0))
                raw('saver-open', app, way, r, ms, busy() - b0)
    sh('settings put global low_power 0; settings delete global battery_saver_constants')
    say(f'\nRESULT saver (processors at {SLOW} %; the six seconds after the change)')
    for front, top, got in rows:
        say(f'\n{front} ({top})\n| Battery Saver goes | way | all processor time, ms | main thread of the app, ms | whole app, ms | screens built again | theme changed |\n| - | - | - | - | - | - | - |')
        for (way, on), v in sorted(got.items(), key=lambda x: (x[0][1], x[0][0])):
            say(f'| {on} | {way} | {med([x[0] for x in v])} | {med([x[1] for x in v])} | {med([x[2] for x in v])} | {sum(x[3] for x in v)} in {len(v)} | {sum(x[4] for x in v)} in {len(v)} |')
    say('\n| an app opened right after Battery Saver went off | way | start to screen, ms | all processor time until 4 s later, ms |\n| - | - | - | - |')
    for (app, way), v in opened.items():
        say(f'| {app} | {way} | {med([x[0] for x in v])} | {med([x[1] for x in v])} |')
    a, b = [set(x.strip() for x in pol.get(k, '').splitlines()) for k in ('as Android does it', 'theme left alone')]
    say('\nBattery Saver policy, only as Android does it: ' + ' ; '.join(sorted(a - b))[:900] + '\nonly with the theme left alone: ' + ' ; '.join(sorted(b - a))[:900])
    throttle(None)


def part_look():
    """An app opened right after Battery Saver went off: when does the real screen show the app's final picture? (am start -W can't tell: the screen is built twice.)"""
    sh('dumpsys battery unplug; dumpsys battery set level 60; settings put global low_power_sticky 0; settings put global low_power 0')
    sh(f'pm grant {SAVER_HOME} android.permission.WRITE_SECURE_SETTINGS; cmd package set-home-activity {SAVER_HOME}/{SAVER_HOME}.RouterActivity')
    time.sleep(3)
    throttle(SLOW)
    apps = [p for p in ('com.android.settings', 'com.tj.tiklive', 'io.github.tjshea90.ytlite') if p in PK]
    ways, got = ['as Android does it', 'theme left alone', 'no switch'], {}
    top = 600 * 4 * 40                      # the status bar with its clock does not count

    def pic():
        return subprocess.run(['adb', 'exec-out', 'screencap'], capture_output=True, timeout=60).stdout[16 + top:]

    def differs(a, b):
        if len(a) != len(b):
            return 1.0
        n = range(0, len(a) - 4, 4 * 37)
        return sum(a[i:i + 3] != b[i:i + 3] for i in n) / len(n)

    for r in range(ROUNDS or 5):
        for app in apps:
            for way in ways[r % 3:] + ways[:r % 3]:
                sh('settings delete global battery_saver_constants' if way.startswith('as') else 'settings put global battery_saver_constants enable_night_mode=false')
                sh(f'settings put global low_power 1; am force-stop {app}; am start -W -n {SAVER_HOME}/com.android.launcher3.Launcher')
                time.sleep(7)
                sh('logcat -b events -c')
                home, frames = pic(), []
                t0 = time.time()
                p = subprocess.Popen(['adb', 'shell', ('' if way == 'no switch' else 'settings put global low_power 0; ') + f'am start -n {act(app)}'], stdout=subprocess.DEVNULL)
                while time.time() - t0 < 11:
                    t = time.time() - t0
                    frames.append((t, pic()))
                p.wait()
                last = frames[-1][1]
                first = next((t for t, f in frames if differs(f, home) > .3), None)                    # something else than the home
                final = next((frames[i][0] for i in range(len(frames)) if all(differs(f, last) < .04 for _, f in frames[i:])), None)
                rel = len(re.findall(r'am_relaunch(?:_resume)?_activity.*' + re.escape(app), sh('logcat -b events -d')))
                got.setdefault((app, way), []).append((first and first * 1000, final and final * 1000, rel))
                raw('look', app, way, r, first, final, rel, len(frames))
    sh('settings put global low_power 0; settings delete global battery_saver_constants')
    say(f'\nRESULT look (processors at {SLOW} %; seen on the screen itself)\n| app | way | home gone, ms | final picture, ms | built twice |\n| - | - | - | - | - |')
    for (app, way), v in got.items():
        say(f'| {app} | {way} | {med([x[0] for x in v])} | {med([x[1] for x in v])} | {sum(x[2] > 0 for x in v)} of {len(v)} |')
    throttle(None)


# ------------------------------------------------------------------
say(sh('getprop ro.build.fingerprint; getprop ro.product.cpu.abi; getprop ro.config.low_ram; wm size; wm density; settings get system font_scale; getprop pm.dexopt.install; '
       'getprop pm.dexopt.bg-dexopt').replace('\n', ' | '))
say(sh('grep -E "MemTotal|SwapTotal|MemAvailable" /proc/meminfo; df -h /data | tail -1').replace('\n', ' | '))
sh('settings put global package_verifier_enable 0; settings put global hide_error_dialogs 1; settings put system screen_off_timeout 1800000; settings put global window_animation_scale 0; '
   'settings put global transition_animation_scale 0; settings put global animator_duration_scale 0')
install()
PK = set(re.findall(r'package:(\S+)', sh('pm list packages')))
say('      here: ' + ' '.join(sorted(re.findall(r'package:(\S+)', sh('pm list packages -3')))))
for part in os.environ.get('PARTS', 'compile').split(','):
    say(f'\n== {part}')
    t0 = time.time()
    try:
        globals()['part_' + part]()
    except Exception:
        say(traceback.format_exc())
    say(f'      ({time.time() - t0:.0f} s)')
