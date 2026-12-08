#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""Generate a design preview PNG for ChargeWatch (not a real device screenshot)."""
import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

W, H = 1200, 1120
SW, SH = 372, 824
PW, PH = 392, 844

BG_TOP = (10, 22, 38)
BG_BOTTOM = (5, 8, 15)
CARD = (16, 26, 44)
CARD_2 = (22, 36, 58)
BORDER = (42, 58, 82)
TEXT = (233, 241, 255)
MUTED = (143, 163, 192)
GREEN = (61, 224, 143)
CYAN = (76, 201, 240)
AMBER = (255, 200, 87)
NAVY = (7, 13, 24)
FONT = "C:/Windows/Fonts/msyh.ttc"
FONT_BOLD = "C:/Windows/Fonts/msyhbd.ttc"


def fnt(size, bold=False):
    return ImageFont.truetype(FONT_BOLD if bold else FONT, size)


def txt(d, xy, s, size, color=TEXT, bold=False, anchor="la"):
    d.text(xy, s, font=fnt(size, bold), fill=color, anchor=anchor)


def tw(d, s, size, bold=False):
    return d.textlength(s, font=fnt(size, bold))


def pill(d, x, y, s, fg, bg, size=11):
    w = tw(d, s, size, True) + 20
    d.rounded_rectangle((x, y, x + w, y + 23), radius=12, fill=bg)
    txt(d, (x + w / 2, y + 11), s, size, fg, True, "mm")


def card(d, box, radius=20, fill=CARD):
    d.rounded_rectangle(box, radius=radius, fill=fill, outline=BORDER, width=1)


def ic_bolt(d, cx, cy, c):
    d.polygon([(cx + 1, cy - 8), (cx - 7, cy + 1), (cx - 1, cy + 1),
               (cx - 2, cy + 8), (cx + 7, cy - 2), (cx + 1, cy - 2)], fill=c)


def ic_battery(d, cx, cy, c):
    d.rounded_rectangle((cx - 8, cy - 4, cx + 6, cy + 4), radius=2, outline=c, width=2)
    d.rectangle((cx + 7, cy - 1, cx + 9, cy + 2), fill=c)


def ic_temp(d, cx, cy, c):
    d.rounded_rectangle((cx - 2, cy - 8, cx + 2, cy + 2), radius=2, outline=c, width=2)
    d.ellipse((cx - 4, cy + 1, cx + 4, cy + 9), outline=c, width=2)
    d.line((cx, cy - 5, cx, cy + 4), fill=c, width=2)


def ic_clock(d, cx, cy, c):
    d.ellipse((cx - 8, cy - 8, cx + 8, cy + 8), outline=c, width=2)
    d.line((cx, cy - 5, cx, cy), fill=c, width=2)
    d.line((cx, cy, cx + 4, cy + 2), fill=c, width=2)


def tile(d, box, label, value, unit, accent, icon, hint=None):
    card(d, box, 18)
    x, y = box[0] + 13, box[1] + 12
    bg = tuple(int(a * 0.20 + 16 * 0.80) for a in accent)
    d.rounded_rectangle((x, y, x + 28, y + 28), radius=9, fill=bg)
    icon(d, x + 14, y + 14, accent)
    txt(d, (x + 36, y + 2), label, 10, MUTED)
    txt(d, (box[0] + 13, box[1] + 46), value, 21, TEXT, True)
    txt(d, (box[0] + 17 + tw(d, value, 21, True), box[1] + 53), unit, 10, MUTED)
    if hint:
        txt(d, (box[0] + 13, box[1] + 75), hint, 9, MUTED)


