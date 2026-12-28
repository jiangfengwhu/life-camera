#!/usr/bin/env python3
"""
离线物理声学合成脚本：为「人生相机」生成 5 个高保真、无版权风险的 16-bit PCM .wav 拟音文件。

输出目录：assets/sfx/
1. dial_tick.wav        (~25ms)  精密黄铜棘轮拨动哒声
2. shutter_clack.wav    (~90ms)  复古机械镜间快门清脆咔嚓声
3. brass_stamp_thud.wav (~260ms) 厚重黄铜印章压入银盐相纸的闷响 + 余韵悠长的微弱古铜共鸣钟音
4. paper_flip.wav       (~110ms) 厚重棉浆相纸/便签翻页摩擦沙沙声
5. velvet_latch.wav     (~75ms)  博物馆木匣铜扣轻启/徽章落入丝绒凹槽的温润轻响
"""

import math
import os
import random
import struct
import wave

SAMPLE_RATE = 44100


def _write_wav(path: str, samples: list[float]) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    # Peak normalize gently with headroom to avoid harsh clipping
    peak = max((abs(s) for s in samples), default=1.0)
    scale = 0.88 / peak if peak > 1e-6 else 1.0
    pcm = bytearray()
    for s in samples:
        v = max(-1.0, min(1.0, s * scale))
        pcm.extend(struct.pack("<h", int(round(v * 32767.0))))

    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)  # 16-bit PCM
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(bytes(pcm))


def _one_pole_lowpass(samples: list[float], cutoff_hz: float) -> list[float]:
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SAMPLE_RATE
    alpha = dt / (rc + dt)
    out: list[float] = []
    prev = 0.0
    for x in samples:
        prev = prev + alpha * (x - prev)
        out.append(prev)
    return out


def _one_pole_highpass(samples: list[float], cutoff_hz: float) -> list[float]:
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SAMPLE_RATE
    alpha = rc / (rc + dt)
    out: list[float] = []
    prev_y = 0.0
    prev_x = 0.0
    for x in samples:
        y = alpha * (prev_y + x - prev_x)
        out.append(y)
        prev_y = y
        prev_x = x
    return out


def synth_dial_tick() -> list[float]:
    """~25ms 精密黄铜棘轮拨动哒声"""
    rng = random.Random(101)
    n = int(SAMPLE_RATE * 0.025)
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        # Crisp sub-millisecond brass pawl transient
        imp = math.exp(-t * 1100.0) * (0.65 + 0.35 * rng.uniform(-1.0, 1.0))
        # High-Q damped brass ratchet partials
        brass = (
            0.55 * math.sin(2.0 * math.pi * 3420.0 * t) * math.exp(-t * 260.0)
            + 0.32 * math.sin(2.0 * math.pi * 6890.0 * t) * math.exp(-t * 380.0)
            + 0.18 * math.sin(2.0 * math.pi * 10850.0 * t) * math.exp(-t * 520.0)
        )
        # Tiny mechanical housing body click
        body = 0.25 * math.sin(2.0 * math.pi * 920.0 * t) * math.exp(-t * 320.0)
        env = 1.0 - math.exp(-t * 6000.0)
        fade_out = 1.0 if i < n - 60 else (n - i) / 60.0
        out.append((imp * 0.55 + brass + body) * env * fade_out)
    return out


def synth_shutter_clack() -> list[float]:
    """~90ms 复古机械镜间快门清脆咔嚓声"""
    rng = random.Random(202)
    n = int(SAMPLE_RATE * 0.090)
    noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    crisp_noise = _one_pole_highpass(_one_pole_lowpass(noise, 7200.0), 1400.0)

    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        # Stage 1 (0ms): First curtain release sharp metallic click
        s1 = (
            0.70 * crisp_noise[i] * math.exp(-t * 240.0)
            + 0.45 * math.sin(2.0 * math.pi * 2850.0 * t) * math.exp(-t * 210.0)
            + 0.30 * math.sin(2.0 * math.pi * 5600.0 * t) * math.exp(-t * 340.0)
            + 0.35 * math.sin(2.0 * math.pi * 240.0 * t) * math.exp(-t * 140.0)
        )

        # Stage 2 (26ms): Second curtain damped clack + Leica brass chassis recoil
        t2 = t - 0.026
        s2 = 0.0
        if t2 >= 0.0:
            s2 = (
                0.55 * crisp_noise[i] * math.exp(-t2 * 165.0)
                + 0.42 * math.sin(2.0 * math.pi * 1780.0 * t2) * math.exp(-t2 * 150.0)
                + 0.28 * math.sin(2.0 * math.pi * 4120.0 * t2) * math.exp(-t2 * 240.0)
                + 0.48 * math.sin(2.0 * math.pi * 168.0 * t2) * math.exp(-t2 * 95.0)
            )

        fade_out = 1.0 if i < n - 180 else (n - i) / 180.0
        out.append((s1 + s2) * fade_out)
    return out


