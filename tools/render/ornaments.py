"""The fourteen shelf ornaments as real objects, and the light passes they are rendered in.

    python tools/render/ornaments.py --out /some/folder [--only candle,mug] [--samples 192]

Every ornament is modelled here in code, from nothing but this file, studio.py and (for the
globe) the public domain land outlines of Natural Earth. For each one it writes one picture
per light: `room` (the light of the room, from the upper left), `left`, `right` and `back`
(only that light, on black), and `self` for what gives light itself. The clients lay the
light passes over the room picture, each as strong as the light that really falls on it.
"""

import argparse
import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import bpy
import numpy as np
from mathutils import Matrix, Vector

import studio as st
from studio import ball, box, brass, bump, colour_from, lathe, material, mesh, noise, ramp, rough_from, soil, terracotta, tube, wood

ORNAMENTS = {}
PICTURES = Path(".")


def ornament(name, width, height, **extra):
    def keep(build):
        ORNAMENTS[name] = dict(build=build, width=width, height=height, **extra)
        return build
    return keep


# Sizes are in dp, as on the shelf. "marks" are points the clients need, in dp from the top left.

@ornament("candle", 22, 58, self_light=True)
def candle():
    metal = brass("holder", 0.24, 0.6)
    lathe("dish", [(0.0, 0.0), (0.62, 0.0), (0.62, 0.0), (0.66, 0.07), (0.60, 0.12), (0.86, 0.17), (1.05, 0.30), (1.06, 0.36), (1.02, 0.37), (0.80, 0.25), (0.55, 0.22), (0.50, 0.30), (0.47, 0.44), (0.50, 0.52), (0.62, 0.58), (0.63, 0.63), (0.56, 0.66), (0.40, 0.66)], metal)
    wax = material("wax", (0.90, 0.83, 0.68), 0.38, coat=0.12, sss=0.85, sss_radius=(1.0, 0.55, 0.28), sss_scale=0.55, ior=1.44)
    bump(wax, noise(wax, 2.2, 3, 0.4), 0.10, 0.05)
    top = 4.10
    # Wax that ran over the rim and set on its way down: angle, length, width.
    runs = ((-1.95, 1.45, 0.17), (-1.60, 0.62, 0.13), (-1.05, 2.15, 0.19), (-2.62, 1.0, 0.16), (-0.42, 0.8, 0.15), (0.9, 1.6, 0.18))

    def dripped(a, z):
        k = 1 + 0.012 * math.sin(3 * a + 1.7 * z) + 0.010 * math.sin(7 * a - 2.1 * z)
        for at, length, wide in runs:
            d = (a - at - 0.05 * math.sin(3 * z + at) + math.pi) % (2 * math.pi) - math.pi
            foot = top - length
            if z > foot - 0.12:
                bead = 1 + 0.55 * math.exp(-((z - foot) / 0.13) ** 2)
                reach = min(1.0, max(0.0, (z - foot + 0.12) / 0.12)) ** 0.5
                k += 0.155 * bead * reach * math.exp(-((d / (wide * (0.8 + 0.2 * bead))) ** 2)) * (1 if z < top - 0.05 else 0.5)
        return k

    side = [(0.495, top - 0.20 - (top - 0.76) * i / 70) for i in range(71)]
    lathe("wax", [(0.0, top - 0.17), (0.18, top - 0.16), (0.34, top - 0.10), (0.425, top - 0.01), (0.462, top + 0.015), (0.49, top - 0.03), *side], wax, seg=220, steps=3, shape=dripped)
    wick = material("wick", (0.012, 0.010, 0.009), 0.9)
    tube("wick", [(0, 0, top - 0.18), (0.005, 0, top + 0.05), (0.03, -0.01, top + 0.18), (0.075, -0.015, top + 0.25)], 0.032, wick)
    return dict(flame=(0.05, top + 0.20), light=[("POINT", (0.02, -0.02, top + 0.62), 95, 0.16)], glow=(1.0, 0.50, 0.20))


@ornament("mug", 42, 40)
def mug():
    glaze = material("glaze", (0.62, 0.60, 0.54), 0.16, coat=0.6)
    speck = noise(glaze, 26, 2, 0.4)
    wash = noise(glaze, 1.3, 6, 0.6)
    nt, b, n, l = st.nodes(glaze)
    tc = n.new("ShaderNodeTexCoord")
    sep = n.new("ShaderNodeSeparateXYZ")
    l.new(tc.outputs["Object"], sep.inputs[0])
    edge = n.new("ShaderNodeMath"); edge.operation = "MULTIPLY_ADD"
    l.new(wash, edge.inputs[0]); edge.inputs[1].default_value = 0.35
    l.new(sep.outputs["Z"], edge.inputs[2])
    body = ramp(glaze, edge.outputs[0], [(0.0, (0.30, 0.17, 0.095)), (0.98, (0.33, 0.19, 0.105))])
    # Raw clay foot below a dipped glaze that broke brown along its edge.
    mr = n.new("ShaderNodeMapRange")
    l.new(edge.outputs[0], mr.inputs[0])
    mr.inputs["From Min"].default_value = 0.0
    mr.inputs["From Max"].default_value = 4.4
    dipped = ramp(glaze, mr.outputs[0], [(0.0, (0.34, 0.20, 0.115)), (0.205, (0.36, 0.215, 0.12)), (0.215, (0.20, 0.13, 0.08)), (0.25, (0.075, 0.155, 0.185)), (0.60, (0.095, 0.215, 0.25)), (0.93, (0.13, 0.27, 0.30)), (0.985, (0.33, 0.25, 0.17))])
    dots = ramp(glaze, speck, [(0.665, (1, 1, 1)), (0.70, (0.33, 0.24, 0.17))])
    mul = n.new("ShaderNodeMix"); mul.data_type = "RGBA"; mul.blend_type = "MULTIPLY"
    mul.inputs[0].default_value = 1
    l.new(dipped, mul.inputs[6]); l.new(dots, mul.inputs[7])
    l.new(mul.outputs[2], b.inputs["Base Color"])
    rough = ramp(glaze, mr.outputs[0], [(0.0, (0.75,) * 3), (0.205, (0.7,) * 3), (0.225, (0.15,) * 3)])
    l.new(rough, b.inputs["Roughness"])
    coat = ramp(glaze, mr.outputs[0], [(0.205, (0, 0, 0)), (0.225, (0.7,) * 3)])
    l.new(coat, b.inputs["Coat Weight"])
    bump(glaze, wash, 0.10, 0.05)
    dx = -0.52
    o = lathe("body", [(0, 0.02), (1.0, 0.02), (1.16, 0.0), (1.22, 0.05), (1.27, 0.16), (1.40, 0.50), (1.47, 1.2), (1.47, 2.4), (1.445, 3.2), (1.44, 3.66), (1.425, 3.74), (1.385, 3.76), (1.35, 3.72), (1.335, 3.5), (1.34, 2.4), (1.30, 0.8), (0.9, 0.35), (0, 0.32)], glaze,
              shape=lambda a, z: 1 + 0.004 * math.sin(2 * a + z * 5.0) + 0.0035 * math.sin(z * 17))
    o.location.x = dx
    handle = tube("handle", [(1.36 + dx, 0, 3.05), (1.75 + dx, 0, 3.22), (2.26 + dx, 0, 3.02), (2.46 + dx, 0, 2.30), (2.26 + dx, 0, 1.48), (1.80 + dx, 0, 1.05), (1.36 + dx, 0, 1.02)], 0.165, glaze, 0.145)
    handle.scale.y = 1.35
    tea = material("tea", (0.20, 0.058, 0.012), 0.03, coat=1)
    t = lathe("tea", [(0, 3.36), (1.2, 3.36), (1.345, 3.38)], tea)
    t.location.x = dx
    return dict(steam=(dx, 3.4))


@ornament("trophy", 42, 72)
def trophy():
    gold = material("gold", (0.95, 0.66, 0.24), 0.13, metal=1)
    wear = noise(gold, 2.2, 8, 0.7)
    colour_from(gold, ramp(gold, wear, [(0.35, (1.0, 0.72, 0.29)), (0.80, (0.74, 0.46, 0.15))]))
    rough_from(gold, wear, 0.07, 0.30)
    lathe("cup", [(0.0, 1.62), (0.52, 1.62), (0.62, 1.66), (0.60, 1.78), (0.34, 1.95), (0.17, 2.20), (0.14, 2.45), (0.27, 2.58), (0.29, 2.68), (0.17, 2.80), (0.15, 3.02), (0.36, 3.20), (0.88, 3.62), (1.16, 4.35), (1.27, 5.30), (1.34, 6.35), (1.42, 6.92), (1.45, 7.03), (1.42, 7.10), (1.36, 7.06), (1.28, 6.3), (1.20, 5.2), (1.0, 4.2), (0.0, 3.7)], gold)
    for s in (-1, 1):
        tube("ear", [(s * 1.27, 0, 6.25), (s * 1.62, 0, 6.62), (s * 1.98, 0, 6.30), (s * 1.95, 0, 5.45), (s * 1.62, 0, 4.72), (s * 1.30, 0, 4.42), (s * 1.10, 0, 4.42)], 0.095, gold, 0.075)
        ball("curl", 0.15, (s * 1.62, 0, 6.58), gold, seg=32)
    base = material("ebony", (0.012, 0.009, 0.008), 0.16, coat=0.7)
    lathe("base", [(0, 0), (1.42, 0), (1.42, 0), (1.46, 0.05), (1.46, 0.36), (1.40, 0.44), (1.18, 0.50), (1.14, 0.60), (1.12, 1.30), (1.14, 1.40), (1.02, 1.55), (0.6, 1.62), (0, 1.62)], base)
    box("plate", (1.05, 0.03, 0.42), (0, -1.125, 0.93), gold, 0.02, 2)
    return {}


