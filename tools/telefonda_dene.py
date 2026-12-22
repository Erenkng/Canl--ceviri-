"""Derlenen APK'yı açık duran sanal telefonda dener: açılış, tanıtım, gerçek çeviri, işaret bölümü.

Açılışta telefonun çizdiği logo ile uygulamanın çizdiği logo aynı yerde ve aynı boyda olmalı;
bunu ekran kaydının karelerinden ölçer. Kayıtlar ve son ekran çıktı klasöründe kalır.

İşaret bölümü için arka kamera sanal odayı göstermeli, odanın duvarında da bir insan resmi asılı olmalı:
emulator -camera-back virtualscene -virtualscene-poster wall=insan.jpg

Kullanım: python3 tools/telefonda_dene.py uygulama.apk çıktı-klasörü
Gerekenler: adb, opencv-python-headless, ANDROID_HOME
"""
import os
import re
import struct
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
HOME = "^Yapıştır$"  # uygulama Çevir bölümüyle açılır; bu düğme Türkçe paketi inince gelir
PACK_LOGS = ("TranslateDLManager", "TranslateModelLoader", "RemoteModelFileManager")  # dil paketini indiren kütüphane
WALK = Path(os.environ["ANDROID_HOME"]) / "emulator/resources/macros/Walk_to_image_room"  # kamerayı duvardaki resmin karşısına götürür
problems = []  # açılıştaki kusurlar; kalan adımlar yine denensin diye sonda bildirilir


def fail(why):
    # Klavyenin kendi indirmeleri de aynı adla yazılıyor, onProgress satırları onların.
    print("\nTelefonun günlüğünden:", shell(f"logcat -d -v time -s CanliCeviri DownloadManager AndroidRuntime:E {' '.join(PACK_LOGS)} | grep -v onProgress"), sep="\n")
    print("\nÇökme kaydı:", shell("logcat -d -b crash -v time | tail -n 90"), sep="\n")
    print("Önde duran:", shell("dumpsys activity activities | grep -E 'ResumedActivity|topResumed' | head -n 3"))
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

def launch(name, style):
    """Açılışı ölçer. Sanal telefon tam o anda donarsa kayıtta açılışın bir parçası eksik kalır; o zaman yeniden açar."""
    for turn in range(3):
        record(name)
        frames = measure(out / f"{name}.mp4", style, density / 160)
        try:
            return inspect(frames)
        except Missed as why:
            print(f"  ölçülemedi ({turn + 1}. deneme): {why}", flush=True)
        except Wrong as why:
            problems.append(f"{name}: {why}")
            return print("  HATA:", why, flush=True)
    print(f"::warning::{name}: kayıt üç denemede de dondu, açılış ölçülemedi", flush=True)


def record(name, seconds=12):
    """Uygulamayı baştan açar, ekranı kaydeder."""
    for turn in range(3):
        shell(f"am force-stop {APP}; input keyevent HOME")
        time.sleep(2)
        recorder = subprocess.Popen(["adb", "shell", f"screenrecord --time-limit {seconds} /sdcard/kayit.mp4"])
        time.sleep(1.5)
        started = shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {APP}/.MainActivity")
        time.sleep(3)  # açılış bitsin
        longest = slowest(shell(f"dumpsys gfxinfo {APP} framestats"))
        try:
            recorder.wait(seconds + 30)
            break
        except subprocess.TimeoutExpired:
            recorder.kill()
            shell("pkill -9 screenrecord")
            print(f"  ekran kaydı takıldı ({turn + 1}. deneme), uygulama baştan açılacak", flush=True)
    else:
        fail("Sanal telefon ekranı kaydedemiyor")
    subprocess.run(["adb", "pull", "/sdcard/kayit.mp4", str(out / f"{name}.mp4")], check=True, capture_output=True)
    print(f"\n{name}:", *re.findall(r"TotalTime: \d+", started), flush=True)
    print("  en uzun kareler:", longest, flush=True)


def slowest(stats):
    """Açılışın en uzun üç karesi. Takılma uygulamanın işinden mi, sanal ekran kartının yavaşlığından mı, buradan anlaşılır."""
    steps = ("IntendedVsync", "HandleInputStart", "SyncQueued", "FrameCompleted")
    frames = []
    for part in stats.split("---PROFILEDATA---")[1::2]:
        names, *rows = [line.rstrip(",").split(",") for line in part.strip().splitlines()]
        for row in rows:
            at = dict(zip(names, map(int, row)))
            if at["Flags"] == 0:  # öbürleri pencerenin ilk kareleri
                frames.append([(at[b] - at[a]) / 1e6 for a, b in zip(steps, steps[1:])])
    return "; ".join("{:.0f} ms bekledi, {:.0f} ms uygulama, {:.0f} ms çizim".format(*frame) for frame in sorted(frames, key=sum)[:-4:-1])