def synth_brass_stamp_thud() -> list[float]:
    """~260ms 厚重黄铜印章压入银盐相纸的闷响 + 余韵悠长的微弱古铜共鸣钟音"""
    rng = random.Random(303)
    n = int(SAMPLE_RATE * 0.260)
    raw_noise = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    paper_slap = _one_pole_lowpass(raw_noise, 1800.0)

    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        # Heavy walnut tabletop + cotton paper bass thud with pitch drop
        freq_drop = 128.0 - 46.0 * (1.0 - math.exp(-t * 36.0))
        thud = (
            0.88 * math.sin(2.0 * math.pi * freq_drop * t) * math.exp(-t * 24.0)
            + 0.44 * math.sin(2.0 * math.pi * 68.0 * t) * math.exp(-t * 18.0)
        )
        # Contact slap of solid brass die hitting heavy cotton rag paper
        slap = 0.52 * paper_slap[i] * math.exp(-t * 180.0)
        # Subtle warm antique bronze harmonic bell shimmer tail
        attack_ring = 1.0 - math.exp(-t * 140.0)
        bronze_ring = attack_ring * (
            0.14 * math.sin(2.0 * math.pi * 824.0 * t) * math.exp(-t * 9.5)
            + 0.08 * math.sin(2.0 * math.pi * 1656.0 * t) * math.exp(-t * 13.0)
            + 0.045 * math.sin(2.0 * math.pi * 2492.0 * t) * math.exp(-t * 18.0)
        )
        env = 1.0 - math.exp(-t * 1200.0)
        fade_out = 1.0 if i < n - 600 else (n - i) / 600.0
        out.append((thud + slap + bronze_ring) * env * fade_out)
    return out


def synth_paper_flip() -> list[float]:
    """~110ms 厚重棉浆相纸/便签翻页摩擦沙沙声"""
    rng = random.Random(404)
    n = int(SAMPLE_RATE * 0.110)
    raw = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    # Band-pass filtered cotton fiber friction (900Hz - 5200Hz)
    band = _one_pole_highpass(_one_pole_lowpass(raw, 5200.0), 900.0)
    warm_body = _one_pole_lowpass(raw, 650.0)

    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        u = i / n
        # Organic two-crest brush envelope (lift + glide settle)
        crest1 = math.exp(-((u - 0.24) / 0.17) ** 2)
        crest2 = 0.72 * math.exp(-((u - 0.64) / 0.22) ** 2)
        env = (crest1 + crest2) * math.sin(math.pi * u) ** 0.5
        # Micro-flutter modulation from heavyweight cotton grain
        flutter = 0.85 + 0.15 * math.sin(2.0 * math.pi * 58.0 * t)
        out.append((band[i] * 0.82 + warm_body[i] * 0.28) * env * flutter)
    return out


def synth_velvet_latch() -> list[float]:
    """~75ms 博物馆木匣铜扣轻启/徽章落入丝绒凹槽的温润轻响"""
    rng = random.Random(505)
    n = int(SAMPLE_RATE * 0.075)
    raw = [rng.uniform(-1.0, 1.0) for _ in range(n)]
    soft_felt = _one_pole_lowpass(raw, 1400.0)

    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        # Warm walnut wood & velvet cushion low resonance
        wood = (
            0.56 * math.sin(2.0 * math.pi * 215.0 * t) * math.exp(-t * 58.0)
            + 0.34 * math.sin(2.0 * math.pi * 410.0 * t) * math.exp(-t * 85.0)
        )
        # Soft velvet contact puff
        velvet = 0.32 * soft_felt[i] * math.exp(-t * 110.0)
        # Delicate antique brass clasp detent click at 12ms
        t_latch = t - 0.012
        clasp = 0.0
        if t_latch >= 0.0:
            clasp = (
                0.38 * math.sin(2.0 * math.pi * 1940.0 * t_latch) * math.exp(-t_latch * 175.0)
                + 0.22 * math.sin(2.0 * math.pi * 3880.0 * t_latch) * math.exp(-t_latch * 260.0)
            )
        env = 1.0 - math.exp(-t * 1800.0)
        fade_out = 1.0 if i < n - 200 else (n - i) / 200.0
        out.append((wood + velvet + clasp) * env * fade_out)
    return out


def main() -> None:
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out_dir = os.path.join(repo_root, "assets", "sfx")
    targets = {
        "dial_tick.wav": synth_dial_tick(),
        "shutter_clack.wav": synth_shutter_clack(),
        "brass_stamp_thud.wav": synth_brass_stamp_thud(),
        "paper_flip.wav": synth_paper_flip(),
        "velvet_latch.wav": synth_velvet_latch(),
    }
    for filename, samples in targets.items():
        full_path = os.path.join(out_dir, filename)
        _write_wav(full_path, samples)
        dur_ms = len(samples) / SAMPLE_RATE * 1000.0
        size_kb = os.path.getsize(full_path) / 1024.0
        print(f"Generated {filename:22s} | {dur_ms:5.1f} ms | {size_kb:5.1f} KB")


if __name__ == "__main__":
    main()