@ornament("lamp", 48, 92, self_light=True)
def desk_lamp():
    metal = brass("stem", 0.26, 0.7)
    lathe("foot", [(0, 0.0), (1.42, 0.0), (1.42, 0.0), (1.47, 0.06), (1.46, 0.16), (1.30, 0.27), (0.75, 0.40), (0.34, 0.55), (0.20, 0.80), (0.15, 1.2), (0.26, 1.42), (0.38, 1.70), (0.34, 2.05), (0.17, 2.40), (0.125, 2.9), (0.125, 4.7), (0.22, 4.82), (0.22, 5.0), (0.12, 5.05), (0.0, 5.05)], metal)
    linen = material("linen", (0.86, 0.76, 0.58), 0.9)
    nt, b, n, l = st.nodes(linen)
    # Cloth lets light through: mostly a translucent sheet with a plain weave.
    uvw = n.new("ShaderNodeTexCoord")
    tr = n.new("ShaderNodeBsdfTranslucent")
    df = n.new("ShaderNodeBsdfDiffuse")
    mix = n.new("ShaderNodeMixShader")
    mix.inputs[0].default_value = 0.50
    w1 = n.new("ShaderNodeTexWave"); w1.bands_direction = "Z"; w1.inputs["Scale"].default_value = 9.0; w1.inputs["Distortion"].default_value = 1.2; w1.inputs["Detail"].default_value = 3
    l.new(uvw.outputs["Object"], w1.inputs["Vector"])
    slub = noise(linen, 7, 5, 0.6, (1.0, 1.0, 7.0))
    add = n.new("ShaderNodeMix"); add.inputs[0].default_value = 0.6
    l.new(w1.outputs["Fac"], add.inputs[2]); l.new(slub, add.inputs[3])
    cloth = ramp(linen, add.outputs[0], [(0.2, (0.70, 0.59, 0.42)), (0.8, (0.90, 0.81, 0.64))])
    l.new(cloth, tr.inputs[0]); l.new(cloth, df.inputs[0])
    l.new(df.outputs[0], mix.inputs[1]); l.new(tr.outputs[0], mix.inputs[2])
    out = next(x for x in n if x.type == "OUTPUT_MATERIAL")
    l.new(mix.outputs[0], out.inputs[0])
    lathe("shade", [(2.33, 4.62), (1.32, 8.55)], linen, steps=24, shape=lambda a, z: 1 + 0.004 * math.sin(9 * a))
    trim = material("trim", (0.42, 0.24, 0.12), 0.8)
    for r, z in ((2.335, 4.64), (1.325, 8.53)):
        lathe("hem", [(r - 0.02, z - 0.07), (r + 0.035, z - 0.07), (r + 0.035, z - 0.07), (r + 0.03, z + 0.08), (r + 0.03, z + 0.08), (r - 0.02, z + 0.08)], trim, steps=2)
    tube("harp", [(0, 0, 5.0), (0, 0, 8.6)], 0.05, metal)
    for a in range(3):
        t = 2 * math.pi * a / 3 + 0.5
        tube("spoke", [(0, 0, 8.52), (1.3 * math.cos(t), 1.3 * math.sin(t), 8.52)], 0.03, metal)
    lathe("finial", [(0, 8.50), (0.16, 8.52), (0.10, 8.66), (0.17, 8.82), (0.13, 9.0), (0.0, 9.08)], metal)
    bulb = material("bulb", (0.95, 0.93, 0.9), 0.3)
    ball("bulb", 0.42, (0, 0, 5.75), bulb).visible_shadow = False
    return dict(bulb=(0, 5.9), light=[("POINT", (0, 0, 6.1), 420, 0.42)])



def strip(name, points, widths, mat, twist=0.0, cup=0.18, across=8, thickness=0.05):
    """A leaf: a ribbon along the points, hollow along its middle, with u, v over it."""
    pts = st.smooth_points(points, 8)
    n = len(pts)
    verts, faces, uv = [], [], []
    prev = None
    for i, p in enumerate(pts):
        t = i / (n - 1)
        a, b = pts[max(0, i - 1)], pts[min(n - 1, i + 1)]
        along = Vector(b - a).normalized()
        side = Vector((math.cos(twist * t + twist * 0.3), math.sin(twist * t + twist * 0.3), 0))
        side = (side - along * side.dot(along)).normalized()
        normal = along.cross(side)
        w = float(np.interp(t, [x for x, _ in widths], [y for _, y in widths]))
        for k in range(across + 1):
            u = k / across * 2 - 1
            q = Vector(p) + side * (w * u) + normal * (cup * w * (u * u - 0.5) * 2)
            verts.append(q); uv.append((k / across, t))
        prev = along
    for i in range(n - 1):
        for k in range(across):
            a = i * (across + 1) + k
            faces.append((a, a + 1, a + across + 2, a + across + 1))
    o = mesh(name, verts, faces, mat)
    layer = o.data.uv_layers.new(name="uv")
    for loop in o.data.loops:
        layer.data[loop.index].uv = uv[loop.vertex_index]
    mod = o.modifiers.new("thick", "SOLIDIFY"); mod.thickness = thickness; mod.offset = 0
    return o


@ornament("plant", 46, 78)
def plant():
    clay = terracotta()
    lathe("pot", [(0, 0.03), (0.86, 0.03), (0.93, 0.0), (0.97, 0.05), (1.20, 1.55), (1.21, 1.62), (1.21, 1.62), (1.33, 1.64), (1.36, 1.70), (1.38, 2.10), (1.36, 2.17), (1.28, 2.18), (1.22, 2.12), (1.20, 1.80)], clay, shape=lambda a, z: 1 + 0.004 * math.sin(3 * a + z))
    earth = lathe("earth", [(0, 1.98), (0.6, 1.99), (1.215, 1.94)], soil(), seg=64)
    leaf = material("leaf", (0.05, 0.12, 0.05), 0.36, coat=0.22, sss=0.05, sss_radius=(0.3, 0.6, 0.2), sss_scale=0.1)
    nt, b, n, l = st.nodes(leaf)
    uv = n.new("ShaderNodeTexCoord")
    mp = n.new("ShaderNodeMapping"); mp.inputs["Scale"].default_value = (1.1, 15, 1)
    rnd = n.new("ShaderNodeObjectInfo")
    mv = n.new("ShaderNodeVectorMath"); mv.operation = "MULTIPLY_ADD"
    l.new(rnd.outputs["Random"], mv.inputs[0]); mv.inputs[1].default_value = (0, 40, 40)
    l.new(uv.outputs["UV"], mp.inputs[0]); l.new(mp.outputs[0], mv.inputs[2])
    t = n.new("ShaderNodeTexNoise"); t.inputs["Scale"].default_value = 1.6; t.inputs["Detail"].default_value = 5; t.inputs["Distortion"].default_value = 0.8
    l.new(mv.outputs[0], t.inputs["Vector"])
    bands = ramp(leaf, t.outputs[0], [(0.38, (0.022, 0.060, 0.028)), (0.50, (0.040, 0.100, 0.045)), (0.56, (0.135, 0.215, 0.115)), (0.66, (0.030, 0.080, 0.036))])
    sep = n.new("ShaderNodeSeparateXYZ"); l.new(uv.outputs["UV"], sep.inputs[0])
    away = n.new("ShaderNodeMath"); away.operation = "SUBTRACT"; l.new(sep.outputs[0], away.inputs[0]); away.inputs[1].default_value = 0.5
    ab = n.new("ShaderNodeMath"); ab.operation = "ABSOLUTE"; l.new(away.outputs[0], ab.inputs[0])
    rim = ramp(leaf, ab.outputs[0], [(0.375, (0, 0, 0)), (0.415, (1, 1, 1))])
    mix = n.new("ShaderNodeMix"); mix.data_type = "RGBA"
    l.new(rim, mix.inputs[0]); l.new(bands, mix.inputs[6]); mix.inputs[7].default_value = (0.42, 0.46, 0.13, 1)
    l.new(mix.outputs[2], b.inputs["Base Color"])
    bump(leaf, t.outputs[0], 0.06, 0.03)
    r = st.random.Random(4)
    # angle around the pot, height, lean, half width
    for a, h, lean, w, tw in ((-2.9, 4.1, 0.95, 0.27, 0.5), (-2.2, 4.9, 0.70, 0.30, 0.9), (-1.7, 3.3, 0.85, 0.27, -0.3), (-1.2, 5.55, 0.30, 0.31, 0.35), (-0.75, 4.4, 0.70, 0.29, -0.7), (-0.15, 3.7, 1.02, 0.27, -0.4), (0.6, 5.1, 0.62, 0.29, 0.6), (1.4, 5.5, 0.35, 0.30, 0.2), (2.3, 4.6, 0.72, 0.29, -0.5)):
        c, si = math.cos(a), math.sin(a)
        r0 = 0.38
        pts = [(r0 * c, r0 * si, 1.8)]
        for k in range(1, 6):
            t = k / 5
            out = r0 + lean * (t ** 1.7) + 0.05 * math.sin(5 * t + a)
            pts.append((out * c, out * si, 1.8 + h * t * (1 - 0.03 * lean * t)))
        strip("leaf", pts, [(0, w * 0.55), (0.25, w * 0.85), (0.55, w), (0.80, w * 0.80), (0.93, w * 0.40), (1, 0.015)], leaf, tw, 0.30)
    return {}


