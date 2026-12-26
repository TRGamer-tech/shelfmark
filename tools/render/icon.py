#!/usr/bin/env python3
"""The icon of the app: three real books on a shelf, the middle one with a library label on its spine.

    python3 tools/render/icon.py --out /some/folder [--size 1620] [--samples 400]

Writes three pictures of the whole 108 by 108 dp of an adaptive icon, of which a phone shows the
middle 72: icon-back.png (wall, board and the shadows on them), icon-books.png (the books alone, on
nothing) and icon.png (both together). With --wide it is one picture instead, wide.png, 1024 by 500:
the same books on the right of a longer board, with room for the name on the wall beside them, for
Google Play. tools/render/pack_icon.py makes the files of the app, the website and the store from
them. One Blender unit is 10 dp.
"""

import argparse
import math
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix, Vector
from PIL import Image, ImageDraw, ImageFont

import make_spines
import studio as st

HERE = Path(__file__).resolve().parent
RES = HERE.parent.parent / "app/src/main/res"
BOARD_TOP = -2.12       # the books stand here, 0 is the middle of the icon
BOARD_THICK = 1.62      # so thick that its lower edge lies outside of what a phone shows
OAK = (206, 146, 88)     # the colour of the wood, between the light and the dark shelves


# --- pictures for the materials ------------------------------------------------------------

def picture(name, array, colour=False):
    """A numpy picture (rows from the top, 0 to 1) as an image of Blender."""
    a = np.asarray(array, np.float32)
    if a.ndim == 2:
        a = np.repeat(a[..., None], 3, -1)
    if a.shape[-1] == 3:
        a = np.concatenate([a, np.ones(a.shape[:2] + (1,), np.float32)], -1)
    h, w = a.shape[:2]
    im = bpy.data.images.new(name, w, h, alpha=True, float_buffer=not colour)
    im.colorspace_settings.name = "sRGB" if colour else "Non-Color"
    im.pixels.foreach_set(a[::-1].ravel())
    im.pack()
    return im


def textured(m, image, scale, coords="UV", rotation=0.0):
    nt, _, n, l = st.nodes(m)
    tc, mp, t = n.new("ShaderNodeTexCoord"), n.new("ShaderNodeMapping"), n.new("ShaderNodeTexImage")
    mp.inputs["Scale"].default_value = (scale[0], scale[1], 1)
    mp.inputs["Rotation"].default_value = (0, 0, rotation)
    t.image = image
    t.interpolation = "Cubic"
    l.new(tc.outputs[coords], mp.inputs[0])
    l.new(mp.outputs[0], t.inputs["Vector"])
    return t


def mixed(m, a, b, share, kind="MULTIPLY"):
    nt, _, n, l = st.nodes(m)
    k = n.new("ShaderNodeMix")
    k.data_type, k.blend_type = "RGBA", kind
    k.inputs[0].default_value = share
    for socket, value in ((k.inputs[6], a), (k.inputs[7], b)):
        if hasattr(value, "links"):
            l.new(value, socket)
        else:
            socket.default_value = (*value, 1)
    return k.outputs[2]


def cloth(name, colour, height):
    """Book cloth: a weave one can count, rubbed paler where hands have been."""
    m = st.material(name, colour, 0.86, sheen=0.25)
    weave = textured(m, height, (1 / 2.0, 1 / 2.0))
    worn = st.noise(m, 0.9, 7, 0.68)
    tint = st.ramp(m, worn, [(0.30, tuple(c * 0.86 for c in colour)), (0.62, colour), (0.80, tuple(min(1, c * 1.12 + 0.015) for c in colour))])
    st.colour_from(m, mixed(m, tint, weave.outputs[0], 0.34))
    st.bump(m, weave.outputs[0], 0.55, 0.012)
    return m


def leather(name, colour, height, dark):
    m = st.material(name, colour, 0.42, coat=0.12)
    grain = textured(m, height, (1 / 1.5, 1 / 1.5))
    cloud = st.noise(m, 0.8, 7, 0.65)
    tint = st.ramp(m, cloud, [(0.28, dark), (0.55, colour), (0.80, tuple(min(1, c * 1.25 + 0.01) for c in colour))])
    st.colour_from(m, mixed(m, tint, grain.outputs[0], 0.45))
    st.rough_from(m, grain.outputs[0], 0.62, 0.34)
    st.bump(m, grain.outputs[0], 0.60, 0.016)
    return m


