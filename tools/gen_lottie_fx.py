#!/usr/bin/env python3
"""Generate the stage-fx Lottie JSONs (repo-owned, self-authored).

资产口径（lottie-fx-plan-20261123.md §3）：透明背景、无 AE 表达式、无内嵌位图、
无 matte、单文件 <=100KB、循环类首尾同态。全部由本脚本生成——许可=仓库自制，
不引第三方素材，商用无障碍（见 feature-companion/src/main/assets/fx/README.md）。

用法:
    python3 -I tools/gen_lottie_fx.py [asset ...]     # 全部或指定几条
生成到 feature-companion/src/main/assets/fx/。
"""
import json
import math
import os
import sys

OUT = os.path.join(os.path.dirname(__file__), "..",
                   "feature-companion", "src", "main", "assets", "fx")
FPS = 30


# ---- Lottie 构件小工具 ----------------------------------------------------

def static(value, dim=1):
    return {"a": 0, "k": [value] * dim if dim > 1 and not isinstance(value, list) else value}


def anim(times, values, dim=1, ease=1 / 3.0):
    """AE 风格关键帧（Lottie v5）。ease 为贝塞尔手柄归一化位置。"""
    kfs = []
    n = len(times)
    for idx, t in enumerate(times):
        v = values[idx]
        if not isinstance(v, list):
            v = [v] * dim
        kf = {"s": v, "t": t}
        if idx < n - 1:
            kf["o"] = {"x": [ease] * dim, "y": [0.0] * dim}
        if idx > 0:
            kf["i"] = {"x": [1.0 - ease] * dim, "y": [1.0] * dim}
        kfs.append(kf)
    return {"a": 1, "k": kfs}


def transform(p, o=None, s=None, r=None, a=None):
    return {
        "o": o if o is not None else static(100),
        "r": r if r is not None else static(0),
        "p": p if p is not None else static([0, 0], 2),
        "a": a if a is not None else static([0, 0], 2),
        "s": s if s is not None else static([100, 100], 2),
    }


def shape_layer(name, shapes, ks, ip, op, ind=1):
    return {
        "ddd": 0, "ind": ind, "ty": 4, "nm": name, "sr": 1,
        "ks": ks, "ao": 0, "shapes": shapes, "ip": ip, "op": op, "st": 0,
    }


def path_shape(vertices, in_tan, out_tan, closed=True):
    return {"ty": "sh", "ks": {"a": 0, "k": {
        "i": in_tan, "o": out_tan, "v": vertices, "c": closed}}}


def fill(color, opacity=100):
    return {"ty": "fl", "c": static([*color, 1]), "o": static(opacity), "r": 1}


def stroke(color, width, opacity=100):
    return {"ty": "st", "c": static([*color, 1]), "o": static(opacity),
            "w": static(width), "lc": 2, "lj": 2, "ml": 4}


def group(items):
    return {"ty": "gr", "it": items + [
        {"ty": "tr", "p": static([0, 0], 2), "a": static([0, 0], 2),
         "s": static([100, 100], 2), "r": static(0), "o": static(100)}]}


def comp(w, h, ip, op, layers, name="fx"):
    return {"v": "5.7.4", "fr": FPS, "ip": ip, "op": op, "w": w, "h": h,
            "nm": name, "ddd": 0, "assets": [], "layers": layers}


# ---- fx_pat_head：爱心弹跳（头部锚点，事件响应类） --------------------------

def heart_path(scale=1.0):
    """手绘心形贝塞尔（居中于原点），6 顶点 6 段。"""
    verts = [
        (0.0, 182), (-196, -58), (-71, -183),
        (0, -118), (71, -183), (196, -58),
    ]
    ins = [
        (106, -70), (0, 100), (-65, 0),
        (-6, -30), (-45, 0), (0, -75),
    ]
    outs = [
        (-106, -70), (0, -75), (45, 0),
        (6, -30), (65, 0), (0, 100),
    ]
    f = lambda pts: [[round(x * scale, 1), round(y * scale, 1)] for x, y in pts]
    return path_shape(f(verts), f(ins), f(outs))


def heart_shape(scale=1.0):
    return group([heart_path(scale), fill((1.0, 0.31, 0.38))])


def fx_pat_head():
    big = shape_layer(
        "heart", [heart_shape()],
        transform(
            p=anim([0, 12, 26, 44], [[256, 286], [256, 260], [256, 238], [256, 160]], 2),
            o=anim([0, 4, 34, 44], [0, 100, 100, 0]),
            s=anim([0, 12, 22, 32, 44],
                   [[20, 20], [115, 115], [95, 95], [105, 105], [100, 100]], 2),
        ),
        ip=0, op=45, ind=2)
    small = shape_layer(
        "heart-sm", [heart_shape(0.45)],
        transform(
            p=anim([8, 20, 44], [[186, 290], [170, 242], [152, 178]], 2),
            o=anim([8, 14, 36, 44], [0, 100, 100, 0]),
            s=anim([8, 18, 28, 44], [[20, 20], [110, 110], [100, 100], [92, 92]], 2),
        ),
        ip=8, op=45, ind=1)
    return comp(512, 512, 0, 45, [big, small], "fx_pat_head")


# ---- fx_wave：光弧划过（手部锚点，事件响应类） ------------------------------

def arc_path(radius, a0, a1, segs=4):
    """圆弧（原点为心），按立方贝塞尔逼近；角度制，y 轴向下。"""
    step = (a1 - a0) / segs
    pts, ins, outs = [], [], []
    k = (4.0 / 3.0) * math.tan(math.radians(abs(step) / 4.0)) * radius
    sign = 1.0 if step >= 0 else -1.0
    for i in range(segs + 1):
        a = math.radians(a0 + step * i)
        x, y = radius * math.cos(a), radius * math.sin(a)
        pts.append((x, y))
        # 切线方向（沿扫掠方向）
        tx, ty = -math.sin(a) * sign, math.cos(a) * sign
        ins.append((-tx * k, -ty * k))
        outs.append((tx * k, ty * k))
    f = lambda v: [[round(x, 1), round(y, 1)] for x, y in v]
    sh = {"ty": "sh", "ks": {"a": 0, "k": {
        "i": f(ins), "o": f(outs), "v": f(pts), "c": False}}}
    return sh


def fx_wave():
    trim = {"ty": "tm", "s": anim([0, 26], [0, 55]),
            "e": anim([0, 18], [2, 100]), "o": static(0), "m": 1}
    arc = group([
        arc_path(170, 205, -25),
        stroke((0.55, 0.82, 1.0), 26),
        trim,
    ])
    layer = shape_layer(
        "arc", [arc],
        transform(
            p=static([256, 256], 2),
            o=anim([0, 24, 39], [100, 100, 0]),
            s=anim([0, 39], [[92, 92], [106, 106]], 2),
            r=anim([0, 39], [-8, 10]),
        ),
        ip=0, op=40, ind=1)
    return comp(512, 512, 0, 40, [layer], "fx_wave")


# ---- fx_connected：花瓣飘落（全屏氛围类） ----------------------------------

PETALS = [
    # (x, drift, size, delay, color)
    (140, 120, 0.9, 0, (1.0, 0.55, 0.62)),
    (300, -90, 0.6, 10, (0.78, 0.62, 1.0)),
    (455, 140, 1.0, 20, (1.0, 0.68, 0.75)),
    (620, -130, 0.7, 6, (0.85, 0.72, 1.0)),
    (760, 80, 0.85, 30, (1.0, 0.5, 0.6)),
    (900, -110, 0.65, 16, (0.9, 0.6, 1.0)),
    (1010, 60, 0.75, 38, (1.0, 0.62, 0.7)),
]


def petal_shape(scale, color):
    # 花瓣 = 椭圆压扁，组内缩放控制大小（画布 1080x1920）
    ellipse = {"ty": "el", "p": static([0, 0], 2),
               "s": static([52 * scale, 84 * scale], 2)}
    return group([ellipse, fill(color, 90)])