@ornament("cactus", 36, 68)
def cactus():
    stone = material("stone", (0.50, 0.48, 0.44), 0.8)
    grit = noise(stone, 30, 4, 0.6)
    colour_from(stone, ramp(stone, grit, [(0.36, (0.30, 0.285, 0.26)), (0.55, (0.55, 0.53, 0.49)), (0.72, (0.62, 0.60, 0.56))]))
    bump(stone, grit, 0.22, 0.02)
    lathe("pot", [(0, 0.02), (1.02, 0.02), (1.10, 0.0), (1.16, 0.07), (1.36, 0.7), (1.40, 1.35), (1.36, 1.72), (1.33, 1.76), (1.25, 1.74), (1.23, 1.6)], stone)
    lathe("earth", [(0, 1.63), (0.7, 1.64), (1.26, 1.58)], soil(), seg=64)
    skin = material("skin", (0.07, 0.16, 0.07), 0.48, coat=0.05)
    colour_from(skin, ramp(skin, noise(skin, 2.4, 6, 0.65), [(0.3, (0.045, 0.125, 0.055)), (0.7, (0.115, 0.215, 0.095))]))
    ribs = 13

    def ribbed(a, z):
        c = 0.5 + 0.5 * math.cos(ribs * a)
        return 1 - 0.20 * (1 - c) ** 1.4

    prof = [(0.55, 1.5), (0.80, 1.8), (0.93, 2.5), (0.98, 3.5), (0.97, 4.6), (0.88, 5.35), (0.66, 5.85), (0.34, 6.10), (0.05, 6.13)]
    lathe("body", prof, skin, seg=ribs * 24, steps=10, shape=ribbed)
    curve = st.smooth_points(prof, 10)
    wool = material("wool", (0.80, 0.75, 0.62), 0.95, sheen=0.6)
    thorn = material("thorn", (0.66, 0.50, 0.30), 0.4)
    v, f = [], []
    r = st.random.Random(9)
    dots = []
    for k in range(ribs):
        a = 2 * math.pi * k / ribs
        c, si = math.cos(a), math.sin(a)
        for i in range(8, len(curve) - 6, 5):
            rr, z = curve[i]
            p = Vector((rr * c, rr * si, z))
            tr, tz = curve[i + 1] - curve[i - 1]
            nrm = Vector((tz * c, tz * si, -tr)).normalized()
            dots.append(p)
            for _ in range(7):
                d = (nrm + Vector((r.uniform(-1, 1), r.uniform(-1, 1), r.uniform(-1, 1))) * 0.75).normalized()
                length = r.uniform(0.16, 0.34)
                u = d.orthogonal().normalized(); w = d.cross(u)
                base = len(v)
                for q in range(4):
                    g = q * math.pi / 2
                    v.append(p + (u * math.cos(g) + w * math.sin(g)) * 0.009)
                v.append(p + d * length)
                f += [(base + q, base + (q + 1) % 4, base + 4) for q in range(4)]
    mesh("thorns", v, f, thorn, smooth=False)
    v, f = [], []
    for p in dots:
        bpy_ball = 6
        base = len(v)
        for i in range(4):
            la = math.pi * (i + 0.5) / 4 - math.pi / 2
            for j in range(bpy_ball):
                lo = 2 * math.pi * j / bpy_ball
                v.append(p + Vector((math.cos(la) * math.cos(lo), math.cos(la) * math.sin(lo), math.sin(la))) * 0.042)
        for i in range(3):
            for j in range(bpy_ball):
                f.append((base + i * bpy_ball + j, base + i * bpy_ball + (j + 1) % bpy_ball, base + (i + 1) * bpy_ball + (j + 1) % bpy_ball, base + (i + 1) * bpy_ball + j))
    mesh("wool", v, f, wool)
    petal = material("petal", (0.75, 0.10, 0.24), 0.45, sss=0.3, sss_radius=(0.6, 0.2, 0.2), sss_scale=0.12)
    for ring, (count, reach, lift) in enumerate(((11, 0.52, 0.30), (9, 0.36, 0.46), (6, 0.18, 0.52))):
        for k in range(count):
            a = 2 * math.pi * (k + 0.5 * ring) / count
            c, si = math.cos(a), math.sin(a)
            pts = [(0.05 * c, 0.05 * si, 6.10), (reach * 0.55 * c, reach * 0.55 * si, 6.10 + lift * 0.62), (reach * c, reach * si, 6.10 + lift)]
            strip("petal", pts, [(0, 0.03), (0.55, 0.10), (0.85, 0.08), (1, 0.01)], petal, a + math.pi / 2, 0.3, 4, 0.012)
    ball("eye", 0.09, (0, 0, 6.42), material("pollen", (0.85, 0.55, 0.12), 0.8), seg=16)
    return {}


@ornament("vase", 36, 84)
def vase():
    glaze = material("celadon", (0.25, 0.36, 0.29), 0.10, coat=0.8, sss=0.15, sss_radius=(0.4, 0.6, 0.5), sss_scale=0.15)
    flow = noise(glaze, 1.2, 6, 0.6, (1, 1, 0.5))
    colour_from(glaze, ramp(glaze, flow, [(0.30, (0.18, 0.29, 0.235)), (0.62, (0.30, 0.42, 0.335)), (0.80, (0.42, 0.50, 0.40))]))
    nt, b, n, l = st.nodes(glaze)
    crack = n.new("ShaderNodeTexVoronoi"); crack.feature = "DISTANCE_TO_EDGE"; crack.inputs["Scale"].default_value = 3.1
    tc = n.new("ShaderNodeTexCoord"); l.new(tc.outputs["Object"], crack.inputs["Vector"])
    line = ramp(glaze, crack.outputs["Distance"], [(0.0, (0.55, 0.50, 0.42)), (0.012, (1, 1, 1))])
    m2 = n.new("ShaderNodeMix"); m2.data_type = "RGBA"; m2.blend_type = "MULTIPLY"; m2.inputs[0].default_value = 0.55
    old = b.inputs["Base Color"].links[0].from_socket
    l.new(old, m2.inputs[6]); l.new(line, m2.inputs[7]); l.new(m2.outputs[2], b.inputs["Base Color"])
    lathe("vase", [(0, 0.03), (0.72, 0.03), (0.80, 0.0), (0.86, 0.06), (0.88, 0.22), (1.12, 0.75), (1.42, 1.55), (1.46, 2.15), (1.22, 2.85), (0.72, 3.45), (0.47, 3.95), (0.45, 4.35), (0.58, 4.68), (0.67, 4.78), (0.66, 4.84), (0.58, 4.82), (0.42, 4.5), (0.36, 4.0)], glaze, shape=lambda a, z: 1 + 0.004 * math.sin(z * 9))
    bark = material("bark", (0.16, 0.070, 0.035), 0.55, coat=0.1)
    bump(bark, noise(bark, 9, 5, 0.6), 0.3, 0.02)
    husk = material("husk", (0.10, 0.035, 0.018), 0.4)
    fur = material("catkin", (0.62, 0.62, 0.58), 0.9, sheen=1.0)
    hair = noise(fur, 26, 3, 0.7, (1, 1, 0.3))
    colour_from(fur, ramp(fur, hair, [(0.3, (0.40, 0.40, 0.385)), (0.7, (0.80, 0.80, 0.76))]))
    bump(fur, hair, 0.7, 0.05)
    r = st.random.Random(12)
    for lean, back, top, bend in ((-1.15, -0.25, 7.15, -0.10), (-0.62, 0.2, 7.95, 0.10), (0.02, -0.15, 8.18, -0.12), (0.66, 0.25, 7.55, 0.16), (1.20, -0.2, 6.75, 0.02)):
        pts = [(lean * 0.10, back * 0.2, 3.6)]
        for k in range(1, 7):
            t = k / 6
            pts.append((lean * (0.10 + 0.90 * t ** 1.25) + bend * math.sin(t * 5), back * t, 4.4 + (top - 4.4) * t))
        tube("twig", pts, 0.062, bark, 0.026)
        fine = st.smooth_points(pts, 8)
        side = 1
        i = 15
        while i < len(fine) - 1:
            p, q = Vector(fine[i]), Vector(fine[min(i + 1, len(fine) - 1)])
            d = (q - p).normalized()
            out = Vector((side, r.uniform(-0.8, 0.2), 0)).normalized()
            size = r.uniform(0.85, 1.15) * (1.0 - 0.25 * i / len(fine))
            axis = (d * 0.86 + out * 0.5).normalized()
            c = p + out * 0.06 + axis * 0.20 * size
            o = ball("catkin", 0.115 * size, c, fur, (1, 1, 1.9), 24)
            o.rotation_mode = "QUATERNION"; o.rotation_quaternion = axis.to_track_quat("Z", "Y")
            o = ball("husk", 0.10 * size, p + out * 0.05 + axis * 0.05, husk, (1, 1, 1.15), 16)
            o.rotation_mode = "QUATERNION"; o.rotation_quaternion = axis.to_track_quat("Z", "Y")
            side = -side
            i += r.choice((4, 5, 6))
    return {}


def image_material(name, path, rough=0.4, coat=0.0):
    m = material(name, (1, 1, 1), rough, coat=coat)
    nt, b, n, l = st.nodes(m)
    t = n.new("ShaderNodeTexImage")
    t.image = bpy.data.images.load(str(path))
    t.interpolation = "Cubic"
    l.new(t.outputs[0], b.inputs["Base Color"])
    return m


@ornament("globe", 46, 70)
def globe():
    metal = brass("arm", 0.24, 0.6)
    oak = wood("foot", (0.24, 0.115, 0.05), (0.10, 0.043, 0.018), 0.8, "x")
    R, cz = 1.93, 4.62
    lathe("foot", [(0, 0), (1.25, 0), (1.25, 0), (1.31, 0.06), (1.29, 0.20), (1.12, 0.34), (0.95, 0.40), (0.62, 0.52), (0.36, 0.80), (0.24, 1.10), (0.30, 1.32), (0.42, 1.52), (0.36, 1.74), (0.20, 1.92), (0.0, 1.94)], oak)
    lathe("collar", [(0, 1.90), (0.24, 1.90), (0.24, 1.90), (0.25, 2.04), (0.16, 2.10), (0.11, 2.16), (0.11, 2.42), (0, 2.42)], metal, seg=48)
    o = ball("earth", R, (0, 0, cz), image_material("map", PICTURES / "globe.png", 0.34, 0.45), seg=128)
    tilt = math.radians(-23.4)
    o.matrix_world = Matrix.Translation((0, 0, cz)) @ Matrix.Rotation(-tilt, 4, "Y") @ Matrix.Rotation(math.radians(-104), 4, "Z")
    # The arm runs from pole to pole behind the right side, a flat band.
    Rr = R + 0.17
    verts, faces = [], []
    steps = 72
    for i in range(steps + 1):
        a = math.radians(-12) + math.radians(204) * i / steps      # from the north pole down to the south pole
        ang = math.radians(90 - 23.4) - a
        for dr, dy in ((-0.045, -0.10), (0.045, -0.10), (0.045, 0.10), (-0.045, 0.10)):
            r0 = Rr + dr
            verts.append((r0 * math.cos(ang), dy, cz + r0 * math.sin(ang)))
    for i in range(steps):
        for k in range(4):
            a, b2 = i * 4 + k, i * 4 + (k + 1) % 4
            faces.append((a, b2, b2 + 4, a + 4))
    faces += [(0, 1, 2, 3), (steps * 4 + 3, steps * 4 + 2, steps * 4 + 1, steps * 4)]
    arm = mesh("arm", verts, faces, metal)
    mod = arm.modifiers.new("b", "BEVEL"); mod.width = 0.015; mod.segments = 2; mod.limit_method = "ANGLE"
    axis = Vector((math.cos(math.pi / 2 - math.radians(23.4)), 0, math.sin(math.pi / 2 - math.radians(23.4))))
    for sgn in (1, -1):
        p = Vector((0, 0, cz)) + axis * sgn * (R + 0.18)
        ball("knob", 0.12, p, metal, seg=24)
    return {}


def slab(name, outline, depth, y, mat, bevel=0.06):
    """An outline in x and z, given a depth, its front at y."""
    cu = bpy.data.curves.new(name, "CURVE")
    cu.dimensions = "2D"
    cu.fill_mode = "BOTH"
    cu.extrude = depth / 2 - bevel
    cu.bevel_depth = bevel
    cu.bevel_resolution = 4
    cu.offset = -bevel
    sp = cu.splines.new("POLY")
    sp.points.add(len(outline) - 1)
    for i, (x, z) in enumerate(outline):
        sp.points[i].co = (x, z, 0, 1)
    sp.use_cyclic_u = True
    o = bpy.data.objects.new(name, cu)
    bpy.context.collection.objects.link(o)
    o.rotation_euler = (math.pi / 2, 0, 0)
    o.location = (0, y + depth / 2, 0)
    cu.materials.append(mat)
    return o