def ring(d, cx, cy, r, level, target):
    d.arc((cx - r, cy - r, cx + r, cy + r), 135, 405, fill=(34, 49, 73), width=8)
    sweep = 270 * level / 100
    for i in range(40):
        a0 = 135 + sweep * i / 40
        a1 = 135 + sweep * (i + 1) / 40 + 0.7
        t = i / 39
        col = (int(CYAN[0] * (1 - t) + GREEN[0] * t),
               int(CYAN[1] * (1 - t) + GREEN[1] * t),
               int(CYAN[2] * (1 - t) + GREEN[2] * t))
        d.arc((cx - r, cy - r, cx + r, cy + r), a0, a1, fill=col, width=8)
    a = math.radians(135 + 270 * target / 100)
    d.line((cx + (r - 5) * math.cos(a), cy + (r - 5) * math.sin(a),
            cx + (r + 4) * math.cos(a), cy + (r + 4) * math.sin(a)), fill=AMBER, width=2)
    txt(d, (cx, cy - 7), f"{level}%", 22, TEXT, True, "mm")
    txt(d, (cx, cy + 14), f"目标 {target}%", 9, MUTED, False, "mm")


def chart(d, box, out, inn):
    x0, y0, x1, y1 = box
    for i in range(3):
        y = y0 + (y1 - y0) * i / 2
        d.line((x0, y, x1, y), fill=(34, 49, 73), width=1)
    n = len(out)
    xs = [x0 + (x1 - x0) * i / (n - 1) for i in range(n)]
    ys_out = [y0 + (y1 - y0) * v for v in out]
    ys_in = [y0 + (y1 - y0) * v for v in inn]
    d.polygon(list(zip(xs, ys_out)) + [(x1, y1), (x0, y1)], fill=(14, 38, 52))
    d.line(list(zip(xs, ys_out)), fill=CYAN, width=2, joint="curve")
    d.line(list(zip(xs, ys_in)), fill=GREEN, width=2, joint="curve")


def screen_base():
    img = Image.new("RGBA", (SW, SH), NAVY + (255,))
    d = ImageDraw.Draw(img)
    txt(d, (20, 15), "16:24", 13, TEXT, True)
    txt(d, (SW - 20, 15), "5G   78%", 11, (207, 224, 247), False, "ra")
    return img, d


def nav(d, active):
    d.rectangle((0, 748, SW, SH), fill=(16, 26, 44))
    d.line((0, 748, SW, 748), fill=BORDER, width=1)
    items = [("实时", ic_bolt), ("记录", ic_clock), ("设置", ic_temp)]
    for i, (label, icon) in enumerate(items):
        cx = SW * (i + 0.5) / 3
        col = GREEN if i == active else MUTED
        icon(d, cx, 777, col)
        txt(d, (cx, 794), label, 9, col, False, "mm")