def gold():
    m = st.material("gold", (0.95, 0.66, 0.26), 0.30, metal=0.72)
    rub = st.noise(m, 7.0, 8, 0.7)
    st.colour_from(m, st.ramp(m, rub, [(0.35, (1.0, 0.74, 0.32)), (0.76, (0.78, 0.50, 0.17))]))
    st.rough_from(m, rub, 0.24, 0.46)
    st.bump(m, rub, 0.10, 0.006)
    return m


def pages():
    m = st.material("pages", (0.80, 0.70, 0.50), 0.92)
    leaves = st.noise(m, 26, 3, 0.55, (3.4, 0.05, 0.05))
    st.colour_from(m, st.ramp(m, leaves, [(0.36, (0.46, 0.36, 0.21)), (0.48, (0.80, 0.70, 0.50)), (0.70, (0.88, 0.80, 0.62))]))
    st.bump(m, leaves, 0.8, 0.02)
    return m


def oak(colour, normal):
    """The board, from the timber of the shelves themselves."""
    m = st.material("oak", (0.5, 0.3, 0.14), 0.46, coat=0.16)
    nt, b, n, l = st.nodes(m)
    st.colour_from(m, textured(m, colour, (1, 1)).outputs[0])
    nm = textured(m, normal, (1, 1))
    k = n.new("ShaderNodeNormalMap")
    k.inputs["Strength"].default_value = 1.0
    l.new(nm.outputs[0], k.inputs["Color"])
    l.new(k.outputs[0], b.inputs["Normal"])
    return m


# --- a book --------------------------------------------------------------------------------

class Spine:
    """The round back of a book [w] wide and [h] high: a place on it is (u, z), u from -1 to 1 across."""

    def __init__(self, w, h, bulge=0.30, bands=(), band_high=0.085):
        self.w, self.h, self.bulge, self.bands, self.band_high = w, h, bulge, bands, band_high
        self.t = math.radians(66)

    def lift(self, u, z):
        """How far the surface stands out beyond the plain arc: raised bands, the joints, the rolled ends."""
        out = 0.0
        for at in self.bands:
            d = (z - at) / 0.085
            out += self.band_high * math.exp(-d ** 4) * (1 - abs(u) ** 6)
        out -= 0.055 * math.exp(-((abs(u) - 0.93) / 0.045) ** 2)
        for end in (z, self.h - z):
            if end < 0.09:
                out -= 0.09 * (1 - math.sqrt(max(0.0, 1 - (1 - end / 0.09) ** 2)))
        return out

    def at(self, u, z, off=0.0):
        a = u * self.t
        nx, ny = math.sin(a), -math.cos(a)
        x = self.w / 2 * math.sin(a) / math.sin(self.t)
        y = -self.bulge * (math.cos(a) - math.cos(self.t)) / (1 - math.cos(self.t))
        o = self.lift(u, z) + off
        return Vector((x + nx * o, y + ny * o, z))

    def sheet(self, name, mat, u0=-1.0, u1=1.0, z0=0.0, z1=None, off=0.0, nu=72, nz=260, edge=0.0):
        """A piece of the surface as a mesh with its own measure as UV: 1 is a unit."""
        z1 = self.h if z1 is None else z1
        verts, uvs = [], []
        for j in range(nz + 1):
            z = z0 + (z1 - z0) * j / nz
            for i in range(nu + 1):
                u = u0 + (u1 - u0) * i / nu
                near = min(i, nu - i, 10 ** 6) / nu * (u1 - u0) * self.w / 2, min(j, nz - j) / nz * (z1 - z0)
                verts.append(self.at(u, z, off if not edge or min(near) > 0 else off - edge))
                uvs.append((u * self.t * self.w / 2 / math.sin(self.t), z))
        faces = [(j * (nu + 1) + i, j * (nu + 1) + i + 1, (j + 1) * (nu + 1) + i + 1, (j + 1) * (nu + 1) + i) for j in range(nz) for i in range(nu)]
        o = st.mesh(name, verts, faces, mat)
        layer = o.data.uv_layers.new(name="UVMap")
        for poly in o.data.polygons:
            for loop in poly.loop_indices:
                layer.data[loop].uv = uvs[o.data.loops[loop].vertex_index]
        return o


