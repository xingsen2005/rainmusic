# -*- coding: utf-8 -*-
"""生成「永久删除」功能用的测试音频，并打印推到真机所需的命令。

为什么要造一个 WAV 而不是复制一首歌：
- 复制出来的文件 ID3 标签与原曲完全一样，列表里会出现两条一模一样的记录，删完分不清删的是哪条；
- 裸 WAV 没有标签，MediaStore 用文件名当标题，测完一眼能认出来。

长度必须超过 30 秒：媒体来源默认开启「不扫描 30 秒以下的音频」，太短的测试文件
根本不会出现在库里，会误判成"扫描失败"。

用法：python tools/make_test_audio.py
"""
import math
import os
import struct
import wave

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                   "build", "test_audio", "RainMusic_delete_test.wav")
SECONDS = 90
RATE = 8000


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with wave.open(OUT, "w") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        buf = bytearray()
        for i in range(RATE * SECONDS):
            # 极轻的 440Hz 正弦：整段纯静音在个别实现里会被当成损坏文件
            buf += struct.pack("<h", int(300 * math.sin(2 * math.pi * 440 * i / RATE)))
        w.writeframes(bytes(buf))

    print(f"已生成 {OUT} ({os.path.getsize(OUT)} bytes, {SECONDS}s)")
    print("推到真机并索引入媒体库：")
    print(f'  adb push "{OUT}" /sdcard/Music/RainMusic_delete_test.wav')
    print("  adb shell content call --uri content://media "
          "--method scan_file --arg /sdcard/Music/RainMusic_delete_test.wav")
    print("清理：")
    print("  adb shell rm -f /sdcard/Music/RainMusic_delete_test.wav")


if __name__ == "__main__":
    main()