def disc(name, radius, x, z, y, mat, seg=96):
    v = [(x, y, z)] + [(x + radius * math.cos(2 * math.pi * i / seg), y, z + radius * math.sin(2 * math.pi * i / seg)) for i in range(seg)]
    o = mesh(name, v, [(0, 1 + i, 1 + (i + 1) % seg) for i in range(seg)], mat)
    layer = o.data.uv_layers.new(name="uv")
    for loop in o.data.loops:
        q = v[loop.vertex_index]
        layer.data[loop.index].uv = ((q[0] - x) / radius / 2 + 0.5, (q[2] - z) / radius / 2 + 0.5)
    return o


@ornament("clock", 44, 50)
def clock():
    nut = wood("walnut", (0.215, 0.098, 0.043), (0.075, 0.031, 0.014), 0.75, "z", 0.5, 0.30)
    metal = brass("bezel", 0.15, 0.4)
    # A round-headed case on a moulded foot.
    cx, cz, r = 0, 2.86, 1.86
    out = [(-r, 0.52), (r, 0.52)] + [(r * math.cos(a), cz + r * math.sin(a)) for a in np.linspace(0, math.pi, 60)]
    slab("case", out, 1.5, -0.75, nut, 0.10)
    box("foot", (4.28, 1.9, 0.26), (0, 0, 0.13), nut, 0.07)
    box("step", (4.02, 1.7, 0.30), (0, 0, 0.38), nut, 0.10)
    face_r = 1.36
    disc("dial", face_r, cx, cz, -0.80, image_material("face", PICTURES / "clock.png", 0.5, 0.0))
    o = lathe("bezel", [(face_r - 0.02, -0.02), (face_r + 0.02, 0.12), (face_r + 0.10, 0.17), (face_r + 0.20, 0.10), (face_r + 0.25, 0.0), (face_r + 0.25, -0.1)], metal)
    o.rotation_euler = (math.pi / 2, 0, 0); o.location = (cx, -0.76, cz)
    c, si = math.cos(st.TILT), math.sin(st.TILT)
    # Where the clients turn the hands: the middle of the dial and its radius.
    y = 25 - ((cz - 2.5) * c - 0.80 * si) * 10      # nearer to us is lower in the picture
    return dict(marks=dict(dial=[22.0, round(y, 2)], radius=round(face_r * 10, 2)))


@ornament("frame", 50, 62)
def frame():
    gilt = material("gilt", (0.78, 0.55, 0.24), 0.30, metal=0.9)
    worn = noise(gilt, 3.0, 8, 0.7)
    colour_from(gilt, ramp(gilt, worn, [(0.32, (0.86, 0.62, 0.28)), (0.62, (0.60, 0.38, 0.15)), (0.80, (0.24, 0.10, 0.05))]))
    rough_from(gilt, worn, 0.22, 0.55)
    W, H = 2.42, 3.03
    lean = math.radians(7)
    prof = [(0.0, 0.28), (0.0, 0.05), (0.05, 0.0), (0.12, 0.02), (0.17, 0.10), (0.27, 0.13), (0.36, 0.09), (0.42, 0.02), (0.47, 0.03), (0.50, 0.10), (0.52, 0.17)]
    fine = prof
    verts, faces = [], []
    for d, y in fine:
        for sx, sz in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
            verts.append((sx * (W - d), y - 0.3, H + sz * (H - d)))
    for i in range(len(fine) - 1):
        for k in range(4):
            a, b2 = i * 4 + k, i * 4 + (k + 1) % 4
            faces.append((a, b2, b2 + 4, a + 4))
    o = mesh("frame", verts, faces, gilt, smooth=False)
    mat_board = material("mount", (0.80, 0.77, 0.70), 0.9)
    parts = [o]
    iw, ih = W - 0.50, H - 0.50
    pw, ph = iw - 0.36, ih - 0.40

    def sheet(nm, w, h, y, m):
        q = mesh(nm, [(-w, y, H - h), (w, y, H - h), (w, y, H + h), (-w, y, H + h)], [(0, 1, 2, 3)], m, smooth=False)
        ly = q.data.uv_layers.new(name="uv")
        for i, c in enumerate(((0, 0), (1, 0), (1, 1), (0, 1))):
            ly.data[i].uv = c
        parts.append(q)
    sheet("mount", iw, ih, -0.13, mat_board)
    sheet("print", pw, ph, -0.135, image_material("print", PICTURES / "print.png", 0.7, 0.55))
    for q in parts:
        q.rotation_euler = (-lean, 0, 0)
    return {}


@ornament("pumpkin", 52, 42)
def pumpkin():
    skin = material("rind", (0.72, 0.23, 0.035), 0.36, coat=0.18, sss=0.12, sss_radius=(0.8, 0.3, 0.1), sss_scale=0.25)
    big, small = noise(skin, 0.9, 7, 0.65), noise(skin, 11, 4, 0.6)
    colour_from(skin, ramp(skin, big, [(0.28, (0.52, 0.125, 0.016)), (0.52, (0.74, 0.225, 0.028)), (0.76, (0.84, 0.36, 0.06))]))
    bump(skin, small, 0.14, 0.02)
    lobes = 11

    def ribs(a, z):
        g = abs(math.sin(lobes * a / 2 + 0.7))
        deep = 1 - abs(z - 1.55) / 3.2
        wob = 1 + 0.018 * math.sin(3 * a + 1) + 0.014 * math.sin(5 * a)
        return wob * (0.875 + 0.125 * g ** 0.42 * (0.55 + 0.45 * deep))
    lathe("rind", [(0.05, 0.22), (0.9, 0.10), (1.75, 0.10), (2.28, 0.62), (2.52, 1.45), (2.40, 2.30), (1.95, 2.88), (1.25, 3.16), (0.62, 3.08), (0.18, 2.88)], skin, seg=lobes * 26, steps=12, shape=ribs)
    stalk = material("stalk", (0.20, 0.19, 0.075), 0.7)
    colour_from(stalk, ramp(stalk, noise(stalk, 5, 5, 0.6, (1, 1, 0.2)), [(0.35, (0.12, 0.115, 0.04)), (0.65, (0.33, 0.28, 0.13))]))
    pts = [Vector(p) for p in ((0, 0, 2.72), (0.0, 0, 3.10), (0.03, 0, 3.45), (0.14, -0.02, 3.80), (0.34, -0.05, 4.05))]
    fine = st.smooth_points(pts, 8)
    v, f = [], []
    seg = 60
    for i, p in enumerate(fine):
        t = i / (len(fine) - 1)
        q = fine[min(i + 1, len(fine) - 1)] - fine[max(i - 1, 0)]
        d = Vector(q).normalized(); u = Vector((0, 1, 0)); w = d.cross(u).normalized()
        rad = 0.44 * (1 - t) ** 2.2 + 0.17 + 0.05 * t ** 3
        for k in range(seg):
            a = 2 * math.pi * k / seg + 0.5 * t
            rr = rad * (1 + 0.16 * math.cos(6 * a))
            v.append(Vector(p) + u * math.cos(a) * rr + w * math.sin(a) * rr)
    for i in range(len(fine) - 1):
        for k in range(seg):
            f.append((i * seg + k, i * seg + (k + 1) % seg, (i + 1) * seg + (k + 1) % seg, (i + 1) * seg + k))
    f.append(tuple(range((len(fine) - 1) * seg, len(fine) * seg)))
    mesh("stalk", v, f, stalk)
    return {}


@ornament("bookend", 28, 74)
def bookend():
    marble = material("marble", (0.02, 0.07, 0.05), 0.12, coat=0.5)
    nt, b, n, l = st.nodes(marble)
    veins = noise(marble, 0.42, 7, 0.55, (1.2, 1, 0.6), 1.1)
    d = n.new("ShaderNodeMath"); d.operation = "SUBTRACT"; l.new(veins, d.inputs[0]); d.inputs[1].default_value = 0.5
    a = n.new("ShaderNodeMath"); a.operation = "ABSOLUTE"; l.new(d.outputs[0], a.inputs[0])
    colour_from(marble, ramp(marble, a.outputs[0], [(0.0, (0.60, 0.66, 0.58)), (0.005, (0.20, 0.30, 0.24)), (0.022, (0.030, 0.095, 0.066)), (0.14, (0.010, 0.040, 0.029))]))
    r = 1.12
    out = [(-r, 0.42), (r, 0.42)] + [(r * math.cos(t), 6.20 + r * math.sin(t)) for t in np.linspace(0, math.pi, 48)]
    slab("block", out, 1.5, -0.75, marble, 0.07)
    metal = brass("foot", 0.20, 0.5)
    box("foot", (2.72, 2.0, 0.20), (0, 0, 0.10), metal, 0.04)
    box("band", (2.36, 1.62, 0.20), (0, 0, 0.32), metal, 0.05)
    return {}