def board_uv(o):
    """Lays the cover's UV flat on its sides: y and z in units."""
    layer = o.data.uv_layers.active or o.data.uv_layers.new(name="UVMap")
    for poly in o.data.polygons:
        for loop in poly.loop_indices:
            v = o.data.vertices[o.data.loops[loop].vertex_index].co
            layer.data[loop].uv = (v.y + v.x, v.z)


def book(name, x, w, h, mat, paper, depth=3.0, lean=0.0, bands=(), lines=(), foil=None, bulge=0.30, thick=0.12):
    """Stands a book with its spine to the camera, its lower left corner at x. Leans to the left by [lean]."""
    parts = []
    s = Spine(w, h, bulge, bands)
    parts.append(s.sheet(f"{name}-spine", mat))
    for side in (-1, 1):
        o = st.box(f"{name}-cover", (thick, depth, h), (side * (w / 2 - thick / 2), depth / 2 + 0.02, h / 2), mat, 0.035, 5)
        board_uv(o)
        parts.append(o)
    parts.append(st.box(f"{name}-pages", (w - 2 * thick, depth - 0.12, h - 0.20), (0, depth / 2, h / 2), paper, 0.01, 1))
    head = st.material(f"{name}-head", (0.62, 0.10, 0.07), 0.8)
    nt, b, n, l = st.nodes(head)
    tc, wave = n.new("ShaderNodeTexCoord"), n.new("ShaderNodeTexWave")
    wave.inputs["Scale"].default_value = 5.2
    l.new(tc.outputs["Object"], wave.inputs["Vector"])
    st.colour_from(head, st.ramp(head, wave.outputs[1], [(0.45, (0.55, 0.07, 0.05)), (0.55, (0.86, 0.78, 0.60))]))
    arc = [s.at(u, h, -0.10) for u in np.linspace(-0.80, 0.80, 13)]
    parts.append(st.tube(f"{name}-headband", [(p.x, p.y + 0.05, h - 0.075) for p in arc], 0.045, head))
    for z, high in lines:
        parts.append(s.sheet(f"{name}-line", foil, -0.90, 0.90, z - high / 2, z + high / 2, 0.006, 72, 4))
    turn = Matrix.Translation((x + w / 2, 0, BOARD_TOP))
    if lean:
        corner = Vector((-w / 2, 0, 0))
        turn = Matrix.Translation((x + w / 2, 0, BOARD_TOP)) @ Matrix.Translation(corner) @ Matrix.Rotation(-lean, 4, "Y") @ Matrix.Translation(-corner)
    for o in parts:
        o.matrix_world = turn @ o.matrix_world
    return s, turn, parts