def fx_connected():
    dur = 96
    layers = []
    for ind, (x, drift, size, delay, color) in enumerate(PETALS, start=1):
        end = delay + dur
        layers.append(shape_layer(
            "petal-%d" % ind, [petal_shape(size, color)],
            transform(
                p=anim([delay, delay + dur], [[x, -140], [x + drift, 2060]], 2),
                o=anim([delay, delay + 8, end - 16, end], [0, 95, 95, 0]),
                r=anim([delay, end], [0, 300 if drift > 0 else -300]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=len(PETALS) - ind + 1))
    return comp(1080, 1920, 0, 134, layers, "fx_connected")


# ---- fx_swipe：流光横扫（全屏锚点，事件响应类） -----------------------------
# 对应用户「手指滑动」cue（CameraSwipeCue）。中性流光（两端对称淡出、中间亮起）：
# gesture 词表载荷没有方向字段（协议不碰），素材不指方向——见 CameraSwipeCue 注释。

def streak_path(x0, x1):
    """水平线段，居中于原点（图层 p 再放到画布位置，与 fx_wave 同口径）。
    i/o 切线组必须与 v 顶点数一致（Lottie 要求），直线全零切线。"""
    return path_shape([(x0, 0), (x1, 0)], [(0.0, 0.0), (0.0, 0.0)],
                      [(0.0, 0.0), (0.0, 0.0)], closed=False)


def fx_swipe():
    dur = 30
    layers = []
    # 三条圆头条带：主条最长、最快；上下两条短、延迟——制造速度感。
    for ind, (y, width, delay, x0, x1) in enumerate(
        [(256, 30, 0, -172, 172), (214, 16, 3, -126, 124), (292, 16, 5, -106, 94)],
        start=1,
    ):
        ip = delay
        op = dur + 4
        trim = {"ty": "tm",
                "s": anim([ip, ip + 12, op], [0, 0, 100]),
                "e": anim([ip, ip + 12, ip + 20, op], [2, 100, 100, 0]),
                "o": static(0), "m": 1}
        band = group([
            streak_path(x0, x1),
            stroke((0.55, 0.82, 1.0), width),
            trim,
        ])
        layers.append(shape_layer(
            "streak-%d" % ind, [band],
            transform(
                p=static([256, y], 2),
                o=anim([ip, ip + 4, op - 6, op], [0, 95, 95, 0]),
                s=static([100, 100], 2),
            ),
            ip=ip, op=op, ind=ind))
    return comp(512, 512, 0, dur + 4, layers, "fx_swipe")


# ---- 通用构件（扩词表新增） ------------------------------------------------
# 全部走同一套口径：512×512 给锚点类（HEAD/BODY/HAND 在渲染层是正方形画位），
# 1080×1920 给全屏类；形状只用 el/sh + fl/st，不用位图、matte、表达式。

def poly_path(pts, closed=True):
    """直边多边形（切线全零，Lottie 要求 i/o 与 v 同数）。"""
    f = lambda v: [[round(x, 1), round(y, 1)] for x, y in pts]
    zero = [(0.0, 0.0)] * len(pts)
    return path_shape(pts, zero, zero, closed=closed)


def star_path(outer, inner, points=5, rot_deg=-90):
    """尖角星（外/内半径交替），直边。-90 让一个角朝上。"""
    pts = []
    for i in range(points * 2):
        r = outer if i % 2 == 0 else inner
        a = math.radians(rot_deg + i * 180.0 / points)
        pts.append((r * math.cos(a), r * math.sin(a)))
    return poly_path(pts)


def ellipse_shape(rx, ry, color, opacity=100, stroke_w=None):
    """椭圆（rx/ry 是半径，Lottie 的 el.s 是全宽高）。"""
    el = {"ty": "el", "p": static([0, 0], 2), "s": static([2 * rx, 2 * ry], 2)}
    deco = stroke(color, stroke_w, opacity) if stroke_w else fill(color, opacity)
    return group([el, deco])


def line_path(x0, y0, x1, y1):
    return poly_path([(x0, y0), (x1, y1)], closed=False)


# ---- fx_cat_ears：猫耳弹出（HEAD，事件响应） --------------------------------
# 耳朵长在头顶画位上沿，弹入带一点回弹，之后轻微摆动——「戴上」的反馈，不是常驻。

def ear_shape(scale=1.0):
    pts = [(-58, 62), (0, -74), (58, 62)]
    f = lambda v: [[round(x * scale, 1), round(y * scale, 1)] for x, y in v]
    zero = [[0.0, 0.0]] * 3
    return group([path_shape(f(pts), zero, zero), fill((0.24, 0.22, 0.30), 96)])


def fx_cat_ears():
    dur = 46
    layers = []
    for ind, (x, tilt) in enumerate([(172, -8), (340, 8)], start=1):
        layers.append(shape_layer(
            "ear-%d" % ind, [ear_shape()],
            transform(
                p=static([x, 168], 2),
                o=anim([0, 6, dur - 10, dur], [0, 100, 100, 0]),
                s=anim([0, 10, 16, 22, dur], [[10, 10], [118, 118], [92, 92], [104, 104], [100, 100]], 2),
                r=anim([0, 10, 22, 34, dur], [tilt * 2.2, tilt, -tilt * 0.6, tilt * 0.3, 0]),
            ),
            ip=0, op=dur, ind=ind))
    return comp(512, 512, 0, dur, layers, "fx_cat_ears")


# ---- fx_star_eyes：星星眼（HEAD，事件响应） --------------------------------
# 两只星在眼部画位上转 + 呼吸；被夸/被逗到时的即时反馈。

def fx_star_eyes():
    dur = 48
    layers = []
    for ind, (x, phase) in enumerate([(196, 0), (316, 6)], start=1):
        layers.append(shape_layer(
            "star-%d" % ind, [group([star_path(56, 23), fill((1.0, 0.85, 0.35))])],
            transform(
                p=static([x, 262], 2),
                o=anim([phase, phase + 6, dur - 8, dur], [0, 100, 100, 0]),
                s=anim([phase, phase + 8, phase + 20, phase + 32, dur],
                       [[10, 10], [120, 120], [96, 96], [112, 112], [100, 100]], 2),
                r=anim([phase, dur], [0, 150]),
            ),
            ip=phase, op=dur, ind=ind))
    return comp(512, 512, 0, dur, layers, "fx_star_eyes")


# ---- fx_blush：脸红（HEAD，事件响应） --------------------------------------
# 两团腮红淡入、微微扩散再退——调戏/害羞的反馈，particles 关也要有。

def fx_blush():
    dur = 54
    layers = []
    for ind, x in enumerate([(158, ), (354,)], start=1):
        cx = x[0]
        layers.append(shape_layer(
            "blush-%d" % ind,
            [group([
                {"ty": "el", "p": static([0, 0], 2), "s": static([176, 92], 2)},
                fill((1.0, 0.42, 0.48), 62),
            ])],
            transform(
                p=static([cx, 316], 2),
                o=anim([0, 12, 34, dur], [0, 78, 72, 0]),
                s=anim([0, 12, dur], [[70, 70], [108, 108], [100, 100]], 2),
            ),
            ip=0, op=dur, ind=ind))
    return comp(512, 512, 0, dur, layers, "fx_blush")


# ---- fx_bubbles：气泡上浮（BODY，事件响应） --------------------------------

BUBBLES = [
    # (x, drift, r, delay)
    (150, 34, 30, 0), (238, -28, 18, 7), (318, 40, 24, 14),
    (392, -36, 14, 4), (196, 26, 12, 20), (352, -20, 34, 24),
]


def fx_bubbles():
    span = 62
    layers = []
    for ind, (x, drift, r, delay) in enumerate(BUBBLES, start=1):
        end = delay + span
        layers.append(shape_layer(
            "bubble-%d" % ind,
            [ellipse_shape(r, r, (0.62, 0.86, 1.0), opacity=85, stroke_w=5)],
            transform(
                p=anim([delay, delay + span // 2, end], [[x, 470], [x + drift, 260], [x - drift, 30]], 2),
                o=anim([delay, delay + 8, end - 12, end], [0, 88, 80, 0]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(512, 512, 0, 86, layers, "fx_bubbles")


# ---- fx_halo：光环（BODY，事件响应） ---------------------------------------
# 平躺的椭圆环 + 一颗绕环走的光点（旋转整层 → 点绕椭圆公转）。
# 「光环」是对「做了好事」的一次性嘉奖，不常驻。

def fx_halo():
    dur = 58
    ring = shape_layer(
        "ring",
        [ellipse_shape(158, 46, (1.0, 0.86, 0.42), opacity=92, stroke_w=12)],
        transform(
            p=static([256, 132], 2),
            o=anim([0, 8, dur - 10, dur], [0, 95, 92, 0]),
            s=anim([0, 10, dur], [[60, 60], [106, 106], [100, 100]], 2),
        ),
        ip=0, op=dur, ind=2)
    orbit = shape_layer(
        "orbit",
        [group([
            {"ty": "el", "p": static([158, 0], 2), "s": static([26, 26], 2)},
            fill((1.0, 0.95, 0.70)),
        ])],
        transform(
            p=static([256, 132], 2),
            o=anim([0, 8, dur - 10, dur], [0, 90, 88, 0]),
            r=anim([0, dur], [-20, 340]),
            s=static([100, 100], 2),
        ),
        ip=0, op=dur, ind=1)
    return comp(512, 512, 0, dur, [ring, orbit], "fx_halo")


# ---- fx_sparkle：指尖闪光（HAND，事件响应） --------------------------------

SPARKLES = [
    # (x, y, size, delay)
    (148, 214, 1.0, 0), (330, 176, 0.7, 6), (392, 300, 0.9, 12),
    (214, 344, 0.6, 18), (268, 236, 0.45, 24),
]


def sparkle_shape(scale=1.0):
    """四角星（十字拉长），直边。"""
    r_out, r_in = 66.0 * scale, 15.0 * scale
    pts = []
    for i in range(8):
        r = r_out if i % 2 == 0 else r_in
        a = math.radians(-90 + i * 45)
        pts.append((r * math.cos(a), r * math.sin(a)))
    return group([poly_path(pts), fill((1.0, 0.92, 0.55))])


def fx_sparkle():
    span = 30
    layers = []
    for ind, (x, y, size, delay) in enumerate(SPARKLES, start=1):
        end = delay + span
        layers.append(shape_layer(
            "sparkle-%d" % ind, [sparkle_shape(size)],
            transform(
                p=static([x, y], 2),
                o=anim([delay, delay + 6, end - 8, end], [0, 100, 95, 0]),
                s=anim([delay, delay + 10, delay + 20, end],
                       [[10, 10], [112, 112], [92, 92], [118, 118]], 2),
                r=anim([delay, end], [0, 90]),
            ),
            ip=delay, op=end, ind=ind))
    return comp(512, 512, 0, 56, layers, "fx_sparkle")


# ---- fx_fireworks：烟花（FULL，事件响应） ----------------------------------
# 两朵：每朵 N 条射线从中心向外炸开（整层缩放 → 射线长度与头一起长），
# 末尾整体淡出。事件反馈（庆祝），particles 关仍播。

def firework_burst(layers, cx, cy, delay, base_hue, rays=9, reach=250):
    for i in range(rays):
        angle = 360.0 * i / rays
        layers.append(shape_layer(
            "fw-%d-%d" % (cx, i),
            [group([line_path(0, -reach * 0.32, 0, -reach),
                    stroke(base_hue, 16, 92)]),
             group([{"ty": "el", "p": static([0, -reach], 2), "s": static([26, 26], 2)},
                    fill(base_hue, 90)])],
            transform(
                p=static([cx, cy], 2),
                o=anim([delay, delay + 4, delay + 26, delay + 34], [0, 100, 92, 0]),
                s=anim([delay, delay + 6, delay + 30, delay + 34],
                       [[8, 8], [72, 72], [120, 120], [128, 128]], 2),
                r=static(angle),
            ),
            ip=delay, op=delay + 34, ind=len(layers) + 1))
    # 中心闪团
    layers.append(shape_layer(
        "fw-flash-%d" % cx,
        [ellipse_shape(56, 56, (1.0, 0.98, 0.86), opacity=90)],
        transform(
            p=static([cx, cy], 2),
            o=anim([delay, delay + 3, delay + 12, delay + 20], [0, 95, 40, 0]),
            s=anim([delay, delay + 4, delay + 20], [[30, 30], [130, 130], [170, 170]], 2),
        ),
        ip=delay, op=delay + 20, ind=len(layers) + 1))


def fx_fireworks():
    layers = []
    firework_burst(layers, 330, 520, 0, (1.0, 0.45, 0.55))
    firework_burst(layers, 760, 760, 12, (0.55, 0.82, 1.0), rays=8, reach=210)
    return comp(1080, 1920, 0, 48, layers, "fx_fireworks")


# ---- fx_coins：金币雨（FULL，事件响应） ------------------------------------
# 金币下落 + 翻面（x 缩放正负交替模拟旋转）。打赏/达成的一次性事件。

COINS = [
    # (x, r, delay, sway)
    (130, 44, 0, 40), (300, 32, 6, -30), (470, 50, 12, 55),
    (640, 36, 3, -45), (810, 42, 18, 35), (950, 30, 9, -25),
    (210, 38, 24, 30), (560, 28, 30, -38), (720, 46, 21, 44),
]


def coin_shape(r):
    return group([
        ellipse_shape(r, r, (0.98, 0.76, 0.24)),
        {"ty": "st", "c": static([0.85, 0.60, 0.12, 1]), "o": static(100),
         "w": static(max(4.0, r * 0.18)), "lc": 2, "lj": 2, "ml": 4},
    ])


def fx_coins():
    span = 90
    layers = []
    for ind, (x, r, delay, sway) in enumerate(COINS, start=1):
        end = delay + span
        mid = delay + span // 2
        layers.append(shape_layer(
            "coin-%d" % ind, [coin_shape(r)],
            transform(
                p=anim([delay, mid, end], [[x, -110], [x + sway, 900], [x - sway, 2030]], 2),
                o=anim([delay, delay + 6, end - 14, end], [0, 100, 100, 0]),
                s=anim([delay, delay + 12, delay + 24, delay + 36, delay + 48, end],
                       [[100, 100], [35, 100], [100, 100], [35, 100], [100, 100], [80, 100]], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, 120, layers, "fx_coins")


# ---- fx_heart_rain：爱心雨（FULL，氛围） -----------------------------------
# 与 fx_connected 同一结构（飘落 + 旋转 + 首尾淡入淡出），形状换成心。

HEART_RAIN = [
    (120, 90, 0.42, 0, (1.0, 0.45, 0.55)),
    (275, -70, 0.30, 12, (1.0, 0.62, 0.70)),
    (430, 110, 0.50, 24, (1.0, 0.36, 0.50)),
    (600, -100, 0.34, 6, (1.0, 0.55, 0.66)),
    (745, 80, 0.44, 18, (1.0, 0.42, 0.52)),
    (890, -85, 0.28, 30, (1.0, 0.66, 0.74)),
    (1010, 60, 0.38, 10, (1.0, 0.48, 0.58)),
]


def fx_heart_rain():
    dur = 104
    layers = []
    for ind, (x, drift, size, delay, color) in enumerate(HEART_RAIN, start=1):
        end = delay + dur
        layers.append(shape_layer(
            "heart-%d" % ind, [group([heart_path(size), fill(color, 88)])],
            transform(
                p=anim([delay, delay + dur // 2, end], [[x, -160], [x + drift, 900], [x - drift, 2080]], 2),
                o=anim([delay, delay + 10, end - 18, end], [0, 92, 92, 0]),
                r=anim([delay, end], [0, 26 if drift > 0 else -26]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=len(HEART_RAIN) - ind + 1))
    return comp(1080, 1920, 0, 134, layers, "fx_heart_rain")


# ---- fx_snow：雪花飘落（FULL，氛围） ---------------------------------------

SNOW = [
    # (x, sway, r, delay)
    (90, 60, 9, 0), (210, -50, 6, 14), (330, 70, 11, 28),
    (450, -40, 7, 6), (560, 55, 9, 20), (680, -65, 6, 34),
    (790, 45, 10, 10), (900, -55, 7, 24), (1000, 50, 8, 40),
    (160, -35, 5, 46), (620, 40, 12, 48), (860, -30, 5, 18),
]


def snowflake_shape(r):
    """米字雪花（6 条过心短线）——比圆点更像雪，仍只用 st。"""
    items = []
    for i in range(3):
        a = math.radians(60 * i)
        dx, dy = r * math.cos(a), r * math.sin(a)
        items.append(group([line_path(-dx, -dy, dx, dy), stroke((0.92, 0.97, 1.0), 3, 92)]))
    items.append(group([ellipse_shape(r * 0.34, r * 0.34, (1.0, 1.0, 1.0), 85)]))
    return items


def fx_snow():
    dur = 128
    layers = []
    for ind, (x, sway, r, delay) in enumerate(SNOW, start=1):
        end = delay + dur
        mid = delay + dur // 2
        layers.append(shape_layer(
            "snow-%d" % ind, snowflake_shape(r),
            transform(
                p=anim([delay, delay + dur // 4, mid, delay + 3 * dur // 4, end],
                       [[x, -120], [x + sway, 400], [x - sway, 940], [x + sway, 1500], [x - sway, 2040]], 2),
                o=anim([delay, delay + 12, end - 20, end], [0, 90, 90, 0]),
                r=anim([delay, end], [0, 180 if sway > 0 else -180]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=len(SNOW) - ind + 1))
    return comp(1080, 1920, 0, 176, layers, "fx_snow")


# ---- fx_rain：雨滴（FULL，氛围） -------------------------------------------
# 细长圆头条带快速下坠（复用 fx_wave 的 st 口径），加两层更淡的远景雨。

RAIN = [
    # (x, len, delay, w, opacity)
    (80, 190, 0, 6, 60), (190, 150, 9, 5, 50), (300, 210, 18, 7, 66),
    (410, 140, 5, 4, 46), (520, 180, 13, 6, 58), (640, 160, 22, 5, 50),
    (750, 200, 3, 7, 64), (860, 150, 16, 4, 48), (970, 185, 25, 6, 56),
    (1040, 130, 8, 4, 44), (240, 120, 30, 3, 38), (690, 110, 34, 3, 36),
]


def fx_rain():
    dur = 46
    layers = []
    for ind, (x, length, delay, w, op) in enumerate(RAIN, start=1):
        end = delay + dur
        layers.append(shape_layer(
            "rain-%d" % ind,
            [group([line_path(0, -length / 2, 0, length / 2), stroke((0.66, 0.80, 0.95), w, op)])],
            transform(
                p=anim([delay, end], [[x, -220], [x + 26, 2120]], 2),
                o=anim([delay, delay + 6, end - 8, end], [0, 100, 100, 0]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, 80, layers, "fx_rain")


# ---- fx_spotlight：追光（FULL，氛围） --------------------------------------
# 两束从画面上角扫下的光锥（低透明度填充 + 缓慢摆动）+ 底部一块亮区。
# 全屏构图，不跟人物，放大态照播（FxRenderPolicy 里 FULL 类不受放大影响）。

def cone_shape(half_width, height):
    return poly_path([(0, 0), (-half_width, height), (half_width, height)])


def fx_spotlight():
    dur = 150
    layers = [
        shape_layer(
            "cone-left",
            [group([cone_shape(300, 1500), fill((0.78, 0.86, 1.0), 13)])],
            transform(
                p=static([250, -60], 2),
                o=anim([0, 24, dur - 24, dur], [0, 90, 88, 0]),
                r=anim([0, dur // 2, dur], [-16, 10, -16]),
                s=static([100, 100], 2),
            ),
            ip=0, op=dur, ind=3),
        shape_layer(
            "cone-right",
            [group([cone_shape(340, 1560), fill((1.0, 0.90, 0.72), 12)])],
            transform(
                p=static([830, -40], 2),
                o=anim([0, 24, dur - 24, dur], [0, 85, 84, 0]),
                r=anim([0, dur // 2, dur], [14, -8, 14]),
                s=static([100, 100], 2),
            ),
            ip=0, op=dur, ind=2),
        shape_layer(
            "pool",
            [ellipse_shape(300, 130, (0.92, 0.95, 1.0), opacity=16)],
            transform(
                p=static([540, 1560], 2),
                o=anim([0, 30, dur - 30, dur], [0, 90, 90, 0]),
                s=anim([0, dur // 2, dur], [[80, 80], [108, 108], [80, 80]], 2),
            ),
            ip=0, op=dur, ind=1),
    ]
    return comp(1080, 1920, 0, dur, layers, "fx_spotlight")


# ---- 2026-11-30 第二批（用户实机投诉「特效不够多」）-------------------------
# 点名：闪电 / 打雷 / 刮风 / 阳光 / 送花；另加调研筛过的三条：彩虹 / 流星坠落 / 萤火虫。
# 用户同一轮的抱怨是「太淡」——这批的不透明度、线宽、覆盖面都比第一批抬一档：
# 闪电带全屏白闪 + 枝状放电，送花有抛洒弧线和落点，氛围类铺满 1080×1920。

def group_tr(items, pos=(0, 0), rotate=0, scale=100, opacity=100):
    """带自身变换的组（花瓣要「先自转再摆到径向位置」，通用 group() 的 tr 写死 0 度）。"""
    return {"ty": "gr", "it": items + [
        {"ty": "tr", "p": static([pos[0], pos[1]], 2), "a": static([0, 0], 2),
         "s": static([scale, scale], 2), "r": static(rotate), "o": static(opacity)}]}


def ellipse_items(rx, ry, color, opacity=100):
    return [{"ty": "el", "p": static([0, 0], 2), "s": static([2 * rx, 2 * ry], 2)},
            fill(color, opacity)]


def gust_path(width, sag):
    """浅弧风条（居中于原点，4 顶点）。切线取相邻弦（Catmull-Rom 口径），弯度由 sag 控。"""
    w, s = float(width), float(sag)
    pts = [(-w / 2, 0), (-w / 6, -s * 0.55), (w / 6, -s * 0.4), (w / 2, 0)]
    ts = [(w / 3, -s * 0.55), (w / 3, -s * 0.275), (w / 3, s * 0.275), (w / 3, s * 0.4)]
    f = lambda v: [[round(x, 1), round(y, 1)] for x, y in v]
    outs = f([(tx * 0.42, ty * 0.42) for tx, ty in ts])
    ins = f([(-tx * 0.42, -ty * 0.42) for tx, ty in ts])
    return {"ty": "sh", "ks": {"a": 0, "k": {
        "i": ins, "o": outs, "v": f(pts), "c": False}}}


def bolt_path(scale=1.0):
    """枝状放电折线（居中于原点，开口路径，用 st 画）。"""
    pts = [(46, -790), (-96, -300), (34, -300), (-72, 150), (40, 150), (-44, 640)]
    f = lambda v: [[round(x * scale, 1), round(y * scale, 1)] for x, y in v]
    zero = [[0.0, 0.0]] * len(pts)
    return path_shape(f(pts), zero, zero, closed=False)


# ---- fx_lightning：闪电（FULL，事件响应）----------------------------------
# 一次天象：全屏白闪 + 一条主放电（粗亮芯 + 宽光晕）+ 两条延迟的侧支。
# 「淡」是第一批评测里被点名的毛病，所以白闪开到 100、亮芯 28px、光晕 64px。

def fx_lightning():
    dur = 46
    layers = [
        shape_layer(
            "flash",
            [group([poly_path([(-540, -960), (540, -960), (540, 960), (-540, 960)]),
                    fill((1.0, 1.0, 1.0), 100)])],
            transform(
                p=static([540, 960], 2),
                o=anim([0, 2, 4, 12], [0, 100, 72, 0]),
                s=anim([0, 4, 12], [[92, 92], [104, 104], [110, 110]], 2),
            ),
            ip=0, op=dur, ind=5),
    ]

    def strike_trim(delay):
        return {"ty": "tm", "s": static(0),
                "e": anim([delay, delay + 4, delay + 8], [0, 100, 100]),
                "o": static(0), "m": 1}

    # 主放电 + 两条侧支（延迟 5 / 9 帧，画位左右错开，读起来是「枝状」而不是一条线）。
    # trim 必须放进 group（与 fx_wave/fx_swipe 同一口径）。
    for ind, (cx, cy, scale, delay) in enumerate(
        [(500, 880, 1.0, 1), (790, 760, 0.56, 6), (268, 1010, 0.44, 10)], start=1,
    ):
        end = delay + 22
        layers.append(shape_layer(
            "bolt-%d" % ind,
            [group([bolt_path(scale), stroke((1.0, 0.93, 0.62), 64, 38), strike_trim(delay)]),
             group([bolt_path(scale), stroke((1.0, 0.99, 0.90), 28 * scale, 100),
                    strike_trim(delay)])],
            transform(
                p=static([cx, cy], 2),
                o=anim([delay, delay + 3, end - 8, end], [0, 100, 92, 0]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=5 - ind))
    # 地面反光：白闪之后的余辉，强化「整个房间被照亮」。
    layers.append(shape_layer(
        "afterglow",
        [ellipse_shape(560, 150, (0.86, 0.92, 1.0), opacity=26)],
        transform(
            p=static([540, 1780], 2),
            o=anim([3, 8, 30, 44], [0, 30, 12, 0]),
            s=anim([3, 30], [[80, 80], [112, 112]], 2),
        ),
        ip=0, op=dur, ind=1))
    return comp(1080, 1920, 0, dur, layers, "fx_lightning")


# ---- fx_thunder：打雷雷雨（FULL，氛围）------------------------------------
# 与闪电分工：闪电是「事件」，这里是「场景」——压顶的乌云 + 云内闷闪 + 斜雨。
# 首尾淡入淡出，可循环。

THUNDER_RAIN = [
    (150, 170, 6, 0), (320, 140, 5, 10), (500, 190, 7, 20),
    (680, 150, 5, 6), (860, 175, 6, 16), (1010, 135, 5, 26),
    (240, 120, 4, 32), (590, 110, 4, 38),
]


def fx_thunder():
    dur = 150
    layers = []
    # 云层：三团叠在一起压住画面上沿（低饱和灰蓝，铺得宽才有「压顶」感）。
    for ind, (cx, cy, rx, ry, op) in enumerate(
        [(330, 250, 420, 190, 74), (720, 200, 460, 210, 80), (1010, 300, 380, 170, 66)],
        start=12,
    ):
        layers.append(shape_layer(
            "cloud-%d" % ind, [ellipse_shape(rx, ry, (0.30, 0.35, 0.46), opacity=op)],
            transform(
                p=anim([0, dur // 2, dur], [[cx, cy], [cx + 46, cy - 12], [cx, cy]], 2),
                o=anim([0, 16, dur - 16, dur], [0, 100, 100, 0]),
                s=static([100, 100], 2),
            ),
            ip=0, op=dur, ind=ind))
    # 云内闷闪：两次（间隔不同），只照亮云后一条带，不是全屏白闪。
    for ind, delay in enumerate([26, 88], start=10):
        layers.append(shape_layer(
            "mflash-%d" % ind,
            [ellipse_shape(430, 130, (0.94, 0.96, 1.0), opacity=52)],
            transform(
                p=static([540, 330], 2),
                o=anim([delay, delay + 4, delay + 10, delay + 20], [0, 55, 24, 0]),
                s=anim([delay, delay + 20], [[86, 86], [118, 118]], 2),
            ),
            ip=0, op=dur, ind=ind))
    # 斜雨（比 fx_rain 更密更实：这是雷雨不是毛毛雨）。
    for ind, (x, length, w, delay) in enumerate(THUNDER_RAIN, start=1):
        end = delay + 52
        layers.append(shape_layer(
            "rain-%d" % ind,
            [group([line_path(0, -length / 2, 0, length / 2), stroke((0.70, 0.83, 0.97), w, 74)])],
            transform(
                p=anim([delay, end], [[x + 40, 430], [x - 40, 2120]], 2),
                o=anim([delay, delay + 6, end - 10, end], [0, 100, 100, 0]),
                r=static(12),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, dur, layers, "fx_thunder")


# ---- fx_wind：刮风（FULL，氛围）-------------------------------------------
# 五条长短不一的浅弧风条横扫 + 三片打转的叶子。风条用 trim 从中间显形再收掉，
# 整层横移——「一阵一阵」而不是匀速雨丝。

WIND_GUSTS = [
    # (y, width, sag, w, delay, span)
    (430, 700, 130, 16, 0, 46), (760, 540, 90, 12, 14, 40),
    (1120, 800, 150, 18, 28, 50), (1420, 460, 70, 10, 8, 36),
    (250, 380, 60, 9, 40, 34),
]

WIND_LEAVES = [
    (300, 640, 0.9, 6), (760, 1010, 0.7, 24), (520, 1480, 1.0, 38),
]


def leaf_shape(scale=1.0):
    return group(ellipse_items(30 * scale, 13 * scale, (0.55, 0.78, 0.46), 92))


def fx_wind():
    dur = 108
    layers = []
    for ind, (y, width, sag, w, delay, span) in enumerate(WIND_GUSTS, start=1):
        end = delay + span
        trim = {"ty": "tm",
                "s": anim([delay, delay + span // 2, end], [0, 0, 100]),
                "e": anim([delay, delay + span // 2, delay + span // 2 + 6, end],
                          [3, 100, 100, 0]),
                "o": static(0), "m": 1}
        layers.append(shape_layer(
            "gust-%d" % ind,
            [group([gust_path(width, sag), stroke((0.86, 0.94, 1.0), w, 80), trim])],
            transform(
                p=anim([delay, end], [[-width * 0.35, y], [1080 + width * 0.35, y - 60]], 2),
                o=anim([delay, delay + 8, end - 8, end], [0, 100, 96, 0]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=len(WIND_GUSTS) + 4 - ind))
    for ind, (x, y, scale, delay) in enumerate(WIND_LEAVES, start=1):
        end = delay + 56
        layers.append(shape_layer(
            "leaf-%d" % ind, [leaf_shape(scale)],
            transform(
                p=anim([delay, delay + 18, delay + 38, end],
                       [[x - 260, y + 60], [x + 120, y - 90], [x + 330, y + 40], [x + 640, y - 30]], 2),
                o=anim([delay, delay + 8, end - 12, end], [0, 95, 92, 0]),
                r=anim([delay, end], [0, 420]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, dur, layers, "fx_wind")


# ---- fx_sunlight：阳光（FULL，氛围）---------------------------------------
# 三束暖光从右上角扫下（低透但比追光宽一倍）+ 日晕圆盘 + 缓慢起落的暖光呼吸。
# 首尾同态（摆动回原位），可循环。

def fx_sunlight():
    dur = 180
    layers = [
        shape_layer(
            "disc",
            # ellipse_items 自己返回 item 列表 → 直接喂 group，不要再套一层 []：
            # 套了会让 it[0] 变成数组，Lottie parser 拒（真机 2026-11-30：
            # Expected BEGIN_OBJECT but was BEGIN_ARRAY at $.layers[0].shapes[0].it[0]）。
            [group(ellipse_items(240, 240, (1.0, 0.88, 0.55), 34)),
             group(ellipse_items(150, 150, (1.0, 0.95, 0.72), 46))],
            transform(
                p=static([880, 190], 2),
                o=anim([0, 26, dur - 26, dur], [0, 100, 100, 0]),
                s=anim([0, dur // 2, dur], [[88, 88], [108, 108], [88, 88]], 2),
            ),
            ip=0, op=dur, ind=1),
    ]
    for ind, (cx, cy, half, height, hue, op, sway) in enumerate(
        [(900, -40, 300, 1600, (1.0, 0.86, 0.52), 20, -18),
         (760, -60, 210, 1520, (1.0, 0.92, 0.64), 17, -30),
         (1010, -20, 380, 1640, (1.0, 0.80, 0.46), 14, -6)],
        start=2,
    ):
        layers.append(shape_layer(
            "shaft-%d" % ind,
            [group([cone_shape(half, height), fill(hue, op)])],
            transform(
                p=static([cx, cy], 2),
                o=anim([0, 26, dur - 26, dur], [0, 100, 100, 0]),
                r=anim([0, dur // 2, dur], [sway, sway + 12, sway]),
                s=static([100, 100], 2),
            ),
            ip=0, op=dur, ind=7 + ind))
    # 浮尘亮点：把「光柱里有东西」画出来，阳光才不像一块色块。
    for ind, (x, y, r, delay) in enumerate(
        [(640, 520, 7, 0), (830, 900, 5, 30), (700, 1240, 6, 60), (930, 700, 4, 100)],
        start=2,
    ):
        end = delay + 74
        layers.append(shape_layer(
            "mote-%d" % ind,
            [ellipse_shape(r, r, (1.0, 0.96, 0.76), opacity=70)],
            transform(
                p=anim([delay, delay + 37, end], [[x, y], [x - 26, y + 150], [x - 48, y + 300]], 2),
                o=anim([delay, delay + 12, end - 16, end], [0, 85, 70, 0]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, dur, layers, "fx_sunlight")


# ---- fx_give_flowers：送花（FULL，事件响应）-------------------------------
# 用户点名的「送花」要有落点：花瓣从人物身前抛起（三段弧线 = 抛物线 + 落地），
# 底部三朵花同时顶起来。事件反馈，particles 关仍播。

PETAL_THROW = [
    # (x0 偏移, 顶点横向, 升起高度, 落点偏移, 尺寸, delay, 色)
    (-40, -190, 640, -300, 0.9, 0, (1.0, 0.52, 0.60)),
    (30, 160, 720, 280, 1.0, 3, (1.0, 0.70, 0.76)),
    (-10, -90, 860, -140, 0.7, 7, (0.84, 0.62, 1.0)),
    (20, 300, 560, 430, 0.8, 11, (1.0, 0.62, 0.42)),
    (-30, -320, 700, -450, 0.75, 15, (1.0, 0.44, 0.52)),
    (0, 70, 900, 90, 0.6, 19, (0.95, 0.85, 1.0)),
    (40, 230, 640, 360, 0.85, 23, (1.0, 0.56, 0.66)),
    (-20, -250, 780, -360, 0.65, 27, (1.0, 0.78, 0.82)),
    (10, 130, 820, 200, 0.7, 31, (0.9, 0.55, 1.0)),
    (-35, -140, 600, -220, 0.55, 35, (1.0, 0.66, 0.56)),
]


def petal_tossed(scale, color):
    return group(ellipse_items(26 * scale, 44 * scale, color, 92))


def flower_shape(scale, petal_color, core=(1.0, 0.86, 0.36)):
    """六瓣花（每瓣先自转到径向再摆到半径处）+ 花芯 + 一小段茎。"""
    items = []
    r = 58.0 * scale
    for i in range(6):
        a = 90.0 + i * 60.0
        rad = math.radians(a)
        ox, oy = r * math.cos(rad), -r * math.sin(rad)
        items.append(group_tr(
            ellipse_items(30 * scale, 44 * scale, petal_color, 94),
            pos=(round(ox, 1), round(oy, 1)), rotate=int(a + 90)))
    items.append(group(ellipse_items(30 * scale, 30 * scale, core, 96)))
    items.append(group([line_path(0, 40 * scale, 0, 150 * scale),
                        stroke((0.42, 0.68, 0.40), 12 * scale, 88)]))
    return items


GIVE_FLOWERS_HEADS = [
    # (x, 顶起高度, 尺寸, delay, 色)
    (300, 1560, 0.85, 0, (1.0, 0.48, 0.56)),
    (540, 1470, 1.05, 6, (1.0, 0.72, 0.78)),
    (780, 1540, 0.9, 12, (0.86, 0.64, 1.0)),
]


def fx_give_flowers():
    dur = 112
    layers = []
    ox, oy = 540, 1520
    for ind, (dx, apex_dx, rise, land_dx, scale, delay, color) in enumerate(PETAL_THROW, start=1):
        end = delay + 74
        layers.append(shape_layer(
            "petal-%d" % ind, [petal_tossed(scale, color)],
            transform(
                p=anim([delay, delay + 22, delay + 48, end],
                       [[ox + dx, oy], [ox + apex_dx, oy - rise],
                        [ox + land_dx * 0.7, oy - rise * 0.35], [ox + land_dx, oy + 330]], 2),
                o=anim([delay, delay + 6, end - 14, end], [0, 96, 92, 0]),
                r=anim([delay, end], [0, 300 if apex_dx > 0 else -300]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=len(PETAL_THROW) + 4 - ind))
    # 底部三朵花顶起来（落地的那批花瓣周围长出来 = 「送花」的落点）。
    for ind, (x, top_y, scale, delay, color) in enumerate(GIVE_FLOWERS_HEADS, start=1):
        end = dur
        layers.append(shape_layer(
            "flower-%d" % ind, flower_shape(scale, color),
            transform(
                p=anim([delay, delay + 16, delay + 26, end],
                       [[x, 2060], [x, top_y], [x, top_y - 18], [x, top_y - 34]], 2),
                o=anim([delay, delay + 8, end - 16, end], [0, 100, 96, 0]),
                r=anim([delay, delay + 26, end], [-6, 4, 0]),
                s=anim([delay, delay + 14, delay + 24], [[60, 60], [106, 106], [100, 100]], 2),
            ),
            ip=delay, op=end, ind=ind))
    # 起手的一团闪光：抛出瞬间的「递出来」提示。
    layers.append(shape_layer(
        "toss-flash",
        [ellipse_shape(150, 110, (1.0, 0.94, 0.80), opacity=42)],
        transform(
            p=static([ox, oy], 2),
            o=anim([0, 5, 22, 40], [0, 60, 22, 0]),
            s=anim([0, 10, 40], [[40, 40], [120, 120], [150, 150]], 2),
        ),
        ip=0, op=dur, ind=len(PETAL_THROW) + 4))
    return comp(1080, 1920, 0, dur, layers, "fx_give_flowers")


# ---- fx_rainbow：彩虹（FULL，氛围）----------------------------------------
# 七道同心弧（外圈起）由 trim 依次显形，亮到 90 后整条淡出——首尾都是空的，可循环。

RAINBOW_BANDS = [
    (1.0, 0.42, 0.42), (1.0, 0.66, 0.34), (1.0, 0.88, 0.36),
    (0.52, 0.84, 0.46), (0.40, 0.74, 1.0), (0.56, 0.56, 0.96),
    (0.78, 0.52, 0.94),
]


def fx_rainbow():
    dur = 150
    layers = []
    for i, hue in enumerate(RAINBOW_BANDS):
        radius = 760 - i * 30
        delay = i * 4
        trim = {"ty": "tm", "s": static(0),
                "e": anim([delay, delay + 26], [0, 100]), "o": static(0), "m": 1}
        layers.append(shape_layer(
            "band-%d" % (i + 1),
            [group([arc_path(radius, 180, 360, segs=6), stroke(hue, 30, 88), trim])],
            transform(
                p=static([540, 1560], 2),
                o=anim([delay, delay + 10, dur - 24, dur], [0, 92, 88, 0]),
                s=anim([0, dur // 2, dur], [[96, 96], [104, 104], [96, 96]], 2),
            ),
            ip=0, op=dur, ind=len(RAINBOW_BANDS) - i))
    # 两端的亮雾（彩虹脚），让它落在地上而不是悬着。ind 让开彩虹七条（1–7）。
    for ind, x in enumerate([130, 950], start=8):
        layers.append(shape_layer(
            "foot-%d" % ind,
            [ellipse_shape(150, 90, (1.0, 0.98, 0.92), opacity=30)],
            transform(
                p=static([x, 1540], 2),
                o=anim([26, 40, dur - 24, dur], [0, 60, 50, 0]),
                s=anim([26, dur], [[80, 80], [110, 110]], 2),
            ),
            ip=0, op=dur, ind=ind))
    return comp(1080, 1920, 0, dur, layers, "fx_rainbow")


# ---- fx_shooting_stars：流星坠落（FULL，氛围）-----------------------------
# 四条斜掠的流星（尾迹 + 亮头），快进慢出；首尾淡，可循环。
# 触发词避开 star/stars（已归 fx_star_eyes）。

SHOOTING = [
    # (x0, y0, dx, dy, tail, w, delay)
    (1010, 180, -620, 420, 300, 12, 0), (760, 60, -520, 360, 220, 9, 22),
    (420, 300, -340, 250, 180, 8, 44), (1060, 640, -480, 330, 260, 10, 70),
]


def fx_shooting_stars():
    dur = 120
    layers = []
    for ind, (x0, y0, dx, dy, tail, w, delay) in enumerate(SHOOTING, start=1):
        end = delay + 34
        trim = {"ty": "tm",
                "s": anim([delay, delay + 10, end], [0, 0, 100]),
                "e": anim([delay, delay + 8, delay + 8 + 6, end], [4, 100, 100, 0]),
                "o": static(0), "m": 1}
        # 尾迹指向运动的反方向（左上方向 = 往右下飞）。trim 只进尾迹组——
        # 放在图层顶层会连流星头的圆也裁成缺角弧（AE 里 trim 作用于其下全部形状）。
        layers.append(shape_layer(
            "meteor-%d" % ind,
            [group([line_path(-tail * 0.82, -tail * 0.55, 0, 0),
                    stroke((0.72, 0.86, 1.0), w, 78), trim]),
             group(ellipse_items(w * 1.5, w * 1.5, (1.0, 0.99, 0.92), 95))],
            transform(
                p=anim([delay, delay + 14, end],
                       [[x0, y0], [x0 + dx * 0.55, y0 + dy * 0.35], [x0 + dx, y0 + dy]], 2),
                o=anim([delay, delay + 5, end - 8, end], [0, 100, 90, 0]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, dur, layers, "fx_shooting_stars")


# ---- fx_fireflies：萤火虫（FULL，氛围）------------------------------------
# 十二颗暖绿光点各自游走 + 呼吸式明灭（不是匀速淡入淡出——闪烁才像活物）。

FIREFLIES = [
    # (x, y, r, delay, 漂移)
    (180, 620, 11, 0, 90), (330, 1080, 8, 12, 70), (520, 460, 10, 24, 110),
    (700, 1320, 7, 6, 60), (860, 780, 12, 18, 100), (1000, 1140, 8, 30, 75),
    (250, 1520, 9, 36, 85), (620, 900, 7, 42, 65), (940, 420, 10, 48, 95),
    (400, 300, 6, 54, 55), (760, 620, 8, 60, 80), (1050, 860, 6, 66, 50),
]


def fx_fireflies():
    dur = 150
    layers = []
    for ind, (x, y, r, delay, drift) in enumerate(FIREFLIES, start=1):
        end = min(delay + 104, dur)
        # 闪烁：三峰明灭（100 → 30 → 100 → 20 → 0），周期不齐才不像同一盏灯。
        o = anim([delay, delay + 8, delay + 22, delay + 34, delay + 50,
                  delay + 62, delay + 78, end],
                 [0, 95, 30, 92, 24, 88, 34, 0])
        layers.append(shape_layer(
            "fly-%d" % ind,
            [group(ellipse_items(r * 2.4, r * 2.4, (0.80, 0.98, 0.52), 26)),
             group(ellipse_items(r, r, (0.95, 1.0, 0.66), 96))],
            transform(
                p=anim([delay, delay + 26, delay + 52, delay + 78, end],
                       [[x, y], [x + drift, y - 46], [x - drift * 0.4, y + 58],
                        [x + drift * 0.7, y - 22], [x, y + 30]], 2),
                o=o,
                r=anim([delay, end], [0, 18 if drift > 70 else -18]),
                s=anim([delay, delay + 40, end], [[92, 92], [112, 112], [96, 96]], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, dur, layers, "fx_fireflies")


# ---- fx_sakura：樱花飘落（FULL，氛围）-------------------------------------
# 雪通道（fx_snow）的变体：花瓣=压扁椭圆，慢速下坠 + 横向摆动 + 自转 + 宽度挤压
# （侧身翻）——陪伴类头号浪漫氛围。首尾都空（进出场都从 0 淡），与 fx_snow 同一可循环口径。
# 触发词避开 flowers（已归 fx_give_flowers）/hearts（heart_rain）。

SAKURA = [
    # (x, sway, scale, delay, spin)
    (110, 70, 0.9, 0, 220), (240, -60, 0.6, 16, -180), (360, 80, 1.0, 30, 260),
    (470, -50, 0.7, 8, -200), (580, 65, 0.9, 22, 240), (700, -75, 0.6, 36, -220),
    (800, 55, 1.0, 12, 200), (910, -60, 0.7, 26, -240), (1010, 50, 0.8, 42, 220),
    (170, -40, 0.5, 48, -160), (630, 45, 1.1, 50, 260), (870, -35, 0.5, 20, -180),
]

PETAL_PINKS = [
    (1.0, 0.78, 0.84), (1.0, 0.70, 0.78), (0.98, 0.85, 0.90), (1.0, 0.64, 0.74),
]


def sakura_petal(scale, color):
    """花瓣 = 压扁椭圆（只用 fl，不引位图），组内缩放控大小。

    返回**单个 group 对象**；调用方必须放进数组再交给 shape_layer——
    Lottie 的 `shapes` 是 group 数组，直接给 group 对象会被 parser 拒
    （真机缺陷 2026-11-30：Expected BEGIN_ARRAY but was BEGIN_OBJECT at $.layers[0].shapes）。
    """
    return group([
        {"ty": "el", "p": static([0, 0], 2), "s": static([46 * scale, 74 * scale], 2)},
        fill(color, 88),
    ])


def fx_sakura():
    dur = 150
    layers = []
    for ind, (x, sway, scale, delay, spin) in enumerate(SAKURA, start=1):
        end = delay + dur
        mid = delay + dur // 2
        color = PETAL_PINKS[ind % len(PETAL_PINKS)]
        layers.append(shape_layer(
            "sakura-%d" % ind, [sakura_petal(scale, color)],
            transform(
                p=anim([delay, delay + dur // 4, mid, delay + 3 * dur // 4, end],
                       [[x, -140], [x + sway, 380], [x - sway, 920],
                        [x + sway, 1480], [x - sway, 2060]], 2),
                o=anim([delay, delay + 14, end - 22, end], [0, 92, 92, 0]),
                r=anim([delay, end], [0, spin]),
                # 宽度挤压 = 花瓣翻到侧面的那一下；只有 x 变，像转身不像缩放。
                s=anim([delay, mid, end], [[100, 100], [70, 100], [100, 100]], 2),
            ),
            ip=delay, op=end, ind=len(SAKURA) - ind + 1))
    return comp(1080, 1920, 0, 200, layers, "fx_sakura")


# ---- fx_starry_sky：星空银河（FULL，氛围）---------------------------------
# 夜景套装按裁决**烤进单资产**（内含萤火）：氛围循环是单槽（LottieFxLayer），
# 星空与萤火虫同时开只能靠这一条资产，不为套装扩渲染层。fx_fireflies 保留独立选项。
# 「渐变」用嵌套低透椭圆实现（同 fx_sunlight 的 disc 口径）——生成器不引 `gf` 渐变原语，
# 免得在 lottie-android 支持面上踩新坑；观感一致，许可与体积都不变。
# 触发词避开 stars（已归 fx_star_eyes）与 meteor（已归 fx_shooting_stars）。

NIGHT_GLOW = [
    # (rx, ry, 色, 不透明度)
    (780, 580, (0.20, 0.28, 0.55), 30),
    (540, 420, (0.30, 0.42, 0.72), 22),
    (320, 260, (0.42, 0.56, 0.86), 16),
]

STARS = [
    # (x, y, r, delay)
    (140, 210, 6, 0), (300, 120, 4, 18), (430, 330, 5, 6), (560, 90, 4, 30),
    (680, 260, 6, 12), (820, 150, 4, 24), (930, 340, 5, 40), (1020, 210, 4, 8),
    (210, 460, 4, 34), (500, 520, 5, 44), (760, 440, 4, 16), (980, 560, 4, 50),
    (360, 640, 5, 26), (640, 700, 4, 36),
]

SKY_FIREFLIES = [
    # (x, y, r, delay, drift)
    (200, 1180, 9, 0, 80), (420, 1420, 7, 14, 60),
    (700, 1260, 10, 6, 95), (900, 1520, 7, 22, 70),
]


def sparkle_star(r):
    """四角星（两条过心细线）+ 亮芯——星点比圆点更像星，仍只用 st/fl。"""
    items = []
    for i in range(2):
        a = math.radians(90 * i)
        dx, dy = r * math.cos(a), r * math.sin(a)
        items.append(group([line_path(-dx, -dy, dx, dy), stroke((0.86, 0.94, 1.0), 2.5, 92)]))
    items.append(group([ellipse_shape(r * 0.5, r * 0.5, (1.0, 1.0, 1.0), 95)]))
    return items


def fx_starry_sky():
    dur = 210
    layers = []
    # 星点：两峰闪烁，周期错开（同一盏灯会看出是程序）。
    for ind, (x, y, r, delay) in enumerate(STARS, start=1):
        end = delay + 96
        layers.append(shape_layer(
            "star-%d" % ind, sparkle_star(r),
            transform(
                p=static([x, y], 2),
                o=anim([delay, delay + 8, delay + 26, delay + 38,
                        delay + 60, delay + 72, end],
                       [0, 92, 34, 88, 28, 80, 0]),
                s=anim([delay, delay + 48, end], [[92, 92], [108, 108], [94, 94]], 2),
            ),
            ip=delay, op=end, ind=ind))
    # 内含萤火：夜景套装的主体（与 fx_fireflies 同一画法，四条不是十二条——
    # 星空已经有 14 个星点，再满就糊）。
    for ind, (x, y, r, delay, drift) in enumerate(SKY_FIREFLIES, start=1):
        end = min(delay + 120, dur)
        layers.append(shape_layer(
            "fly-%d" % ind,
            [group(ellipse_items(r * 2.4, r * 2.4, (0.80, 0.98, 0.52), 24)),
             group(ellipse_items(r, r, (0.95, 1.0, 0.66), 92))],
            transform(
                p=anim([delay, delay + 30, delay + 60, delay + 90, end],
                       [[x, y], [x + drift, y - 52], [x - drift * 0.4, y + 64],
                        [x + drift * 0.7, y - 26], [x, y + 34]], 2),
                o=anim([delay, delay + 8, delay + 24, delay + 36, delay + 54,
                        delay + 66, delay + 84, end],
                       [0, 90, 28, 88, 22, 84, 30, 0]),
                r=anim([delay, end], [0, 18 if drift > 70 else -18]),
                s=anim([delay, delay + 46, end], [[92, 92], [112, 112], [96, 96]], 2),
            ),
            ip=delay, op=end, ind=len(STARS) + ind))
    # 银河主体：一道斜置低透长椭圆，呼吸式显现（首尾同态：0→满→0）。
    layers.append(shape_layer(
        "milky",
        [group(ellipse_items(920, 150, (0.52, 0.62, 0.92), 18))],
        transform(
            p=static([540, 520], 2),
            r=static(-24),
            o=anim([0, 34, dur - 34, dur], [0, 100, 96, 0]),
            s=anim([0, dur // 2, dur], [[94, 94], [106, 106], [94, 94]], 2),
        ),
        ip=0, op=dur, ind=len(STARS) + len(SKY_FIREFLIES) + 1))
    # 夜空辉光最后画=垫底（三层嵌套低透椭圆）。
    for k, (rx, ry, hue, op) in enumerate(NIGHT_GLOW):
        layers.append(shape_layer(
            "glow-%d" % (k + 1),
            [group(ellipse_items(rx, ry, hue, op))],
            transform(
                p=static([540, 820], 2),
                o=anim([0, 30, dur - 30, dur], [0, 100, 96, 0]),
                s=anim([0, dur // 2, dur], [[96, 96], [104, 104], [96, 96]], 2),
            ),
            ip=0, op=dur, ind=len(STARS) + len(SKY_FIREFLIES) + 2 + k))
    return comp(1080, 1920, 0, dur, layers, "fx_starry_sky")


# ---- fx_red_envelope：红包雨（FULL，事件响应） ------------------------------
# coins 通道的换形变体（报告 §4 W2）：圆角红封 + 金色封印 + 封口折线，
# 下落 + 摆动 + 轻微翻转。节日/达成的一次性事件，particles 关仍要播。
# 圆角不用 rc 原语（与生成器其余形状同一口径：只用 sh/el，少一处 lottie-android 支持面）。

RED_ENVELOPES = [
    # (x, 宽, delay, sway, 翻转方向)
    (140, 108, 0, 46, 1), (320, 82, 7, -34, -1), (500, 120, 13, 58, 1),
    (672, 90, 4, -48, -1), (842, 104, 19, 38, 1), (960, 76, 10, -28, -1),
    (228, 94, 25, 32, 1), (580, 70, 31, -40, -1), (742, 114, 22, 48, 1),
]


def envelope_shape(w):
    """红封本体（圆角靠 8 点近似）+ 金色封印 + 封口折线。"""
    h = w * 1.34
    c = w * 0.16          # 圆角切入量
    hw, hh = w / 2, h / 2
    body = [
        (-hw + c, -hh), (hw - c, -hh), (hw, -hh + c), (hw, hh - c),
        (hw - c, hh), (-hw + c, hh), (-hw, hh - c), (-hw, -hh + c),
    ]
    seal_r = w * 0.17
    return [
        group([poly_path(body), fill((0.86, 0.24, 0.22), 96)]),
        group([poly_path([(-hw, -hh + h * 0.26), (0, -hh + h * 0.44), (hw, -hh + h * 0.26)],
                         closed=False),
               stroke((0.94, 0.72, 0.30), max(3.0, w * 0.05), 88)]),
        group([ellipse_shape(seal_r, seal_r, (0.98, 0.80, 0.36), 96)]),
    ]


def fx_red_envelope():
    span = 92
    layers = []
    for ind, (x, w, delay, sway, spin) in enumerate(RED_ENVELOPES, start=1):
        end = delay + span
        mid = delay + span // 2
        layers.append(shape_layer(
            "env-%d" % ind, envelope_shape(w),
            transform(
                p=anim([delay, mid, end], [[x, -140], [x + sway, 900], [x - sway, 2100]], 2),
                o=anim([delay, delay + 6, end - 14, end], [0, 100, 100, 0]),
                r=anim([delay, mid, end], [0, spin * 9, -spin * 7, 0]),
                s=static([100, 100], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(1080, 1920, 0, 124, layers, "fx_red_envelope")


# ---- fx_music_notes：音乐音符（HEAD，事件响应） ----------------------------
# 三个音符从头顶飘出：椭圆符头 + 符干 + 一面旗，上升 + 左右飘 + 轻转。
# 她唱歌/听到音乐时的即时反馈（particles 关仍播），锚点头部所以放大态不播（FxRenderPolicy 自动）。

MUSIC_NOTES = [
    # (x, 尺寸, delay, 漂移, 旋转)
    (188, 1.00, 0, -26, -12), (268, 0.78, 9, 30, 10), (346, 0.92, 18, -22, -8),
]


def note_shape(scale):
    """一个音符：符头（扁椭圆、斜一点）+ 符干 + 旗。"""
    rx, ry = 26 * scale, 19 * scale
    stem_h = 96 * scale
    return [
        group([ellipse_shape(rx, ry, (1.0, 0.86, 0.42), 96)]),
        group([line_path(rx * 0.92, -ry * 0.35, rx * 0.92, -stem_h),
               stroke((1.0, 0.86, 0.42), max(4.0, 9 * scale), 96)]),
        group([poly_path([(rx * 0.92, -stem_h), (rx * 0.92 + 44 * scale, -stem_h + 12 * scale),
                          (rx * 0.92 + 44 * scale, -stem_h + 40 * scale),
                          (rx * 0.92, -stem_h + 24 * scale)]),
               fill((1.0, 0.86, 0.42), 92)]),
    ]


def fx_music_notes():
    dur = 62
    layers = []
    for ind, (x, scale, delay, drift, tilt) in enumerate(MUSIC_NOTES, start=1):
        end = dur
        rise = 150 * scale
        layers.append(shape_layer(
            "note-%d" % ind, note_shape(scale),
            transform(
                p=anim([delay, delay + 16, delay + 34, end],
                       [[x, 330], [x + drift * 0.4, 330 - rise * 0.55],
                        [x - drift * 0.5, 330 - rise * 0.85], [x + drift, 330 - rise]], 2),
                o=anim([delay, delay + 8, end - 14, end], [0, 100, 96, 0]),
                r=anim([delay, delay + 20, delay + 42, end], [0, tilt, -tilt * 0.5, tilt * 0.2]),
                s=anim([delay, delay + 12, delay + 26, end],
                       [[20, 20], [112, 112], [96, 96], [104, 104]], 2),
            ),
            ip=delay, op=end, ind=ind))
    return comp(512, 512, 0, dur, layers, "fx_music_notes")


ASSETS = {
    "fx_pat_head": fx_pat_head,
    "fx_wave": fx_wave,
    "fx_connected": fx_connected,
    "fx_swipe": fx_swipe,
    # 头部锚点（事件响应）
    "fx_cat_ears": fx_cat_ears,
    "fx_star_eyes": fx_star_eyes,
    "fx_blush": fx_blush,
    # 身体锚点（事件响应）
    "fx_bubbles": fx_bubbles,
    "fx_halo": fx_halo,
    # 手部锚点（事件响应）
    "fx_sparkle": fx_sparkle,
    # 全屏（事件响应）
    "fx_fireworks": fx_fireworks,
    "fx_coins": fx_coins,
    # 全屏（氛围）
    "fx_heart_rain": fx_heart_rain,
    "fx_snow": fx_snow,
    "fx_rain": fx_rain,
    "fx_spotlight": fx_spotlight,
    # 2026-11-30 第二批：用户点名 + 调研筛过
    "fx_lightning": fx_lightning,
    "fx_give_flowers": fx_give_flowers,
    "fx_thunder": fx_thunder,
    "fx_wind": fx_wind,
    "fx_sunlight": fx_sunlight,
    "fx_rainbow": fx_rainbow,
    "fx_shooting_stars": fx_shooting_stars,
    "fx_fireflies": fx_fireflies,
    # 2026-11-30 W1（产品结合报告 §4）：樱花=雪通道变体；星空银河=夜景套装，
    # 萤火**烤在本资产内**（氛围循环是单槽，不为套装扩渲染层）。
    "fx_sakura": fx_sakura,
    "fx_starry_sky": fx_starry_sky,
    # 2026-11-30 W2（报告 §4）：红包雨=coins 换形变体（事件/FULL）；音乐音符=头部事件。
    # 两条都是**事件响应**，不是氛围：particles 关也要播（降级判据由 FxWordTableTest 钉）。
    "fx_red_envelope": fx_red_envelope,
    "fx_music_notes": fx_music_notes,
}


def main():
    names = sys.argv[1:] or list(ASSETS)
    os.makedirs(OUT, exist_ok=True)
    for name in names:
        data = ASSETS[name]()
        def validate_static_vectors(node):
            if isinstance(node, dict):
                if node.get("a") == 0 and isinstance(node.get("k"), list):
                    assert all(isinstance(v, (int, float)) for v in node["k"]), \
                        "Lottie static vectors must be flat numeric arrays"
                for value in node.values():
                    validate_static_vectors(value)
            elif isinstance(node, list):
                for value in node:
                    validate_static_vectors(value)
        validate_static_vectors(data)
        text = json.dumps(data, separators=(",", ":"), ensure_ascii=False)
        path = os.path.join(OUT, name + ".json")
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(text)
        size = len(text.encode("utf-8"))
        assert size <= 100_000, "%s: %d bytes > 100KB" % (name, size)
        # 规格自检：无内嵌位图、无 matte、无表达式
        blob = text
        for banned in ('"ty":"img"', '"ty":"tt"', '"ty":"kd"', '"ty":"grp"'):
            assert banned not in blob, "%s contains %s" % (name, banned)
        print("%s: %.1f KB -> %s" % (name, size / 1024.0, path))


if __name__ == "__main__":
    main()
