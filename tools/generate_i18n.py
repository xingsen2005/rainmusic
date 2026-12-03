# -*- coding: utf-8 -*-
"""从 i18n_data.py 生成各语言的 values-*/strings.xml。

用法：python tools/generate_i18n.py

规则：
- 语言名（lang_*）在所有语言资源里写法相同。
- 区域变体（en-rGB/en-rCA/fr-rCA/pt-rBR）只输出差异键，其余交给 Android 资源回退。
- 生成前校验：每个基准语言的键集合必须与默认中文完全一致，占位符 %1$d/%1$s 必须对齐。
"""
import os
import re
import sys
from xml.sax.saxutils import escape

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import i18n_data as d

RES = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                   "app", "src", "main", "res")

# 目录 -> (全量翻译, 覆盖差异)
TARGETS = {
    "values-zh-rTW": (d.ZH_TW, None),
    "values-en": (d.EN_US, None),
    "values-en-rGB": (d.EN_US, d.EN_GB_OVERRIDES),
    "values-en-rCA": (d.EN_US, d.EN_GB_OVERRIDES),
    "values-ja": (d.JA, None),
    "values-ko": (d.KO, None),
    "values-fr": (d.FR_FR, None),
    "values-fr-rCA": (d.FR_FR, d.FR_CA_OVERRIDES),
    "values-ru": (d.RU, None),
    "values-de": (d.DE, None),
    "values-es": (d.ES, None),
    "values-pt": (d.PT_PT, None),
    "values-pt-rBR": (d.PT_PT, d.PT_BR_OVERRIDES),
}


def placeholders(text):
    return sorted(re.findall(r"%\d+\$[ds]", text))


def default_strings():
    """以默认中文资源为准，避免翻译表与 values/strings.xml 悄悄漂移"""
    path = os.path.join(RES, "values", "strings.xml")
    text = open(path, encoding="utf-8").read()
    return dict(re.findall(r'<string name="([^"]+)">(.*?)</string>', text, re.S))


# 把第二批（原先硬编码的文案）并入各基准语言
for _base, _extra in [
    (d.ZH_CN, d.NEW_ZH_CN), (d.ZH_TW, d.NEW_ZH_TW), (d.EN_US, d.NEW_EN),
    (d.JA, d.NEW_JA), (d.KO, d.NEW_KO),
    (d.FR_FR, d.NEW_FR), (d.RU, d.NEW_RU), (d.DE, d.NEW_DE), (d.ES, d.NEW_ES),
    (d.PT_PT, d.NEW_PT),
]:
    _base.update(_extra)


def validate():
    default = default_strings()
    expected_keys = set(default) - set(d.LANG_NAMES)
    errors = []
    for name, data in [("ZH_CN", d.ZH_CN), ("ZH_TW", d.ZH_TW), ("EN_US", d.EN_US),
                       ("JA", d.JA), ("KO", d.KO), ("FR_FR", d.FR_FR), ("RU", d.RU),
                       ("DE", d.DE), ("ES", d.ES), ("PT_PT", d.PT_PT)]:
        missing = sorted(expected_keys - set(data))
        extra = sorted(set(data) - expected_keys)
        if missing:
            errors.append(f"{name} 缺少键: {missing}")
        if extra:
            errors.append(f"{name} 多出键: {extra}")
        for key in expected_keys & set(data):
            if placeholders(default[key]) != placeholders(data[key]):
                errors.append(f"{name}.{key} 占位符不匹配: {default[key]} vs {data[key]}")
    if errors:
        raise SystemExit("校验失败:\n" + "\n".join(errors))


def android_string(value):
    """Android 资源里裸单引号会被 AAPT2 当成转义起始符并报 Invalid unicode escape"""
    return escape(value).replace("'", "\\'")


def write_file(folder, values):
    os.makedirs(os.path.join(RES, folder), exist_ok=True)
    lines = ["<?xml version=\"1.0\" encoding=\"utf-8\"?>", "<resources>"]
    for key, value in values.items():
        lines.append(f'    <string name="{key}">{android_string(value)}</string>')
    lines.append("</resources>")
    path = os.path.join(RES, folder, "strings.xml")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    return path


def main():
    validate()
    base = dict(d.ZH_CN)
    base.update(d.LANG_NAMES)
    for folder, (full, overrides) in TARGETS.items():
        values = dict(full)
        values.update(d.LANG_NAMES)
        if overrides:
            # 区域变体：只保留差异键 + 语言名（语言名各区域写法相同，无需覆盖）
            values = dict(overrides)
        path = write_file(folder, values)
        print(f"{folder}: {len(values)} 条 -> {os.path.relpath(path)}")


if __name__ == "__main__":
    main()