@ornament("bookstack", 64, 44)
def bookstack():
    paper = material("paper", (0.74, 0.65, 0.47), 0.9)
    nt, b, n, l = st.nodes(paper)
    pages = noise(paper, 30, 2, 0.7, (0.02, 0.02, 1.0))
    colour_from(paper, ramp(paper, pages, [(0.36, (0.46, 0.37, 0.235)), (0.60, (0.80, 0.71, 0.53))]))
    bump(paper, pages, 0.35, 0.03)
    gold = material("gold", (0.90, 0.62, 0.25), 0.28, metal=1)

    def cloth(nm, c, dark, leather):
        m = material(nm, c, 0.45 if leather else 0.8, coat=0.15 if leather else 0, sheen=0 if leather else 0.4)
        big = noise(m, 1.8, 7, 0.65)
        colour_from(m, ramp(m, big, [(0.3, dark), (0.7, c)]))
        grain = noise(m, 24 if leather else 46, 3, 0.6)
        bump(m, grain, 0.22, 0.02)
        return m

    def book(z, width, depth, thick, turn, dx, cover, spine_front=True):
        """A closed book lying down; its spine, or the edge of its pages, looks at the camera."""
        t = 0.10
        group = []
        group.append(box("pages", (width - 0.28, depth - 0.30, thick - 2 * t), (0, 0.05, z + thick / 2), paper, 0.01, 1))
        for zz in (z + t / 2, z + thick - t / 2):
            group.append(box("board", (width, depth, t), (0, 0.0, zz), cover, 0.035, 3))
        if spine_front:
            # The rounded back: half an ellipse in cross-section, run along x.
            v, f = [], []
            steps, seg = 40, 24
            bands = [0.16, 0.36, 0.64, 0.84]
            for i in range(steps * 3 + 1):
                x = -width / 2 + width * i / (steps * 3)
                u = i / (steps * 3)
                raised = max(math.exp(-(((u - q) * width / 0.055) ** 2)) for q in bands) * 0.055
                for k in range(seg + 1):
                    a = -math.pi / 2 + math.pi * k / seg
                    v.append((x, -depth / 2 + 0.02 - (0.24 + raised) * math.cos(a), z + thick / 2 + (thick / 2) * math.sin(a)))
            for i in range(steps * 3):
                for k in range(seg):
                    a = i * (seg + 1) + k
                    f.append((a, a + 1, a + seg + 2, a + seg + 1))
            f += [tuple(range(seg + 1)), tuple(range(steps * 3 * (seg + 1), (steps * 3 + 1) * (seg + 1)))]
            group.append(mesh("back", v, f, cover))
            for lo, hi, inset in ((0.42, 0.58, 0.0), (0.20, 0.215, 0), (0.325, 0.34, 0), (0.66, 0.675, 0), (0.785, 0.80, 0)):
                v, f = [], []
                for u in (lo, hi):
                    for k in range(13):
                        a = -0.85 + 1.7 * k / 12
                        if hi - lo > 0.1:
                            a = -0.12 + 0.24 * k / 12
                        v.append((-width / 2 + width * u, -depth / 2 + 0.02 - 0.248 * math.cos(a), z + thick / 2 + (thick / 2 + 0.006) * math.sin(a)))
                f = [(k, k + 1, k + 14, k + 13) for k in range(12)]
                group.append(mesh("gilt", v, f, gold))
        for o in group:
            o.matrix_world = Matrix.Translation((dx, 0, 0)) @ Matrix.Rotation(turn, 4, "Z") @ o.matrix_world

    red = cloth("red", (0.30, 0.040, 0.030), (0.13, 0.014, 0.012), True)
    blue = cloth("blue", (0.050, 0.085, 0.165), (0.022, 0.040, 0.085), False)
    green = cloth("green", (0.070, 0.135, 0.075), (0.028, 0.062, 0.034), True)
    book(0.0, 6.05, 4.2, 1.46, 0.02, 0.0, red)
    book(1.46, 5.45, 3.9, 1.22, -0.05, 0.12, blue, spine_front=False)
    book(2.68, 4.95, 3.5, 1.40, 0.055, -0.22, green)
    return {}



@ornament("cat", 74, 40)
def cat():
    """A ginger cat asleep, curled on its side: a body of soft balls, and its coat hair by hair."""
    mb = bpy.data.metaballs.new("body")
    mb.resolution = 0.10
    mb.render_resolution = 0.07
    mb.threshold = 0.35
    holder = bpy.data.objects.new("body", mb)
    bpy.context.collection.objects.link(holder)

    def blob(x, y, z, rx, ry, rz, stiff=2.2):
        e = mb.elements.new(type="ELLIPSOID")
        e.co = (x, y, z)
        e.radius = 1.0
        e.size_x, e.size_y, e.size_z = rx * 1.30, ry * 1.30, rz * 1.30
        e.stiffness = stiff
    blob(0.45, 0.45, 1.62, 2.30, 1.50, 1.72)        # the back, highest in the middle
    blob(1.70, 0.20, 1.50, 1.60, 1.50, 1.60)        # haunch
    blob(1.95, -0.70, 1.10, 1.20, 0.75, 1.05)       # thigh, folded towards us
    blob(-1.00, 0.15, 1.35, 1.40, 1.25, 1.32)       # shoulder
    blob(-2.02, -0.62, 1.42, 1.08, 0.94, 0.94)      # head
    blob(-2.10, -1.30, 1.04, 0.52, 0.42, 0.36)      # muzzle
    blob(-2.48, -1.02, 1.02, 0.48, 0.44, 0.42)      # cheeks
    blob(-1.62, -1.02, 1.02, 0.48, 0.44, 0.42)
    blob(-1.35, -1.02, 0.40, 1.05, 0.42, 0.34)      # fore paw under the chin
    blob(-2.30, -1.05, 0.38, 0.75, 0.42, 0.32)
    for i in range(17):                             # the tail, around the front to the nose
        t = i / 16
        a = -0.10 - 1.62 * t
        x = 0.62 + 2.72 * math.cos(a) - 0.45 * t
        y = -0.42 + 1.40 * math.sin(a)
        r0 = 0.30 - 0.08 * t
        blob(x, y, 0.36 - 0.03 * t, r0 * 1.15, r0 * 1.15, r0, 3.0)
    bpy.context.view_layer.update()
    dg = bpy.context.evaluated_depsgraph_get()
    me = bpy.data.meshes.new_from_object(holder.evaluated_get(dg))
    bpy.data.objects.remove(holder, do_unlink=True)
    verts = np.empty(len(me.vertices) * 3, np.float64); me.vertices.foreach_get("co", verts); verts = verts.reshape(-1, 3)
    me.calc_loop_triangles()
    tris = np.empty(len(me.loop_triangles) * 3, np.int64); me.loop_triangles.foreach_get("vertices", tris); tris = tris.reshape(-1, 3)
    lowest = verts[:, 2].min()
    verts[:, 2] = np.where(verts[:, 2] < 0.5, (verts[:, 2] - lowest) / (0.5 - lowest) * 0.5, verts[:, 2])

    def front(x, z, near=0.14):
        """How far forward the body reaches at this place in the picture."""
        d = np.hypot(verts[:, 0] - x, verts[:, 2] - z)
        return verts[d < near][:, 1].min()

    def top(x, y, near=0.16):
        d = np.hypot(verts[:, 0] - x, verts[:, 1] - y)
        return verts[d < near][:, 2].max()

    head = np.array([-2.02, -0.62, 1.42])
    nose = np.array([-2.10, front(-2.10, 1.12), 1.12])
    # Ears: two bent triangles, thick at the root.
    ears = []
    for side in (-1, 1):
        bx, by = head[0] + side * 0.60, head[1] - 0.12
        base = np.array([bx, by, top(bx, by) - 0.16])
        tip = base + np.array([side * 0.24, -0.10, 0.98])
        u = np.array([1.0, 0.16 * side, -0.30 * side]); u /= np.linalg.norm(u)
        grid = []
        for i in range(9):
            t = i / 8
            c = base * (1 - t) + tip * t
            half = 0.46 * (1 - t) ** 0.72 + 0.012
            for k in range(9):
                v = k / 8 * 2 - 1
                grid.append(c + u * half * v + np.array([0, 0.24 * (v * v - 0.6) * (1 - 0.5 * t), 0]))
        ears.append(np.array(grid))
    e_tris = np.array([[a, a + 1, a + 10] for i in range(8) for a in range(i * 9, i * 9 + 8)] + [[a, a + 10, a + 9] for i in range(8) for a in range(i * 9, i * 9 + 8)])

    def ground(p):
        """The colour of the coat at a point: cream below, ginger above, darker stripes."""
        x, y, z = p[:, 0], p[:, 1], p[:, 2]
        wob = 0.35 * np.sin(1.7 * z + 0.9 * y) + 0.22 * np.sin(2.9 * z - 1.3 * x) + 0.15 * np.sin(5.1 * y)
        stripe = np.clip(0.5 + 1.5 * np.sin(6.6 * (x + wob) + 0.8 * z), 0, 1) ** 1.3
        d_head = np.linalg.norm(p - head, axis=1)
        on_head = np.clip((1.22 - d_head) / 0.22, 0, 1)
        brow = np.clip(0.5 + 1.6 * np.sin(9.5 * (x - head[0]) + 1.57), 0, 1) * np.clip((z - 1.62) / 0.2, 0, 1)
        stripe = stripe * (1 - on_head) + brow * on_head * 0.8
        light, dark = np.array([0.60, 0.255, 0.075]), np.array([0.215, 0.058, 0.014])
        c = light * (1 - 0.78 * stripe[:, None]) + dark * 0.78 * stripe[:, None]
        cream = np.array([0.80, 0.66, 0.47])
        d_nose = np.linalg.norm((p - np.array([-2.10, -1.60, 0.98])) / np.array([0.66, 0.60, 0.44]), axis=1)
        pale = np.clip(1.25 - d_nose, 0, 1) * 1.6
        pale = np.maximum(pale, np.clip((0.62 - z) / 0.25, 0, 1) * (x < -0.75) * np.clip((-0.55 - y) / 0.2, 0, 1))
        tail_tip = np.clip((0.05 - x) / 0.4, 0, 1) * (z < 0.8) * np.clip((-1.2 - y) / 0.2, 0, 1) * (x > -0.9)
        pale = np.clip(np.maximum(pale, 0.7 * tail_tip), 0, 1)[:, None]
        return c * (1 - pale) + cream * pale

    skin = material("skin", (0.30, 0.13, 0.055), 0.9)
    mesh("skin", verts, [tuple(int(i) for i in t) for t in tris], skin)
    pink = material("ear", (0.55, 0.26, 0.20), 0.7, sss=0.5, sss_radius=(0.8, 0.3, 0.2), sss_scale=0.1)
    for g in ears:
        q = mesh("ear", g, [tuple(int(i) for i in t) for t in e_tris], pink)
        mod = q.modifiers.new("t", "SOLIDIFY"); mod.thickness = 0.05

    r = np.random.default_rng(1887)

    def scatter(v, t, count):
        a, b, c = v[t[:, 0]], v[t[:, 1]], v[t[:, 2]]
        n = np.cross(b - a, c - a)
        area = np.linalg.norm(n, axis=1)
        pick = r.choice(len(t), count, p=area / area.sum())
        q1, q2 = r.random(count), r.random(count)
        k = q1 + q2 > 1
        q1[k], q2[k] = 1 - q1[k], 1 - q2[k]
        p = a[pick] + (b - a)[pick] * q1[:, None] + (c - a)[pick] * q2[:, None]
        return p, n[pick] / (area[pick][:, None] + 1e-12)

    roots, normals = scatter(verts, tris, 95000)
    middle = np.array([0.1, 0.0, 0.9])
    flip = np.einsum("ij,ij->i", normals, roots - middle) < 0
    if flip.mean() > 0.5:
        normals = -normals
    keep = (normals[:, 1] < 0.45) & (roots[:, 2] > 0.02)
    roots, normals = roots[keep], normals[keep]
    d_head = np.linalg.norm(roots - head, axis=1)
    on_head = np.clip((1.30 - d_head) / 0.25, 0, 1)[:, None]
    # The coat lies from the nose backwards over the head, and from the neck to the tail on the body.
    flow = np.array([1.0, 0.0, -0.42]) * (1 - on_head) + (roots - nose) / np.linalg.norm(roots - nose, axis=1)[:, None] * on_head * 1.2
    in_tail = ((roots[:, 2] < 0.78) & (roots[:, 1] < -0.98) & (roots[:, 0] > -0.75))[:, None]
    flow = np.where(in_tail, np.array([-1.0, -0.12, -0.05]), flow)
    flow -= normals * np.einsum("ij,ij->i", flow, normals)[:, None]
    length = 0.40 * (1 - on_head[:, 0]) + 0.17 * on_head[:, 0]
    d_nose = np.linalg.norm(roots - nose, axis=1)
    length = np.where(d_nose < 0.5, 0.07 + 0.12 * d_nose, length)
    length = np.where(in_tail[:, 0], 0.36, length) * r.uniform(0.7, 1.25, len(roots))
    clump = np.sin(roots[:, 0] * 23 + 5 * np.sin(roots[:, 2] * 9)) * np.sin(roots[:, 2] * 19 + 3 * roots[:, 1])
    aim = normals * (0.42 + 0.10 * clump)[:, None] + flow * 0.95 + r.normal(0, 0.13, roots.shape)
    colour = ground(roots) * r.uniform(0.72, 1.28, len(roots))[:, None]

    er, en, ec = [], [], []
    for g in ears:
        p, n = scatter(g, e_tris, 2600)
        n[n[:, 1] > 0] *= -1
        er.append(p); en.append(n)
    er, en = np.concatenate(er), np.concatenate(en)
    # Inside the ear only a few pale hairs from the edge, outside a short coat.
    inner = r.random(len(er)) < 0.30
    up = np.array([0, -0.10, 1.0])
    e_aim = np.where(inner[:, None], up * 0.8 + en * 0.7, up + en * 0.12 * np.where(r.random(len(er)) < 0.5, 1, -1)[:, None]) + r.normal(0, 0.15, er.shape)
    e_len = np.where(inner, 0.24, 0.11) * r.uniform(0.7, 1.2, len(er))
    e_col = np.where(inner[:, None], np.array([0.78, 0.62, 0.45]), np.array([0.50, 0.20, 0.06])) * r.uniform(0.75, 1.2, len(er))[:, None]
    edge = np.abs(((np.arange(len(er))) % 2) * 0)
    keep = inner | (r.random(len(er)) < 0.55)
    er, e_aim, e_len, e_col = er[keep], e_aim[keep], e_len[keep], e_col[keep]
    er = er + np.where(e_len[:, None] < 0.18, 0.05, -0.03) * np.array([0, 1.0, 0])

    roots = np.concatenate([roots, er]); aim = np.concatenate([aim, e_aim]); length = np.concatenate([length, e_len]); colour = np.concatenate([colour, e_col])
    aim /= np.linalg.norm(aim, axis=1)[:, None]
    steps = 5
    count = len(roots)
    pos = np.empty((count, steps, 3))
    for i in range(steps):
        t = i / (steps - 1)
        pos[:, i] = roots + aim * (length * t)[:, None] + np.array([0, 0, -0.20]) * (length * t * t)[:, None]
    pos[..., 2] = np.maximum(pos[..., 2], 0.012)
    hair = bpy.data.hair_curves.new("coat")
    hair.add_curves([steps] * count)
    hair.attributes["position"].data.foreach_set("vector", pos.astype(np.float32).ravel())
    radius = np.tile(np.linspace(0.0135, 0.003, steps), count).astype(np.float32)
    (hair.attributes.get("radius") or hair.attributes.new("radius", "FLOAT", "POINT")).data.foreach_set("value", radius)
    att = hair.attributes.new("tone", "FLOAT_COLOR", "CURVE")
    att.data.foreach_set("color", np.concatenate([np.clip(colour, 0, 1), np.ones((count, 1))], axis=1).astype(np.float32).ravel())
    coat = bpy.data.materials.new("coat")
    nt = coat.node_tree; nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    bs = nt.nodes.new("ShaderNodeBsdfHairPrincipled"); bs.parametrization = "COLOR"
    bs.inputs["Roughness"].default_value = 0.42
    bs.inputs["Radial Roughness"].default_value = 0.55
    at = nt.nodes.new("ShaderNodeAttribute"); at.attribute_name = "tone"
    nt.links.new(at.outputs["Color"], bs.inputs["Color"]); nt.links.new(bs.outputs[0], out.inputs[0])
    hair.materials.append(coat)
    bpy.context.collection.objects.link(bpy.data.objects.new("coat", hair))

    dark = material("lid", (0.045, 0.016, 0.010), 0.5)
    for side in (-1, 1):
        cx = nose[0] + side * 0.40
        pts = []
        for i in range(7):
            t = i / 6 * 2 - 1
            x = cx + side * 0.05 + 0.21 * t
            z = 1.50 - 0.095 * (1 - t * t) + 0.06 * t * side
            pts.append((x, front(x, z, 0.10) - 0.045, z))
        tube("lid", pts, 0.021, dark, 0.012)
    snout = material("nose", (0.50, 0.17, 0.14), 0.35, coat=0.2)
    ball("nose", 0.10, (nose[0], nose[1] - 0.05, nose[2] + 0.03), snout, (1.15, 0.7, 0.75), 24)
    tube("mouth", [(nose[0], nose[1] - 0.06, nose[2] - 0.04), (nose[0], nose[1] - 0.05, nose[2] - 0.12), (nose[0] - 0.08, nose[1] - 0.02, nose[2] - 0.17), (nose[0] - 0.17, nose[1] + 0.05, nose[2] - 0.15)], 0.013, dark)
    tube("mouth", [(nose[0], nose[1] - 0.05, nose[2] - 0.12), (nose[0] + 0.08, nose[1] - 0.02, nose[2] - 0.17), (nose[0] + 0.17, nose[1] + 0.05, nose[2] - 0.15)], 0.013, dark)
    whisker = material("whisker", (0.92, 0.88, 0.80), 0.3)
    for side in (-1, 1):
        for i in range(5):
            y0, z0 = nose[1] + 0.12, nose[2] - 0.06 + 0.035 * i
            L = 0.85 + 0.12 * (i % 3)
            pts = [(nose[0] + side * 0.20, y0, z0), (nose[0] + side * (0.20 + L * 0.5), y0 - 0.12, z0 + 0.05 * (i - 2)), (nose[0] + side * (0.20 + L), y0 - 0.02, z0 + 0.10 * (i - 2) - 0.10)]
            tube("whisker", pts, 0.006, whisker, 0.002)
    return {}