def make_live():
    img, d = screen_base()
    txt(d, (18, 48), "充电监测", 27, TEXT, True)
    txt(d, (18, 82), "无 root · 安卓原生 API", 11, MUTED)
    pill(d, SW - 84, 52, "充电中", GREEN, (16, 46, 34), 11)

    d.rounded_rectangle((18, 104, SW - 18, 348), radius=22,
                        fill=(15, 32, 43), outline=(45, 96, 72), width=1)
    txt(d, (32, 120), "输出功率", 11, MUTED)
    pill(d, 100, 116, "估算", AMBER, (46, 38, 16), 9)
    txt(d, (32, 142), "32.4", 44, TEXT, True)
    txt(d, (118, 168), "W", 13, MUTED)
    txt(d, (32, 194), "充电器端 · 超级快充", 9, MUTED)
    d.line((198, 120, 198, 204), fill=BORDER, width=1)
    txt(d, (214, 120), "输入功率", 11, MUTED)
    pill(d, 282, 116, "实测", GREEN, (18, 48, 34), 9)
    txt(d, (214, 142), "30.9", 44, TEXT, True)
    txt(d, (300, 168), "W", 13, MUTED)
    txt(d, (214, 194), "电池端 · 4.21 V", 9, MUTED)
    d.line((32, 216, SW - 32, 216), fill=BORDER, width=1)

    ring(d, 78, 280, 38, 78, 95)
    txt(d, (138, 234), "正在充电", 15, TEXT, True)
    txt(d, (138, 256), "充电器 · 充电中", 10, MUTED)
    txt(d, (138, 278), "预计约 14 分钟达到 95%", 11, GREEN, True)
    d.rounded_rectangle((138, 300, SW - 34, 306), radius=3, fill=(34, 49, 73))
    d.rounded_rectangle((138, 300, 138 + (SW - 172) * 0.78, 306), radius=3, fill=GREEN)
    txt(d, (138, 314), "本会话已持续 18 分 06 秒", 9, MUTED)

    tile(d, (18, 362, 182, 450), "电池电压", "4.21", "V", CYAN, ic_bolt)
    tile(d, (190, 362, SW - 18, 450), "电池电流", "7.34", "A", GREEN, ic_battery, "流入电池")
    tile(d, (18, 460, 182, 548), "电池温度", "33.2", "°C", AMBER, ic_temp, "阈值 40.0 °C")
    tile(d, (190, 460, SW - 18, 548), "本次充入", "1,842", "mAh", AMBER, ic_clock, "已持续 18 分")

    card(d, (18, 560, SW - 18, 738), 20)
    txt(d, (34, 574), "实时功率曲线", 15, TEXT, True)
    txt(d, (34, 596), "最近 4 分钟", 9, MUTED)
    pill(d, SW - 92, 572, "1 秒刷新", GREEN, (16, 46, 34), 9)
    d.ellipse((34, 618, 41, 625), fill=CYAN)
    txt(d, (47, 613), "充电器输出", 9, MUTED)
    d.ellipse((124, 618, 131, 625), fill=GREEN)
    txt(d, (137, 613), "电池输入", 9, MUTED)
    out = [0.42, 0.38, 0.46, 0.34, 0.50, 0.40, 0.31, 0.38, 0.30, 0.36, 0.27, 0.33]
    inn = [0.50, 0.46, 0.54, 0.42, 0.58, 0.48, 0.39, 0.46, 0.38, 0.44, 0.35, 0.41]
    chart(d, (34, 640, SW - 34, 720), out, inn)
    nav(d, 0)
    return img


def make_history():
    img, d = screen_base()
    txt(d, (18, 48), "充电记录", 27, TEXT, True)
    txt(d, (18, 82), "达到目标电量时自动生成", 11, MUTED)
    txt(d, (SW - 34, 52), "⇪", 18, (157, 176, 204), False, "ra")

    for i, (label, value, col) in enumerate([("记录总数", "12 次", TEXT), ("已达标", "10 次", GREEN), ("平均用时", "38 分", CYAN)]):
        x = 18 + i * 116
        card(d, (x, 104, x + 108, 170), 15)
        txt(d, (x + 12, 114), label, 9, MUTED)
        txt(d, (x + 12, 132), value, 17 if i < 2 else 14, col, True)

    for i, (label, on) in enumerate([("全部", True), ("已达标", False), ("未达标", False)]):
        x = 18 + i * 76
        w = tw(d, label, 10, True) + 22
        d.rounded_rectangle((x, 182, x + w, 206), radius=12,
                            fill=(17, 43, 34) if on else CARD,
                            outline=(61, 224, 143) if on else BORDER)
        txt(d, (x + w / 2, 193), label, 10, GREEN if on else MUTED, True, "mm")

    records = [
        ("今天 15:42", "18% → 95% · 充电器", "38 分 12 秒", "30.7 W", "3,260 mAh", "33.4 W", "34.6 °C", "462", True),
        ("昨天 21:10", "31% → 95% · 充电器", "41 分 05 秒", "27.9 W", "2,890 mAh", "31.8 W", "33.8 °C", "491", True),
        ("11-07 09:26", "44% → 82% · USB 供电", "17 分 44 秒", "12.3 W", "1,910 mAh", "13.1 W", "30.2 °C", "212", False),
    ]
    y = 218
    for date, sub, dur, avg, mah, peak, temp, samples, reached in records:
        card(d, (18, y, SW - 18, y + 124), 20)
        txt(d, (32, y + 12), date, 12, TEXT, True)
        txt(d, (32, y + 30), sub, 9, MUTED)
        pill(d, SW - 104, y + 12, "95% 报告" if reached else "未达标",
             GREEN if reached else AMBER, (16, 46, 34) if reached else (46, 38, 16), 9)
        txt(d, (32, y + 48), "达到 95% 用时" if reached else "已记录时长", 9, MUTED)
        txt(d, (32, y + 60), dur, 24, TEXT, True)
        txt(d, (SW - 32, y + 48), "平均输出", 9, MUTED, False, "ra")
        txt(d, (SW - 32, y + 60), avg, 18, CYAN, True, "ra")
        cols = [("充入电量", mah), ("峰值输出", peak), ("最高温度", temp), ("样本", samples)]
        for j, (lab, val) in enumerate(cols):
            x = 32 + j * 82
            txt(d, (x, y + 94), lab, 8, MUTED)
            txt(d, (x, y + 106), val, 10, TEXT, True)
        y += 134

    card(d, (18, y, SW - 18, y + 66), 18)
    txt(d, (32, y + 12), "双功率说明", 12, TEXT, True)
    txt(d, (32, y + 32), "输入功率：电池电压 × 电流（实测）", 9, MUTED)
    txt(d, (32, y + 46), "输出功率：充电器节点实测，或「输入 + 系统负载」估算", 9, MUTED)
    nav(d, 1)
    return img