def colors(style):
    """Bir açılış temasının zemini, karşındakinin rengi, senin rengin."""
    node = ET.parse(STYLES).find(f"style[@name='{style}']")
    return [np.array([int(node.find(f"item[@name='{key}']").text[i:i + 2], 16) for i in (1, 3, 5)]) for key in ("zemin", "karsi", "sen")]


def measure(video, style, unit):
    """Kare kare: süre (ms), logonun eni, boyu, ortadan kayması (dp), karenin çizimi. Logo yoksa en 0."""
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
        elsewhere = np.abs(np.median(image[::8, ::8].reshape(-1, 3), axis=0) - ground).max() > 12
        if elsewhere and not frames:
            continue  # açılış daha başlamadı
        height, width = image.shape[:2]
        top = (height - width) // 2
        middle = image[top:top + width]  # saat ve pil dışarıda kalsın
        if not frames and (np.abs(middle[:, [0, 1, -2, -1]] - ground).max(axis=2) > 12).mean() > 0.05:
            continue  # pencere daha büyüyor, iki yanında ana ekran görünüyor
        first, second = (np.abs(middle - color).sum(axis=2) < 60 for color in (other, mine))
        picture = draw(first, second)
        if elsewhere or not first.any() or not second.any():
            frames.append((ms, 0, 0, 0, picture))
            continue
        y, x = np.nonzero(first | second)
        wide, tall = np.ptp(x) + 1, np.ptp(y) + 1
        away = max(abs(x.min() + x.max() + 1 - width), abs(y.min() + y.max() + 1 - width)) / 2
        frames.append((ms, wide / unit, tall / unit, away / unit, picture))


def draw(first, second, across=40):
    """Karenin ortasını yazıyla çizer; # karşındakinin rengi, + senin rengin."""
    step = first.shape[1] // across
    cell = lambda mask, y, x: mask[y:y + 2 * step, x:x + step].mean() > 0.3
    return ["".join("#" if cell(first, y, x) else "+" if cell(second, y, x) else "." for x in range(0, across * step, step))
            for y in range(0, first.shape[0] - 2 * step + 1, 2 * step)]


class Wrong(Exception):
    """Açılışta kusur var."""


class Missed(Exception):
    """Kayıt, karar verilecek anı kaçırmış."""


def inspect(frames):
    def wrong(why, at):
        near = frames[max(at - 1, 0):at + 3]
        print("", *("   ".join(rows) for rows in zip(*(picture for *_, picture in near))), sep="\n")
        raise Wrong(why)

    start = next((i for i, (_, wide, *_) in enumerate(frames) if wide), None)
    if start is None:
        raise Wrong(f"açılışta logo hiç görünmedi, {len(frames)} kare")
    # İki yarı ayrılmaya başlayınca kapladığı kutu kare olmaktan çıkar.
    square = [not wide or 0.96 < tall / wide < 1.04 for _, wide, tall, *_ in frames]
    apart = next((i for i in range(start, len(frames)) if not square[i]), None)
    gone = max(i for i, (_, wide, *_) in enumerate(frames) if wide) + 1  # logonun son görüldüğü kareden sonrası
    end = gone if apart is None else apart
    for ms, wide, tall, away, _ in frames[start:end + 8]:
        print(f"  {ms - frames[start][0]:6.0f} ms  {wide:6.1f} x {tall:6.1f} dp  kayma {away:4.1f}")
    if end == len(frames):
        wrong("logo ekranın köşelerine ayrılmadı", end - 1)
    sizes = [wide for _, wide, *_ in frames[start:end]]
    if not sizes:
        raise Missed("ilk karede logo çoktan ayrılmış")
    if 0 in sizes:
        wrong("logo bir an kayboldu", start + sizes.index(0))
    hole = frames[end][0] - frames[end - 1][0]
    if hole > 120 and (apart is None or max(sizes) < 0.96 * FULL):
        raise Missed(f"logo {max(sizes):.0f} dp iken kayıt {hole:.0f} ms donmuş, sonraki karede ayrılmış")
    if apart is None:
        wrong("logo köşelere ayrılmadan kayboldu", end)
    if not 0.96 * FULL < max(sizes) < 1.05 * FULL:
        wrong(f"logo {max(sizes):.1f} dp oldu, {FULL:.1f} dp olmalıydı", start + sizes.index(max(sizes)))
    for i, (a, b) in enumerate(zip(sizes, sizes[1:]), start + 1):
        if b < a - 1.5:
            wrong("logo büyürken bir an küçüldü", i)
    for i in range(start, end):
        if frames[i][3] > 1.5:
            wrong("logo ortadan kaydı", i)
    for i in range(end, len(frames)):
        if square[i] and 0 < frames[i][1] < 1.1 * FULL:
            wrong("logo ayrıldıktan sonra yeniden toplandı", i)
    print(f"  tamam: {len(sizes)} karede {sizes[0]:.0f} dp'den {sizes[-1]:.1f} dp'ye büyüdü, sonra ayrıldı", flush=True)