def glass(name, tint=(1, 1, 1), ior=1.45, rough=0.0):
    m = material(name, tint, rough, ior=ior)
    m.node_tree.nodes["Principled BSDF"].inputs["Transmission Weight"].default_value = 1
    return m


@ornament("hourglass", 26, 50)
def hourglass():
    nut = wood("nut", (0.235, 0.105, 0.045), (0.085, 0.035, 0.015), 1.0, "x", 0.5, 0.3)
    metal = brass("posts", 0.2, 0.4)
    for z in (0.0, 4.62):
        lathe("plate", [(0, z), (1.14, z), (1.14, z), (1.22, z + 0.07), (1.22, z + 0.22), (1.14, z + 0.30), (1.05, z + 0.34), (0, z + 0.34)], nut)
    for a in (-2.45, -0.70, 1.57):
        x, y = 1.0 * math.cos(a), 1.0 * math.sin(a)
        o = lathe("post", [(0.075, 0.3), (0.075, 0.55), (0.12, 0.65), (0.075, 0.75), (0.06, 1.6), (0.10, 2.40), (0.13, 2.48), (0.10, 2.56), (0.06, 3.4), (0.075, 4.2), (0.12, 4.3), (0.075, 4.4), (0.075, 4.65)], metal, seg=32)
        o.location = (x, y, 0)
    clear = glass("clear")
    prof = [(0.30, 0.34), (0.62, 0.48), (0.80, 0.95), (0.79, 1.45), (0.52, 2.02), (0.16, 2.36), (0.085, 2.48), (0.16, 2.60), (0.52, 2.94), (0.79, 3.51), (0.80, 4.01), (0.62, 4.48), (0.30, 4.62)]
    o = lathe("bulbs", prof, clear, steps=14)
    mod = o.modifiers.new("t", "SOLIDIFY"); mod.thickness = 0.035
    sand = material("sand", (0.66, 0.42, 0.20), 0.95)
    g = noise(sand, 60, 3, 0.7)
    colour_from(sand, ramp(sand, g, [(0.35, (0.46, 0.27, 0.12)), (0.65, (0.80, 0.56, 0.30))]))
    bump(sand, g, 0.5, 0.02)
    lathe("heap", [(0, 0.40), (0.58, 0.50), (0.755, 0.95), (0.755, 1.02), (0.755, 1.02), (0.45, 1.26), (0.12, 1.47), (0, 1.49)], sand, steps=10)
    lathe("rest", [(0, 2.50), (0.05, 2.54), (0.13, 2.62), (0.49, 2.96), (0.66, 3.22), (0.66, 3.22), (0.35, 3.10), (0.08, 2.93), (0, 2.92)], sand, steps=10)
    c = math.cos(st.TILT)
    return dict(marks=dict(sand=[13.0, round(25 - (2.48 - 2.5) * c * 10, 2), round(25 - (1.49 - 2.5) * c * 10, 2)]))