def label_picture(size=640):
    """The paper of the label: two lines as a library writes them, printed in the green of the wall."""
    s = 2
    im = Image.new("RGB", (size * s, round(size * 1.12) * s), (250, 241, 220))
    d = ImageDraw.Draw(im)
    w, h = im.size
    ink = (24, 62, 54)
    d.rounded_rectangle((w * 0.055, h * 0.05, w * 0.945, h * 0.95), w * 0.045, outline=ink, width=round(w * 0.022))
    font = ImageFont.truetype(str(RES / "font/lato_bold.ttf"), round(h * 0.42))
    for text, y in (("A", 0.305), ("1", 0.70)):
        d.text((w / 2, h * y), text, ink, font, anchor="mm")
    im = im.resize((size, round(size * 1.12)), Image.LANCZOS)
    a = np.asarray(im, np.float32) / 255
    rng = np.random.default_rng(7)
    fibre = np.asarray(Image.fromarray((rng.random((a.shape[0] // 3, a.shape[1] // 3)) * 255).astype(np.uint8)).resize(im.size, Image.BICUBIC), np.float32) / 255
    y, x = np.mgrid[0:a.shape[0], 0:a.shape[1]] / np.array(a.shape[:2])[:, None, None]
    rim = np.clip(1 - np.minimum(np.minimum(x, 1 - x), np.minimum(y, 1 - y)) / 0.10, 0, 1) ** 2
    a *= (1 - 0.05 * fibre)[..., None]
    a *= 1 - rim[..., None] * np.array([0.05, 0.10, 0.20])
    return np.clip(a, 0, 1)


def stamped(name, mat_colour, mask, metal):
    """Ink or foil where the mask is white, nothing where it is black."""
    m = st.material(name, mat_colour, 0.30 if metal else 0.5, metal=0.60 if metal else 0.0)
    nt, b, n, l = st.nodes(m)
    l.new(textured(m, picture(name + "-mask", mask), (1, 1)).outputs[0], b.inputs["Alpha"])
    return m


def title_mask(words, wide, high, dots=420):
    """Words that run down a spine [wide] by [high] units."""
    im = Image.new("L", (round(high * dots), round(wide * dots)), 0)
    d = ImageDraw.Draw(im)
    font = ImageFont.truetype(str(RES / "font/playfair_bold.ttf"), 10)
    size = 10 * min(im.width * 0.98 / font.getlength(words), im.height * 0.90 / 13)
    d.text((im.width / 2, im.height / 2), words, 255, ImageFont.truetype(str(RES / "font/playfair_bold.ttf"), round(size)), anchor="mm")
    return np.asarray(im.rotate(-90, expand=True), np.float32) / 255


def twig_mask(size=700):
    """A twig of the willow on the wall: a stem and its leaves."""
    k = 3
    im = Image.new("L", (size * k, round(size * 1.9) * k), 0)
    d = ImageDraw.Draw(im)
    w, h = im.size
    stem = [(w * (0.50 + 0.07 * math.sin(t * 3.0)), h * (0.97 - 0.90 * t)) for t in np.linspace(0, 1, 60)]
    d.line(stem, 255, round(w * 0.026), joint="curve")

    def leaf(x, y, angle, long):
        a = math.radians(angle)
        c, sn = math.cos(a), math.sin(a)
        pts = [(t * long, side * 0.17 * long * math.sin(math.pi * t) ** 0.8) for side in (1, -1) for t in (np.linspace(0, 1, 24) if side == 1 else np.linspace(1, 0, 24))]
        d.polygon([(x + px * c - py * sn, y + px * sn + py * c) for px, py in pts], 255)
        d.line([(x + long * 0.12 * c, y + long * 0.12 * sn), (x + long * 0.80 * c, y + long * 0.80 * sn)], 0, round(w * 0.012))
    for i, t in enumerate((0.16, 0.30, 0.44, 0.58, 0.72, 0.85)):
        x, y = stem[round(t * 59)]
        leaf(x, y, -38 if i % 2 else -142, w * (0.46 - 0.16 * t))
    leaf(*stem[-1], -92, w * 0.24)
    return np.asarray(im.resize((size, round(size * 1.9)), Image.LANCZOS), np.float32) / 255


def flat_uv(o, nu, nz):
    """Lays a picture over a whole sheet, from corner to corner."""
    layer = o.data.uv_layers.active
    for poly in o.data.polygons:
        for loop in poly.loop_indices:
            i = o.data.loops[loop].vertex_index
            layer.data[loop].uv = ((i % (nu + 1)) / nu, (i // (nu + 1)) / nz)


# --- the scene -----------------------------------------------------------------------------

def build(wall_kind, wide=False):
    st.reset()
    weave = make_spines.cloth_height()
    weave = picture("weave", (weave - weave.min()) / np.ptp(weave))
    grain = make_spines.leather_height()[0]
    grain = picture("grain", (grain - grain.min()) / np.ptp(grain))
    paper, foil = pages(), gold()
    books = []

    ivory = cloth("ivory", (0.80, 0.68, 0.46), weave)
    red = leather("red", (0.42, 0.036, 0.020), grain, (0.17, 0.012, 0.009))
    teal = cloth("teal", (0.115, 0.375, 0.335), weave)

    s, turn, parts = book("left", -2.66, 1.54, 4.02, ivory, paper, lines=((0.34, 0.10), (0.50, 0.035), (3.52, 0.035), (3.68, 0.10)), foil=foil)
    words = stamped("words", (0.012, 0.055, 0.045), title_mask("Shelfmark", 0.78, 2.66), False)
    o = s.sheet("words", words, -0.46, 0.46, 0.68, 3.34, 0.004, 60, 120)
    flat_uv(o, 60, 120)
    o.matrix_world = turn
    books += parts + [o]
    bands = (0.62, 2.62, 3.52, 4.30)
    lines = [(z + d, 0.030) for z in bands for d in (-0.155, 0.155)] + [(0.16, 0.05), (4.78, 0.05)]
    s, turn, parts = book("middle", -1.06, 1.86, 4.96, red, paper, bands=bands, lines=lines, foil=foil, bulge=0.36)
    books += parts
    note = st.material("label", (1, 1, 1), 0.78)
    picture_of = textured(note, picture("label", label_picture(), True), (1, 1))
    st.colour_from(note, picture_of.outputs[0])
    st.bump(note, st.noise(note, 60, 3, 0.6), 0.10, 0.004)
    z0, z1, u = 0.86, 2.36, 0.77
    o = s.sheet("label", note, -u, u, z0, z1, 0.022, 90, 90, edge=0.020)
    flat_uv(o, 90, 90)
    o.matrix_world = turn
    books.append(o)
    lean = math.radians(13.5)
    s, turn, parts = book("right", 1.66, 1.42, 3.98, teal, paper, lean=lean, lines=((0.34, 0.06), (0.47, 0.06), (3.50, 0.06), (3.63, 0.06)), foil=foil, bulge=0.28)
    twig = stamped("twig", (1.0, 0.74, 0.32), twig_mask(), True)
    o = s.sheet("twig", twig, -0.52, 0.52, 1.10, 2.92, 0.005, 60, 120)
    flat_uv(o, 60, 120)
    o.matrix_world = turn
    books += parts + [o]

    # The board: timber of the shelves, its front edge rounded.
    def timber(name):
        a = Image.open(RES / f"drawable-nodpi/{name}.webp").convert("RGB")
        return np.asarray(a, np.float32) / 255
    names = ("shelf_timber_boards", "shelf_timber_faces")
    rest = []
    for name, size, loc, scale in (
        (names[0], (34, 0.5, BOARD_THICK), (0, -1.05, BOARD_TOP - BOARD_THICK / 2), None),
        (names[1], (34, 6.0, BOARD_THICK - 0.02), (0, 2.02, BOARD_TOP - BOARD_THICK / 2 - 0.002), None),
    ):
        c, nm = timber(name), timber(name + "_normal")
        strips = 6 if "boards" in name else 3
        hi = c.shape[0] // strips
        pick = 2 if strips == 6 else 1
        c, nm = c[pick * hi:(pick + 1) * hi], nm[pick * round(nm.shape[0] / strips):(pick + 1) * round(nm.shape[0] / strips)]
        c = 1 - (1 - c) * 0.80      # seen from so near, the grain is a little calmer
        # The maps of the shelves keep the shine in blue, and count down as down.
        lean_x, lean_y = (nm[..., 0] * 2 - 1) * 0.7, -(nm[..., 1] * 2 - 1) * 0.7
        nm = np.stack([lean_x, lean_y, np.sqrt(np.clip(1 - lean_x ** 2 - lean_y ** 2, 0.05, 1))], -1) / 2 + 0.5
        m = oak(picture(name, np.clip(c / 0.88 * np.array(OAK) / 255, 0, 1), True), picture(name + "-n", nm))
        o = st.box(name, size, loc, m, 0.10 if strips == 6 else 0.02, 6)
        layer = o.data.uv_layers.active or o.data.uv_layers.new(name="UVMap")
        for poly in o.data.polygons:
            for loop in poly.loop_indices:
                v = o.data.vertices[o.data.loops[loop].vertex_index].co
                if strips == 6:
                    layer.data[loop].uv = ((v.x + 9) / 30, (v.z + BOARD_THICK / 2) / BOARD_THICK * 0.94 + 0.03 if abs(poly.normal.z) < 0.9 else 0.9)
                else:
                    layer.data[loop].uv = ((v.x + 9) / 30, (v.y + 3) / 9)
        rest.append(o)

    # The wall behind: the green willow of the app, out of focus.
    bpy.ops.mesh.primitive_plane_add(size=60, location=(0, 5.0, 0), rotation=(math.pi / 2, 0, 0))
    wall = bpy.context.object
    m = st.material("wall", (0.022, 0.085, 0.068), 0.9)
    if wall_kind:
        tile = np.asarray(Image.open(RES / f"drawable-nodpi/{wall_kind}.webp").convert("RGB"), np.float32) / 255
        t = textured(m, picture("wallpaper", tile, True), (60 / 15.0, 60 / 15.0))
        st.colour_from(m, mixed(m, mixed(m, t.outputs[0], (1.55, 1.55, 1.55), 1.0), (0.010, 0.052, 0.042), 0.50, "MIX"))
    wall.data.materials.append(m)
    rest.append(wall)

    s = bpy.context.scene
    st.room_world(0.46)
    # A lamp above on the left: it shapes the round backs. One behind the books lets the wall glow,
    # one on the right draws an edge, and a large dim one in front is what the gold has to shine in.
    st.lamp("key", "AREA", (-9.5, -6.4, 7.0), 2700, (1, 0.89, 0.74), 2.2, (0, 0.2, 0.2))
    st.lamp("wall", "AREA", (-0.6, 1.2, 7.0), 520, (1, 0.80, 0.50), 2.0, (-0.3, 5.0, 1.2))
    st.lamp("rim", "AREA", (8.0, 2.4, 4.2), 520, (1, 0.74, 0.46), 1.4, (0.8, 0.4, 0.6))
    st.lamp("front", "AREA", (-3.0, -16.0, 9.0), 420, (1, 0.95, 0.88), 6.0, (0, 0, 0.4))
    cam_data = bpy.data.cameras.new("cam")
    cam = bpy.data.objects.new("cam", cam_data)
    bpy.context.collection.objects.link(cam)
    s.camera = cam
    away, up = 30.0, math.radians(11)
    cam.location = (0, -away * math.cos(up), away * math.sin(up))
    cam.rotation_euler = (math.pi / 2 - up, 0, 0)
    cam_data.sensor_width = 36
    cam_data.lens = 36 / ((17.2 if wide else 10.8) / (away - 0.3))
    if wide:
        # The camera steps to the left of the books and turns its frame, not itself: they stay as upright as they are.
        cam_data.shift_x, cam_data.shift_y = -0.215, 0.0
    cam_data.clip_end = 100
    cam_data.dof.use_dof = True
    cam_data.dof.focus_distance = away - 0.3
    cam_data.dof.aperture_fstop = 0.30
    return books, rest


def shoot(path, size, samples, threads, high=None):
    s = bpy.context.scene
    s.render.resolution_x, s.render.resolution_y = size, high or size
    s.cycles.samples = samples
    s.render.threads = threads
    s.view_settings.exposure = 0.0
    s.render.filepath = str(path)
    bpy.ops.render.render(write_still=True)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    p.add_argument("--size", type=int, default=1620)
    p.add_argument("--samples", type=int, default=400)
    p.add_argument("--threads", type=int, default=4)
    p.add_argument("--only", default="")
    p.add_argument("--wall", default="shelf_wall_forest")
    p.add_argument("--wide", action="store_true")
    a = p.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    books, rest = build(a.wall, a.wide)
    if a.wide:
        bpy.context.scene.render.film_transparent = False
        shoot(out / "wide.png", a.size, a.samples, a.threads, round(a.size * 500 / 1024))
        return
    for name, hidden, clear in (("icon", (), False), ("icon-back", books, False), ("icon-books", rest, True)):
        if a.only and name != a.only:
            continue
        for o in books + rest:
            o.visible_camera = o not in hidden
        bpy.context.scene.render.film_transparent = clear
        shoot(out / f"{name}.png", a.size, a.samples, a.threads)
        print(name, "done", flush=True)


if __name__ == "__main__":
    main()
