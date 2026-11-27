"""Generate the Skat's original spatial loops and short sound effects."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / ".verification/vehicle-audio-r1/python"))
import imageio_ffmpeg
import numpy as np


RATE = 44_100
SECONDS = 5
COUNT = RATE * SECONDS
TIME = np.arange(COUNT) / RATE
OUT = ROOT / "src/main/resources/assets/interstice"


def filtered_noise(seed, low, high, count=COUNT):
    rng = np.random.default_rng(seed)
    spectrum = np.fft.rfft(rng.normal(size=count))
    frequencies = np.fft.rfftfreq(count, 1 / RATE)
    response = np.minimum(1, (frequencies / low) ** 3) / (1 + (frequencies / high) ** 4)
    wave = np.fft.irfft(spectrum * response, count)
    return wave / np.sqrt(np.mean(wave ** 2))


def normalize(wave, rms):
    wave = wave - wave.mean()
    return np.tanh(wave * rms / np.sqrt(np.mean(wave ** 2))).astype("<f4")


def pulse(hz):
    return 2 * np.pi * hz * TIME


def engine():
    # Integer cycle counts over the loop keep the twin propellers' tone continuous.
    blades = pulse(43) + .05 * np.sin(pulse(2.4))
    exhaust = sum(np.sin(blades * harmonic + .18 * harmonic) / harmonic ** 1.75 for harmonic in range(1, 8))
    fan = filtered_noise(2451, 90, 1500) * (.58 + .21 * np.cos(blades))
    mechanical = .14 * np.sin(pulse(86)) + .075 * np.sin(pulse(258))
    return normalize(.9 * exhaust + .26 * fan + .3 * np.sin(pulse(32)) + mechanical, .29)


def wash():
    swell = .74 + .17 * np.sin(pulse(.6)) + .09 * np.sin(pulse(1.4) + 1.2)
    foam = (.68 + .32 * np.cos(pulse(2.6) + .5 * np.sin(pulse(.8)))) ** 2
    waves = filtered_noise(2882, 115, 690)
    spray = filtered_noise(2903, 320, 2450)
    hull = filtered_noise(3510, 37, 125)
    return normalize((.61 * waves + .23 * hull) * swell + spray * (.08 + .16 * foam), .24)


def timeline(seconds):
    return np.arange(round(seconds * RATE)) / RATE


def outline(time, points):
    x, y = zip(*points)
    return np.interp(time, x, y)


def phase(frequency):
    return np.cumsum(frequency) * (2 * np.pi / RATE)


def start():
    time = timeline(1.08)
    crank_phase = phase(outline(time, [(0, 12), (.23, 21), (1.08, 34)]))
    crank = filtered_noise(3411, 170, 1370, time.size) * (.44 + .35 * np.sin(crank_phase))
    crank_level = outline(time, [(0, 0), (.025, 1), (.19, .85), (.34, 0), (1.08, 0)])
    exhaust_phase = phase(outline(time, [(0, 29), (.18, 30), (.47, 42), (1.08, 43)]))
    exhaust = sum(np.sin(exhaust_phase * i) / i ** 1.55 for i in range(1, 9))
    exhaust_level = outline(time, [(0, 0), (.19, .16), (.26, 1), (.52, .46), (.85, .13), (1.08, 0)])
    air = filtered_noise(3412, 130, 970, time.size) * (.7 + .25 * np.cos(exhaust_phase))
    return normalize(crank * crank_level + (exhaust + .32 * air) * exhaust_level, .24)


def wave():
    time = timeline(.85)
    swell = outline(time, [(0, 0), (.032, .95), (.09, .8), (.23, .21), (.74, 0)])
    droplets = outline(time, [(0, 0), (.065, .1), (.16, .5), (.30, .28), (.85, 0)])
    water = filtered_noise(1213, 155, 1230, time.size)
    spray = filtered_noise(1214, 830, 4100, time.size) * (.72 + .23 * np.sin(time * 64))
    thump = np.sin(phase(104 - 71 * time)) * np.exp(-time * 24) * np.minimum(1, time * 100)
    return normalize(swell * water + .45 * thump + droplets * spray, .17)


def latch():
    time = timeline(.37)
    first = np.minimum(1, time * 500) * np.exp(-time * 42)
    catch_time = np.maximum(0, time - .085)
    catch = np.minimum(1, catch_time * 650) * np.exp(-catch_time * 32)
    steel = sum(a * np.sin(2 * np.pi * f * catch_time) for f, a in [(449, .44), (819, .32), (1660, .12)])
    click = filtered_noise(4392, 340, 4400, time.size)
    return normalize(first * click * .55 + catch * (.52 * click + steel), .16)


def horn():
    time = timeline(.98)
    # The sliding fundamental and shifting vowel resonances give the electric horn a meow.
    fundamental = outline(time, [(0, 330), (.14, 508), (.29, 560), (.46, 471), (.71, 300), (.98, 259)])
    fundamental += np.sin(time * 2 * np.pi * 6.7) * 8
    voice_phase = phase(fundamental)
    first = outline(time, [(0, 350), (.18, 790), (.38, 1050), (.72, 480), (.98, 360)])
    second = outline(time, [(0, 1800), (.30, 2120), (.55, 1180), (.98, 910)])
    voice = np.sin(voice_phase) * .55
    for harmonic in range(2, 9):
        hz = fundamental * harmonic
        gain = np.exp(-((hz - first) / 420) ** 2) + .25 * np.exp(-((hz - second) / 520) ** 2)
        voice += np.sin(voice_phase * harmonic) * gain / harmonic ** .66
    envelope = outline(time, [(0, 0), (.055, .24), (.18, .83), (.36, 1), (.65, .57), (.98, 0)])
    diaphragm = np.sin(phase(fundamental * .5)) * (.18 + .18 * np.sin(voice_phase) ** 2)
    air = filtered_noise(8228, 880, 2760, time.size) * .025
    return normalize((voice + diaphragm + air) * envelope, .30)


def encode(name, wave):
    target = OUT / "sounds/skat" / (name + ".ogg")
    target.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run([
        imageio_ffmpeg.get_ffmpeg_exe(), "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1",
        "-i", "pipe:0", "-fflags", "+bitexact", "-flags:a", "+bitexact", "-map_metadata", "-1",
        "-c:a", "libvorbis", "-q:a", "4", str(target),
    ], input=wave.tobytes(), check=True)
    data = target.read_bytes()
    return {"seconds": len(wave) / RATE, "channels": 1, "sha256": hashlib.sha256(data).hexdigest(), "bytes": len(data)}


if __name__ == "__main__":
    sounds = (("engine", engine), ("wash", wash), ("start", start), ("wave", wave), ("latch", latch), ("horn", horn))
    files = {name: encode(name, make()) for name, make in sounds}
    provenance = {
        "origin": "Original deterministic synthesis of propellers, hull wash, engine startup, bow wave, latch, and meowing electric horn.",
        "generator": "tools/vehicle-audio/BuildSkatSounds.py",
        "files": files,
    }
    (OUT / "provenance/skat_audio.json").write_text(json.dumps(provenance, indent=2) + "\n", encoding="utf8")
    print(json.dumps(files))