@ornament("glasses", 48, 22)
def glasses():
    shell = material("tortoise", (0.30, 0.11, 0.03), 0.10, coat=0.8, sss=0.35, sss_radius=(0.5, 0.2, 0.05), sss_scale=0.1)
    colour_from(shell, ramp(shell, noise(shell, 2.6, 4, 0.55, distortion=1.5), [(0.36, (0.020, 0.007, 0.003)), (0.48, (0.14, 0.045, 0.012)), (0.60, (0.50, 0.20, 0.045)), (0.75, (0.62, 0.30, 0.08))]))
    metal = brass("hinge", 0.2, 0.3)
    # Thin lenses: they show what is behind them and only shine a little.
    lens = glass("lens", (0.98, 1.0, 0.99), 1.03)
    lens.node_tree.nodes["Principled BSDF"].inputs["Coat Weight"].default_value = 0.55
    parts = []
    r = 0.93
    for s in (-1, 1):
        ring = []
        for i in range(25):
            a = 2 * math.pi * i / 24
            ring.append((s * 1.24 + r * 1.06 * math.cos(a), 0.05 * math.cos(a) ** 2, 1.06 + r * math.sin(a)))
        parts.append(tube("rim", ring, 0.125, shell, 0.125))
        d = lathe("lens", [(0, 0.035), (0.5, 0.045), (r - 0.02, 0.0), (r - 0.02, 0.0), (0.5, -0.02), (0, -0.03)], lens, seg=64)
        d.rotation_euler = (math.pi / 2, 0, 0); d.location = (s * 1.24, 0.02, 1.06); d.scale = (1.06, 1, 1)
        parts.append(d)
        parts.append(box("hinge", (0.10, 0.22, 0.16), (s * 2.27, 0.14, 1.42), metal, 0.02, 2))
        # The arms are folded: they cross behind the lenses.
        arm = [(s * 2.27, 0.22, 1.42), (s * 1.6, 0.40 + 0.10 * (s > 0), 1.40), (s * 0.2, 0.48 + 0.12 * (s > 0), 1.33), (-s * 1.1, 0.46 + 0.12 * (s > 0), 1.20), (-s * 1.75, 0.42 + 0.12 * (s > 0), 0.86), (-s * 1.98, 0.40 + 0.12 * (s > 0), 0.42)]
        o = tube("arm", arm, 0.085, shell, 0.10); o.scale = (1, 0.7, 1.0)
        parts.append(o)
    parts.append(tube("bridge", [(-0.36, 0.0, 1.30), (-0.2, -0.04, 1.46), (0.2, -0.04, 1.46), (0.36, 0.0, 1.30)], 0.115, shell, 0.115))
    turn = Matrix.Translation((0, 0, 0.04)) @ Matrix.Rotation(math.radians(-10), 4, "X") @ Matrix.Rotation(math.radians(5), 4, "Z")
    bpy.context.view_layer.update()
    for o in parts:
        o.matrix_world = turn @ o.matrix_world
    return {}


