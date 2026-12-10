#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成热敏打印机提示音 app/src/main/res/raw/printer.wav。

只用 Python 标准库（wave / struct / random / math），不依赖 numpy。

规格：
  - 16 kHz、单声道、16 bit PCM
  - 总长约 0.6 秒
  - 8~10 次高频短促噪声脉冲，每次 40~60 ms，脉冲间隔约 20 ms
  - 峰值不超过 -3 dBFS（约 0.71），带轻微包络避免爆音

用法：
  python tools/gen_printer_wav.py
"""

import math
import os
import random
import struct
import wave

SAMPLE_RATE = 16000
CHANNELS = 1
SAMPLE_WIDTH = 2  # bytes, 16 bit

TARGET_PEAK = 0.62          # 约 -4.2 dBFS，留足余量
PULSE_COUNT = 9
PULSE_MIN_MS = 40
PULSE_MAX_MS = 60
GAP_MS = 20
TOTAL_SECONDS = 0.6

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_PATH = os.path.join(REPO_ROOT, "app", "src", "main", "res", "raw", "printer.wav")


def build_pulses():
    """返回 [(start_sec, duration_sec), ...]，总长不超过 TOTAL_SECONDS。"""
    pulses = []
    cursor = 0.0
    rng = random.Random(20261204)
    for i in range(PULSE_COUNT):
        dur_ms = rng.uniform(PULSE_MIN_MS, PULSE_MAX_MS)
        dur = dur_ms / 1000.0
        # 最后一次脉冲若会超出总长，就把它压到边界内
        if cursor + dur > TOTAL_SECONDS:
            dur = max(0.01, TOTAL_SECONDS - cursor)
        pulses.append((cursor, dur))
        cursor += dur + GAP_MS / 1000.0
        if cursor >= TOTAL_SECONDS:
            break
    return pulses


def make_samples(pulses, seed=20261204):
    rng = random.Random(seed)
    total = int(SAMPLE_RATE * TOTAL_SECONDS)
    out = [0.0] * total

    # 每次脉冲的「走纸咔哒」基频，避开正中间，听感更接近真机
    for start, dur in pulses:
        base_hz = rng.uniform(1800.0, 3200.0)
        whine_hz = rng.uniform(3600.0, 5200.0)
        phase = rng.uniform(0.0, 2.0 * math.pi)
        n = int(dur * SAMPLE_RATE)
        i0 = int(start * SAMPLE_RATE)
        # 一阶高通状态
        hp_prev_in = 0.0
        hp_prev_out = 0.0
        for k in range(n):
            idx = i0 + k
            if idx >= total:
                break
            t = k / SAMPLE_RATE
            # 包络：2 ms 攻击 + 3 ms 释放，中间略微下沉，避免咔嗒爆音
            attack = min(1.0, t / 0.002)
            release_pos = dur - t
            release = min(1.0, max(0.0, release_pos / 0.003))
            env = attack * release * (0.82 + 0.18 * math.exp(-t / 0.02))
            # 噪声经过高通（近似带通下沿），去掉低频轰鸣
            white = rng.uniform(-1.0, 1.0)
            hp_out = 0.92 * (hp_prev_out + white - hp_prev_in)
            hp_prev_in = white
            hp_prev_out = hp_out
            noise = hp_out * 0.55
            # 打印头的高频啸叫
            whine = 0.32 * math.sin(2.0 * math.pi * whine_hz * t + phase)
            # 走纸的低频鼓点
            thunk = 0.18 * math.sin(2.0 * math.pi * base_hz * t + phase * 0.5)
            out[idx] += env * (noise + whine + thunk)

    # 整段峰值归一化到 TARGET_PEAK
    peak = max((abs(v) for v in out), default=0.0)
    if peak > 0.0:
        scale = TARGET_PEAK / peak
        out = [v * scale for v in out]
    return out


def write_wav(path, samples):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    frames = bytearray()
    for v in samples:
        s = int(max(-1.0, min(1.0, v)) * 32767)
        frames += struct.pack("<h", s)
    with wave.open(path, "wb") as w:
        w.setnchannels(CHANNELS)
        w.setsampwidth(SAMPLE_WIDTH)
        w.setframerate(SAMPLE_RATE)
        w.writeframes(bytes(frames))
    return len(frames)


def main():
    pulses = build_pulses()
    samples = make_samples(pulses)
    n = write_wav(OUT_PATH, samples)
    print("wrote %s" % OUT_PATH)
    print("samples=%d  duration=%.3fs  pulses=%d  bytes=%d"
          % (len(samples), len(samples) / float(SAMPLE_RATE), len(pulses), n))


if __name__ == "__main__":
    main()