def closer():
    """Resmin karşısına götüren yol, resme dört metre kala biter. Yolun sonuna bir bekleme ve üç adım ekler."""
    def number(n):
        done = bytearray()
        while n > 127:
            done.append(n & 127 | 128)
            n >>= 7
        return bytes(done + bytes([n]))

    def walk(after, x, z):
        """[after] saniye sonra hızı saniyede (x, z) metre yapan olay, kayıttaki öbür olayların biçiminde."""
        body = b"\x08" + number(int(after * 1e9)) + bytes.fromhex("9203120808 1a0e0a0c") + struct.pack("<3f", x, 0, z)
        return struct.pack(">I", len(body)) + body

    path = out.resolve() / "yaklas"
    path.write_bytes(WALK.read_bytes() + walk(12, 0.56, 0.83) + walk(2.7, 0, 0))
    return path


def main():
    shell("svc power stayon true; wm dismiss-keyguard; settings put global hide_error_dialogs 1")
    shell("; ".join(f"setprop log.tag.{tag} DEBUG" for tag in PACK_LOGS))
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
    find(HOME, 120)

    # Sonraki açılışlar seçilen renkte gelir, tanıtım bir daha çıkmaz.
    launch("2-kil-acik", "Acilis.Kil.Acik")
    find(HOME)
    shell("cmd uimode night yes")
    launch("3-kil-koyu", "Acilis.Kil.Koyu")
    find(HOME)

    print("\nYazılan metin", flush=True)
    tap("^Yaz, yapıştır ya da söyle$")
    shell("input text Merhaba")
    print("  çevirisi:", find("^(Hello|Hi)", 60)[0], flush=True)

    print("\nBaşka uygulamadan gelen Almanca metin", flush=True)
    shell("input keyevent HOME")
    time.sleep(2)
    print(shell(f"am start -W -a android.intent.action.SEND -t text/plain -n {APP}/.MainActivity "
                "--es android.intent.extra.TEXT 'Wo ist der nächste Bahnhof?'").strip(), flush=True)
    find("^Dili değiştir, Almanca$")
    tap("^Almanca paketini indir")
    print("  çevirisi:", find("istasyon|gar|tren", 240)[0], flush=True)

    print("\nHazır cümle", flush=True)
    tap("^Karşılıklı$")
    find("^Türkçe konuş$")
    tap("^Hazır cümleler$")
    tap("^Tuvalet nerede")
    print("  çevirisi:", find("[Tt]oilet|[Bb]athroom|[Rr]estroom", 60)[0], flush=True)
    shell("input keyevent BACK")

    print("\nİşaret bölümü", flush=True)
    tap("^İşaret dili$")
    tap("^Kameraya izin ver$")
    tap("com.android.permissioncontroller:id/permission_allow_foreground_only_button")
    print("  boş oda:", find("^(Yüz ve eller kadraja girsin|Hazır, işaretleri bekliyor)$", 90)[0], flush=True)
    walk = subprocess.run(["adb", "emu", "automation", "play", str(closer())], capture_output=True, text=True)
    if "OK" not in walk.stdout.split():
        fail(f"Sanal kamera yürütülemedi: {walk.stdout}{walk.stderr}")
    began = time.time()
    time.sleep(16)  # on beşinci saniyede resmin karşısında durur, yirmi beşten sonra yaklaşır
    print("  resim uzakta:", find("biraz yaklaş$", 10)[0], flush=True)
    time.sleep(max(0, began + 40 - time.time()))
    print("  resmin önü:", find("^Hazır, işaretleri bekliyor$", 60)[0], flush=True)
    # Resimdeki kişinin eli havada ama duruyor: hiçbir işaret okunmamalı.
    time.sleep(15)
    print("  15 saniye sonra:", find("^Hazır, işaretleri bekliyor$", 10)[0], flush=True)
    print("  bildiği işaretler:", find("^ASL, 250 işaret$")[0], flush=True)
    log = shell("logcat -d -v time -s CanliCeviri")
    print(log, flush=True)
    if not re.search(r"İşaret modeli \d+ ms'de hazır", log):
        fail("Hazır işaretlerin modeli açılmadı")

    crash = shell("logcat -d -b crash")
    if APP in crash:
        fail(f"uygulama çöktü:\n{crash}")
    if problems:
        fail("; ".join(problems))
    print("\nHepsi tamam, çökme yok.")


if __name__ == "__main__":
    apk, out = sys.argv[1], Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    density = int(re.findall(r"\d+", shell("wm density"))[-1])
    try:
        main()
    finally:
        (out / "son-ekran.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