def main():
    canvas = Image.new("RGBA", (W, H), BG_BOTTOM + (255,))
    d = ImageDraw.Draw(canvas)
    for y in range(H):
        t = y / H
        col = tuple(int(BG_TOP[i] * (1 - t) + BG_BOTTOM[i] * t) for i in range(3))
        d.line((0, y, W, y), fill=col)
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse((-260, -420, 760, 480), fill=(20, 60, 90, 70))
    canvas = Image.alpha_composite(canvas, glow)

    d = ImageDraw.Draw(canvas)
    txt(d, (54, 34), "ChargeWatch 充电监测", 26, TEXT, True)
    txt(d, (54 + tw(d, "ChargeWatch 充电监测", 26, True) + 16, 44),
        "界面设计预览 · 非真机截图 · Android 免 root", 12, MUTED)

    def paste(screen, x, y):
        shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ImageDraw.Draw(shadow).rounded_rectangle(
            (x - 4, y + 12, x + PW + 4, y + PH + 20), radius=52, fill=(0, 0, 0, 120))
        canvas.alpha_composite(shadow)
        dr = ImageDraw.Draw(canvas)
        dr.rounded_rectangle((x, y, x + PW, y + PH), radius=48,
                             fill=(28, 39, 58), outline=(62, 80, 108), width=2)
        dr.rounded_rectangle((x + 10, y + 10, x + PW - 10, y + PH - 10), radius=39, fill=NAVY)
        mask = Image.new("L", (SW, SH), 0)
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, SW, SH), radius=38, fill=255)
        canvas.paste(screen, (x + 10, y + 10), mask)

    paste(make_live(), 54, 92)
    paste(make_history(), 504, 92)

    x = 954
    txt(d, (x, 120), "核心能力", 20, TEXT, True)
    features = [
        ("双功率实时显示", "输出 / 输入同屏，1 秒刷新"),
        ("95% 自动报告", "达标签字即落盘，锁屏不丢"),
        ("放电使用记录", "A%→B%、时长、耗电一目了然"),
        ("完整充电曲线", "功率 / 温度 / 电量可回溯"),
        ("MIUI 保活引导", "自启动、电池优化一键跳转"),
        ("CSV 数据导出", "摘要 + 逐点采样，Excel 直开"),
        ("无 root · 无网络", "只读系统 API，数据只在本机"),
    ]
    yy = 168
    for title, desc in features:
        d.ellipse((x, yy + 4, x + 8, yy + 12), fill=GREEN)
        txt(d, (x + 18, yy), title, 13, TEXT, True)
        txt(d, (x + 18, yy + 21), desc, 10, MUTED)
        yy += 64

    txt(d, (W / 2, H - 34), "设计预览：用于说明界面结构，实际 APK 以 Jetpack Compose 渲染为准", 12, MUTED, False, "mm")
    out = Path(__file__).resolve().parent.parent / "docs" / "preview.png"
    canvas.convert("RGB").save(out, quality=95)
    print("saved", out, canvas.size)


if __name__ == "__main__":
    main()
