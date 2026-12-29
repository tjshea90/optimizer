#!/usr/bin/env python3
"""Draws the launcher icon from the same button, dust and arm as the screen: python3 tools/make_icon.py"""
import math, os, random
RES = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'res')
NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/make_icon.py -->\n'
SAND = ['E6C48F', 'C79A62', 'A8835A']


def dot(x, y, r):
    return f'M{x - r:.2f},{y:.2f}a{r:.2f},{r:.2f} 0 1,0 {2 * r:.2f},0a{r:.2f},{r:.2f} 0 1,0 {-2 * r:.2f},0z'


def at(r, deg):
    a = math.radians(deg - 90)
    return 54 + r * math.cos(a), 54 + r * math.sin(a)


def arc(r, a, b):
    x1, y1 = at(r, a)
    x2, y2 = at(r, b)
    return f'M{x1:.2f},{y1:.2f}A{r},{r} 0 {1 if b - a > 180 else 0},1 {x2:.2f},{y2:.2f}'


SWEEP = 235
rnd = random.Random(5)
out = []
# the part that is clean: the trail of the arm, brighter towards it
N = 24
for i in range(N):
    a, b = SWEEP - 200 + 200 * i / N, SWEEP - 200 + 200 * (i + 1) / N
    x1, y1 = at(19.2, a); x2, y2 = at(27.8, a); x3, y3 = at(27.8, b + .4); x4, y4 = at(19.2, b + .4)
    out.append(f'    <path android:fillColor="#{int(6 + 125 * (i / N) ** 1.6):02X}6FF2C8" '
               f'android:pathData="M{x1:.2f},{y1:.2f}L{x2:.2f},{y2:.2f}A27.8,27.8 0 0,1 {x3:.2f},{y3:.2f}L{x4:.2f},{y4:.2f}A19.2,19.2 0 0,0 {x1:.2f},{y1:.2f}z" />')
# the dust that is still there
placed = []
tries = 0
while len(placed) < 26 and tries < 5000:
    tries += 1
    a, r, s = rnd.uniform(SWEEP + 9, 356), rnd.uniform(19.8, 27.4), rnd.uniform(.62, 1.35)
    x, y = at(r, a)
    if all(math.hypot(x - q[0], y - q[1]) > s + q[2] + .55 for q in placed):
        placed.append((x, y, s))
        out.append(f'    <path android:fillColor="#{rnd.choice(SAND)}" android:pathData="{dot(x, y, s)}" />')
x1, y1 = at(18.6, SWEEP); x2, y2 = at(28.6, SWEEP)
arm = f'    <path android:pathData="M{x1:.2f},{y1:.2f}L{x2:.2f},{y2:.2f}" android:strokeColor="#DFFFF4" android:strokeLineCap="round" android:strokeWidth="1.5" />'
fg = f'''{HEAD}<vector {NS}
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
{chr(10).join(out)}
{arm}
    <path android:pathData="{dot(54, 54, 15.4)}">
        <aapt:attr name="android:fillColor">
            <gradient android:endX="54" android:endY="69.4" android:startX="54" android:startY="38.6" android:type="linear">
                <item android:color="#A6FBE0" android:offset="0" />
                <item android:color="#6FF2C8" android:offset="0.32" />
                <item android:color="#1FAE9C" android:offset="1" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
'''
open(os.path.join(RES, 'drawable', 'ic_launcher_foreground.xml'), 'w').write(fg)
