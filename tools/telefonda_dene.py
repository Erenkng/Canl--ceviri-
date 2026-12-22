"""Derlenen APK'yı açık duran sanal telefonda dener: açılış, tanıtım, gerçek çeviri.

Açılışta telefonun çizdiği logo ile uygulamanın çizdiği logo aynı yerde ve aynı boyda olmalı;
bunu ekran kaydının karelerinden ölçer. Kayıtlar ve son ekran çıktı klasöründe kalır.

Kullanım: python3 tools/telefonda_dene.py uygulama.apk çıktı-klasörü
Gerekenler: adb, opencv-python-headless
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

import cv2
import numpy as np

APP = "com.erenkng.canliceviri"
STYLES = Path(__file__).parent.parent / "app/src/main/res/values/acilis.xml"
FULL = (2 * 286 + 92) * 288 / 1536  # acilis_logosu.xml içindeki açılmış logonun boyu, dp


def fail(why):
    sys.exit(f"::error::{why}")


# Telefon

def shell(command, timeout=120):
    done = subprocess.run(["adb", "shell", command], capture_output=True, text=True, timeout=timeout)
    return done.stdout + done.stderr


def screen():
    """Ekrandaki her öğe: yazısı, kimliği, ortası."""
    shell("rm -f /sdcard/ekran.xml; uiautomator dump /sdcard/ekran.xml")
    xml = shell("cat /sdcard/ekran.xml")
    if not xml.startswith("<?xml"):
        return []
    items = []
    for node in ET.fromstring(xml).iter("node"):
        left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
        text = node.get("text") or node.get("content-desc")
        items.append((text, node.get("resource-id"), ((left + right) // 2, (top + bottom) // 2)))
    return items


def find(what, timeout=30):
    """Yazısı ya da kimliği uyan öğeyi bekler."""
    end = time.time() + timeout
    while True:
        seen = screen()
        for text, name, at in seen:
            if what == name or re.search(what, text):
                return text, at
        if time.time() > end:
            fail(f"Ekranda çıkmadı: {what}. Ekranda olanlar: {[text for text, _, _ in seen if text]}")


def tap(what, timeout=30):
    text, (x, y) = find(what, timeout)
    shell(f"input tap {x} {y}")
    print("  dokunuldu:", text or what, flush=True)
    time.sleep(1.5)


# Açılış

def launch(name, style, seconds=12):
    """Uygulamayı baştan açar, ekranı kaydeder, açılışı ölçer."""
    shell(f"am force-stop {APP}; input keyevent HOME")
    time.sleep(2)
    record = subprocess.Popen(["adb", "shell", f"screenrecord --time-limit {seconds} /sdcard/kayit.mp4"])
    time.sleep(1.5)
    started = shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {APP}/.MainActivity")
    record.wait(seconds + 30)
    video = out / f"{name}.mp4"
    subprocess.run(["adb", "pull", "/sdcard/kayit.mp4", str(video)], check=True, capture_output=True)
    print(f"\n{name}:", *re.findall(r"TotalTime: \d+", started), flush=True)
    check(name, measure(video, style, density / 160))


def colors(style):
    """Bir açılış temasının zemini, karşındakinin rengi, senin rengin."""
    node = ET.parse(STYLES).find(f"style[@name='{style}']")
    return [np.array([int(node.find(f"item[@name='{key}']").text[i:i + 2], 16) for i in (1, 3, 5)]) for key in ("zemin", "karsi", "sen")]


def measure(video, style, unit):
    """Kare kare: süre (ms), logonun eni, boyu, ortadan kayması (dp). Logo yoksa en 0."""
    ground, other, mine = colors(style)
    frames, reader = [], cv2.VideoCapture(str(video))
    while True:
        ok, image = reader.read()
        if not ok:
            return frames
        ms = reader.get(cv2.CAP_PROP_POS_MSEC)
        if frames and ms > frames[0][0] + 5000:
            return frames  # açılış çoktan bitti
        image = image[:, :, ::-1].astype(int)
        if np.abs(np.median(image[::8, ::8].reshape(-1, 3), axis=0) - ground).max() > 12:
            continue  # başka bir ekran
        height, width = image.shape[:2]
        top = (height - width) // 2
        middle = image[top:top + width]  # saat ve pil dışarıda kalsın
        first, second = (np.abs(middle - color).sum(axis=2) < 60 for color in (other, mine))
        if not first.any() or not second.any():
            frames.append((ms, 0, 0, 0))
            continue
        y, x = np.nonzero(first | second)
        wide, tall = np.ptp(x) + 1, np.ptp(y) + 1
        away = max(abs(x.min() + x.max() + 1 - width), abs(y.min() + y.max() + 1 - width)) / 2
        frames.append((ms, wide / unit, tall / unit, away / unit))


def check(name, frames):
    start = next((i for i, (_, wide, _, _) in enumerate(frames) if wide), None)
    if start is None:
        fail(f"{name}: açılışta logo hiç görünmedi, {len(frames)} kare")
    # İki yarı ayrılmaya başlayınca kapladığı kutu kare olmaktan çıkar.
    square = [not wide or 0.96 < tall / wide < 1.04 for _, wide, tall, _ in frames]
    apart = next((i for i in range(start, len(frames)) if not square[i]), None)
    for ms, wide, tall, away in frames[start:apart and apart + 8]:
        print(f"  {ms - frames[start][0]:6.0f} ms  {wide:6.1f} x {tall:6.1f} dp  kayma {away:4.1f}")
    if apart is None:
        fail(f"{name}: logo ekranın köşelerine ayrılmadı")
    sizes = [wide for _, wide, _, _ in frames[start:apart]]
    if 0 in sizes:
        fail(f"{name}: logo bir an kayboldu")
    if not 0.96 * FULL < max(sizes) < 1.05 * FULL:
        fail(f"{name}: logo {max(sizes):.1f} dp oldu, {FULL:.1f} dp olmalıydı")
    if any(b < a - 1.5 for a, b in zip(sizes, sizes[1:])):
        fail(f"{name}: logo büyürken bir an küçüldü")
    if max(away for _, _, _, away in frames[start:apart]) > 1.5:
        fail(f"{name}: logo ortadan kaydı")
    if any(square[i] and 0 < frames[i][1] < 1.1 * FULL for i in range(apart, len(frames))):
        fail(f"{name}: logo ayrıldıktan sonra yeniden toplandı")
    print(f"  tamam: {len(sizes)} karede {sizes[0]:.0f} dp'den {sizes[-1]:.1f} dp'ye büyüdü, sonra ayrıldı", flush=True)


def main():
    shell("svc power stayon true; wm dismiss-keyguard; settings put global hide_error_dialogs 1")
    subprocess.run(["adb", "install", "-r", apk], check=True)
    print("Android", shell("getprop ro.build.version.release").strip(), "yoğunluk", density)

    launch("1-ilk-acilis", "Acilis.Yosun.Acik")
    tap("^Başlayalım$")
    tap("^Şimdi indir$")
    tap("^Kil ve kehribar$")
    tap("^Devam et$")
    tap("^Mikrofona izin ver$")
    tap("com.android.permissioncontroller:id/permission_allow_foreground_only_button")
    find("^Her şey hazır$")
    tap("^Başla$")
    find("^Türkçe konuş$")

    # Sonraki açılışlar seçilen malzemenin renginde gelir, tanıtım bir daha çıkmaz.
    launch("2-kil-acik", "Acilis.Kil.Acik")
    find("^Türkçe konuş$")
    shell("cmd uimode night yes")
    launch("3-kil-koyu", "Acilis.Kil.Koyu")
    find("^Türkçe konuş$")

    print("\nBaşka uygulamadan gelen Almanca metin", flush=True)
    shell(f"am start -W -a android.intent.action.SEND -t text/plain -n {APP}/.MainActivity "
          "--es android.intent.extra.TEXT 'Wo ist der nächste Bahnhof?'")
    find("^Almanca$")
    tap("^Almanca paketini indir")
    print("  çevirisi:", find("istasyon|gar|tren", 240)[0], flush=True)

    print("\nHazır cümle", flush=True)
    tap("^Karşılıklı$")
    tap("^Hazır cümleler$")
    tap("^Tuvalet nerede")
    print("  çevirisi:", find("[Tt]oilet|[Bb]athroom|[Rr]estroom", 60)[0], flush=True)

    crash = shell("logcat -d -b crash")
    if APP in crash:
        fail(f"uygulama çöktü:\n{crash}")
    print("\nHepsi tamam, çökme yok.")


if __name__ == "__main__":
    apk, out = sys.argv[1], Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    density = int(re.findall(r"\d+", shell("wm density"))[-1])
    try:
        main()
    finally:
        (out / "son-ekran.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