@ornament("cardbox", 54, 38)
def cardbox():
    oak = wood("oak", (0.42, 0.225, 0.095), (0.22, 0.10, 0.038), 0.8, "x", 0.3, 0.4)
    end = wood("end", (0.34, 0.175, 0.072), (0.17, 0.075, 0.028), 1.4, "z", 0.3, 0.4)
    metal = brass("pull", 0.22, 0.6)
    W, D, H = 5.1, 2.9, 2.35
    box("front", (W, 0.22, H), (0, -D / 2, H / 2 + 0.06), oak, 0.05)
    box("back", (W, 0.22, H + 0.3), (0, D / 2, H / 2 + 0.21), oak, 0.05)
    for s in (-1, 1):
        box("side", (0.22, D, H), (s * (W / 2 - 0.11), 0, H / 2 + 0.06), end, 0.04)
        for k in range(4):          # dovetails show their ends on the front
            box("tail", (0.20, 0.03, 0.30), (s * (W / 2 - 0.12), -D / 2 - 0.105, 0.42 + k * 0.56), end, 0.012, 1)
    box("base", (W + 0.26, D + 0.26, 0.16), (0, 0, 0.08), oak, 0.05)
    card = material("card", (0.80, 0.72, 0.55), 0.9)
    colour_from(card, ramp(card, noise(card, 1.2, 4, 0.6), [(0.3, (0.72, 0.62, 0.44)), (0.7, (0.86, 0.79, 0.62))]))
    tabs = [material("tab" + str(i), c, 0.8) for i, c in enumerate(((0.55, 0.16, 0.10), (0.13, 0.24, 0.30), (0.62, 0.42, 0.13), (0.20, 0.28, 0.14)))]
    r = st.random.Random(6)
    y = -D / 2 + 0.25
    i = 0
    while y < D / 2 - 0.25:
        divider = i % 6 == 3
        h = H + (0.62 if divider else r.uniform(0.18, 0.40))
        lean = r.uniform(-0.015, 0.03)
        box("card", (W - 0.56, 0.022, h), (r.uniform(-0.02, 0.02), y + lean, h / 2 + 0.16), card, 0.0, rot=(-0.05, r.uniform(-0.006, 0.006), 0))
        if divider:
            k = (i // 6) % 4
            box("tab", (0.92, 0.030, 0.40), (-1.62 + 1.08 * k, y + lean - 0.03 + 0.05 * 1.3, h + 0.28), tabs[k], 0.015, 2, rot=(-0.05, 0, 0))
        y += r.uniform(0.045, 0.085)
        i += 1
    # The label holder, with a shelfmark in it, and a small pull below.
    zc, yy = 1.52, -D / 2 - 0.13
    for sx, sz, w, h in ((0, 0.36, 1.62, 0.10), (0, -0.36, 1.62, 0.10), (-0.78, 0, 0.10, 0.80), (0.78, 0, 0.10, 0.80)):
        box("holder", (w, 0.07, h), (sx, yy, zc + sz), metal, 0.025, 2)
    q = mesh("label", [(-0.74, yy + 0.015, zc - 0.33), (0.74, yy + 0.015, zc - 0.33), (0.74, yy + 0.015, zc + 0.33), (-0.74, yy + 0.015, zc + 0.33)], [(0, 1, 2, 3)], image_material("label", PICTURES / "label.png", 0.8), smooth=False)
    ly = q.data.uv_layers.new(name="uv")
    for k, c in enumerate(((0, 0), (1, 0), (1, 1), (0, 1))):
        ly.data[k].uv = c
    o = lathe("knob", [(0.0, 0.0), (0.20, 0.0), (0.20, 0.03), (0.09, 0.08), (0.08, 0.16), (0.19, 0.24), (0.20, 0.31), (0.12, 0.37), (0, 0.38)], metal, seg=48)
    o.rotation_euler = (math.pi / 2, 0, 0); o.location = (0, -D / 2 - 0.10, 0.66)
    return {}


@ornament("computer", 58, 54, self_light=True)
def computer():
    plastic = material("plastic", (0.62, 0.55, 0.42), 0.5, coat=0.05)
    aged = noise(plastic, 0.8, 6, 0.6)
    colour_from(plastic, ramp(plastic, aged, [(0.3, (0.56, 0.48, 0.35)), (0.7, (0.68, 0.61, 0.47))]))
    bump(plastic, noise(plastic, 60, 2, 0.5), 0.10, 0.01)
    dark = material("bezel", (0.030, 0.028, 0.026), 0.45)
    grey = material("grey", (0.20, 0.185, 0.165), 0.6)
    # The case: a deep box with soft corners and a face that leans back a little.
    body = box("case", (5.0, 3.6, 4.15), (0, 0.35, 2.92), plastic, 0.30, 8)
    box("hood", (5.28, 0.62, 4.40), (0, -1.42, 2.95), plastic, 0.24, 8)
    box("well", (4.34, 0.20, 3.42), (0, -1.68, 3.12), dark, 0.22, 6)
    box("neck", (2.6, 2.2, 0.42), (0, 0.2, 0.72), grey, 0.10)
    box("foot", (4.3, 3.0, 0.26), (0, 0.1, 0.40), plastic, 0.10)
    for k in range(9):
        box("vent", (0.13, 0.05, 0.36), (-1.9 + 0.22 * k, -1.745, 1.06), dark, 0.02, 1)
    # A bulging tube.
    glow = bpy.data.materials.new("screen")
    nt = glow.node_tree
    b = nt.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (0.010, 0.016, 0.012, 1)
    b.inputs["Roughness"].default_value = 0.10
    b.inputs["Coat Weight"].default_value = 0.6
    t = nt.nodes.new("ShaderNodeTexImage"); t.image = bpy.data.images.load(str(PICTURES / "screen.png")); t.interpolation = "Cubic"
    nt.links.new(t.outputs[0], b.inputs["Emission Color"])
    b.inputs["Emission Strength"].default_value = 0
    sw, sh, nx, nz = 3.86, 2.94, 48, 36
    verts, faces, uv = [], [], []
    for j in range(nz + 1):
        for i in range(nx + 1):
            u, v = i / nx * 2 - 1, j / nz * 2 - 1
            # Round corners: pull the edge in where both are large.
            k = 1 - 0.055 * (abs(u) ** 5 * abs(v) ** 5)
            x, z = u * sw / 2 * k, v * sh / 2 * k
            verts.append((x, -1.80 - 0.20 * (1 - u * u) * (1 - v * v) ** 0.9 if abs(v) < 1 else -1.80, 3.12 + z)); uv.append((i / nx, j / nz))
    for j in range(nz):
        for i in range(nx):
            a = j * (nx + 1) + i
            faces.append((a, a + 1, a + nx + 2, a + nx + 1))
    q = mesh("tube", verts, faces, glow)
    ly = q.data.uv_layers.new(name="uv")
    for loop in q.data.loops:
        ly.data[loop.index].uv = uv[loop.vertex_index]
    led = material("led", (0.02, 0.10, 0.03), 0.3)
    ball("led", 0.055, (2.05, -1.74, 1.06), led, seg=16)
    # The keyboard, in front of the foot.
    box("board", (5.5, 1.55, 0.26), (0, -2.55, 0.15), plastic, 0.08, 4, rot=(0.07, 0, 0))
    key, dkey = material("key", (0.70, 0.64, 0.52), 0.5), material("dkey", (0.26, 0.235, 0.21), 0.5)
    for row in range(4):
        n = 15 - (row == 3) * 6
        for k in range(n):
            w = 0.30 if row < 3 else (0.30 if k not in (4,) else 1.9)
            x = -2.38 + 0.34 * k if row < 3 else -2.38 + 0.34 * k + (1.62 if k > 4 else 0.80 if k == 4 else 0)
            side = k in (0, n - 1) or (row == 0 and k > 11)
            box("key", (w, 0.26, 0.14), (x, -2.02 - 0.345 * row, 0.335 - 0.024 * row), dkey if side else key, 0.035, 2, rot=(0.07, 0, 0))
    c = math.cos(st.TILT)
    # The place after the last prompt, for the cursor that blinks.
    cx, cz = (150 / 960 - 0.5) * sw, 3.12 + (0.5 - (62 + 5 * 98 + 48) / 720) * sh
    si = math.sin(st.TILT)
    return dict(marks=dict(cursor=[round(29 + cx * 10 + 0.45, 2), round(27 - ((cz - 2.7) * c - 1.9 * si) * 10 - 1.4, 2), 1.7, 2.9], screen=[29.0, round(27 - ((3.12 - 2.7) * c - 1.95 * si) * 10, 2)]),
                switch=lambda on: setattr(b.inputs["Emission Strength"], "default_value", 3.2 if on else 0.0),
                light=[("POINT", (0, -3.4, 3.1), 14, 0.9)], glow=(0.42, 1.0, 0.52))


@ornament("crane", 44, 38)
def crane():
    paper = image_material("page", PICTURES / "page.png", 0.85)
    faces = []

    def tri(a, b, c, uva=(0, 0), uvb=(1, 0), uvc=(0.5, 1)):
        faces.append(((a, b, c), (uva, uvb, uvc)))

    def both(a, b, c, *uv):
        """The same fold on both sides of the bird."""
        tri(a, b, c, *uv)
        tri(*[(p[0], -p[1], p[2]) for p in (a, c, b)], *([uv[0], uv[2], uv[1]] if uv else []))
    keel_a, keel_b, low = (-0.95, 0, 0.42), (0.95, 0, 0.42), (0.0, 0, 0.0)
    hip_a, hip_b, back = (-0.42, -0.40, 0.78), (0.42, -0.40, 0.78), (0, -0.10, 1.42)
    both(low, keel_b, hip_b, (0.5, 0), (0.9, 0.1), (0.7, 0.4)); both(low, hip_b, hip_a, (0.5, 0), (0.7, 0.4), (0.3, 0.4)); both(low, hip_a, keel_a, (0.5, 0), (0.3, 0.4), (0.1, 0.1))
    both(hip_a, hip_b, back, (0.3, 0.4), (0.7, 0.4), (0.5, 0.8))
    both(keel_b, (0.40, -0.06, 1.18), hip_b, (0.9, 0.1), (0.7, 0.7), (0.7, 0.4)); both(keel_a, hip_a, (-0.40, -0.06, 1.18), (0.1, 0.1), (0.3, 0.4), (0.3, 0.7))
    # Neck and head, tail.
    top, bend = (1.98, 0, 2.78), (2.52, 0, 2.24)
    both(keel_b, (1.02, -0.13, 1.42), (0.42, -0.05, 1.12), (0.9, 0.1), (0.8, 0.5), (0.7, 0.6)); both(keel_b, top, (1.02, -0.13, 1.42), (0.9, 0.1), (0.95, 1), (0.8, 0.5)); both((0.42, -0.05, 1.12), (1.02, -0.13, 1.42), top, (0.7, 0.6), (0.8, 0.5), (0.95, 1))
    both(top, bend, (1.80, -0.09, 2.40), (0.95, 1), (1, 0.8), (0.88, 0.85))
    tail = (-2.15, 0, 2.95)
    both(keel_a, (-0.42, -0.05, 1.12), (-1.05, -0.12, 1.46), (0.1, 0.1), (0.3, 0.6), (0.2, 0.5)); both(keel_a, (-1.05, -0.12, 1.46), tail, (0.1, 0.1), (0.2, 0.5), (0.05, 1)); both((-0.42, -0.05, 1.12), tail, (-1.05, -0.12, 1.46), (0.3, 0.6), (0.05, 1), (0.2, 0.5))
    # Wings: each a sheet with one crease, held up and out.
    for s in (-1, 1):
        r0, r1, mid = (-0.72, s * 0.16, 1.10), (0.72, s * 0.16, 1.10), (0.02, s * 0.62, 1.52)
        tip = (-0.30, s * 2.25, 2.95)
        lead, trail = (0.62, s * 1.15, 1.94), (-0.86, s * 1.20, 1.98)
        for t in ((r1, lead, mid), (lead, tip, mid), (tip, trail, mid), (trail, r0, mid), (r0, r1, mid)):
            tri(*t, *[((p[0] + 1) / 2 * 0.8, abs(p[1]) / 2.3) for p in t])
    verts, fs, uvs = [], [], []
    for pts, uv in faces:
        fs.append(tuple(range(len(verts), len(verts) + 3))); verts += pts; uvs += uv
    o = mesh("crane", verts, fs, paper, smooth=False)
    ly = o.data.uv_layers.new(name="uv")
    for loop in o.data.loops:
        u, v = uvs[loop.vertex_index]
        ly.data[loop.index].uv = (u * 0.42 + 0.1, v * 0.42 + 0.1)
    mod = o.modifiers.new("t", "SOLIDIFY"); mod.thickness = 0.022
    o.rotation_euler = (0, 0, math.radians(-33))
    o.location = (-0.12, 0, 0.02)
    return {}


@ornament("crystal", 42, 34)
def crystal():
    rock = material("rock", (0.20, 0.17, 0.16), 0.9)
    n1 = noise(rock, 2.2, 8, 0.7)
    colour_from(rock, ramp(rock, n1, [(0.3, (0.075, 0.060, 0.056)), (0.55, (0.23, 0.195, 0.175)), (0.75, (0.40, 0.355, 0.32))]))
    bump(rock, n1, 0.9, 0.12)
    r = st.random.Random(11)

    def rough(a, z):
        return 1 + 0.07 * math.sin(3 * a + 1) + 0.05 * math.sin(7 * a + 2 * z) + 0.03 * math.sin(13 * a - 5 * z)
    o = lathe("rock", [(0, 0), (1.55, 0.0), (1.92, 0.12), (1.98, 0.42), (1.70, 0.80), (1.1, 0.98), (0, 1.02)], rock, seg=160, shape=rough)
    o.scale = (1, 0.72, 1)
    gem = material("amethyst", (0.42, 0.13, 0.72), 0.035, ior=1.54)
    b = gem.node_tree.nodes["Principled BSDF"]
    b.inputs["Transmission Weight"].default_value = 0.72
    b.inputs["Coat Weight"].default_value = 0.4
    haze = noise(gem, 1.6, 5, 0.6)
    colour_from(gem, ramp(gem, haze, [(0.30, (0.20, 0.035, 0.46)), (0.55, (0.48, 0.17, 0.80)), (0.78, (0.80, 0.62, 0.95))]))
    points = [(0.05, 0.0, 2.45, 0.42, 0.02, 0.02), (-0.62, -0.18, 1.85, 0.33, -0.30, -0.05), (0.72, -0.12, 1.95, 0.35, 0.30, -0.06), (-1.12, 0.05, 1.25, 0.27, -0.58, 0.0), (1.20, 0.08, 1.30, 0.28, 0.56, 0.0), (0.30, -0.52, 1.35, 0.29, 0.14, -0.40), (-0.28, -0.55, 1.20, 0.26, -0.12, -0.42), (0.98, -0.50, 0.90, 0.22, 0.42, -0.45), (-0.95, -0.48, 0.88, 0.22, -0.46, -0.42), (-0.30, 0.42, 1.95, 0.30, -0.12, 0.25), (0.48, 0.40, 1.70, 0.28, 0.20, 0.28), (1.50, -0.18, 0.75, 0.18, 0.85, -0.15), (-1.48, -0.15, 0.72, 0.18, -0.85, -0.12), (0.02, -0.80, 0.70, 0.18, 0.03, -0.75)]
    for x, y, length, rad, lx, ly in points:
        d = Vector((lx, ly, 1)).normalized()
        turn = r.uniform(0, math.pi / 3)
        verts = []
        for z, k in ((-0.1, 1.0), (length - rad * 1.35, 0.94)):
            for i in range(6):
                a = turn + i * math.pi / 3
                verts.append((rad * k * math.cos(a), rad * k * math.sin(a), z + (0.10 * rad * math.sin(2 * a) if z > 0 else 0)))
        verts.append((rad * 0.12 * r.uniform(-1, 1), rad * 0.12 * r.uniform(-1, 1), length))
        fs = [(i, (i + 1) % 6, 6 + (i + 1) % 6, 6 + i) for i in range(6)] + [(6 + i, 6 + (i + 1) % 6, 12) for i in range(6)] + [tuple(range(5, -1, -1))]
        o = mesh("point", verts, fs, gem, smooth=False)
        o.matrix_world = Matrix.Translation((x, y, 0.72 - 0.10 * abs(x))) @ d.to_track_quat("Z", "Y").to_matrix().to_4x4()
        mod = o.modifiers.new("b", "BEVEL"); mod.width = 0.012; mod.segments = 1
    return {}


# --- rendering ---------------------------------------------------------------------------

def render(name, out, samples, density=4, margin=6):
    spec = ORNAMENTS[name]
    w, h = spec["width"] / 10, spec["height"] / 10
    s = st.reset()
    extra = spec["build"]() or {}
    st.floor()
    s.cycles.samples = samples
    # A margin around the box, so that nothing is cut before it is measured.
    m = margin / 10
    full_w, full_h = w + 2 * m, h + 2 * m
    st.camera(full_w, full_h, h / 2, round(full_w * 10 * density), round(full_h * 10 * density))
    passes = ["room", "left", "right", "back"] + (["self"] if spec.get("self_light") else [])
    for which in passes:
        if which == "self":
            st.room_world(on=False)
            lamps = [st.lamp("own", kind, loc, power, extra.get("glow", (1.0, 0.72, 0.42)), size) for kind, loc, power, size in extra["light"]]
        else:
            lamps = st.light_for(which, w, h)
        if "switch" in extra:
            extra["switch"](which == "self")
        s.render.filepath = str(out / f"{name}-{which}.png")
        bpy.ops.render.render(write_still=True)
        for o in lamps:
            bpy.data.objects.remove(o, do_unlink=True)
    info = dict(width=spec["width"], height=spec["height"], density=density, margin=margin, passes=passes)
    c, si = math.cos(st.TILT), math.sin(st.TILT)
    for key in ("flame", "steam", "bulb"):
        if key in extra:
            x, z = extra[key]
            info[key] = [round((x + w / 2) * 10, 2), round((h / 2 - (z - h / 2) * c) * 10, 2)]
    if "marks" in extra:
        info["marks"] = extra["marks"]
    (out / f"{name}.json").write_text(json.dumps(info))


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    p.add_argument("--pictures", required=True, help="where pictures.py wrote globe.png, clock.png and print.png")
    p.add_argument("--only", default="")
    p.add_argument("--samples", type=int, default=160)
    p.add_argument("--density", type=float, default=4)
    a = p.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else sys.argv[1:])
    global PICTURES
    PICTURES = Path(a.pictures).resolve()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    for name in (a.only.split(",") if a.only else ORNAMENTS):
        render(name, out, a.samples, a.density)
        print("rendered", name, flush=True)


if __name__ == "__main__":
    main()
