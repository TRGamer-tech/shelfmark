"""What the furniture of the pages is made of: sawn timber, planks, labels in brass frames, cups to pull at.

Used by library.py. One unit is 10 dp, x to the right, z up, the front of things at y = 0 and the viewer at -y.
The timber comes out of the same trunk as the shelves (make_timber.py), only sawn in wider pieces.
"""

import math
from functools import cached_property, lru_cache

import bmesh
import bpy
import numpy as np
from mathutils import Vector

import make_timber
import studio as st
from icon import mixed, picture, textured

# The wood of the shelves in the light themes and in the dark ones (web/src/lib/theme.ts, WOOD).
WOODS = {"day": (222, 170, 116), "night": (168, 108, 72)}


def lin(colour):
    """An sRGB colour, 0 to 255, as light."""
    return tuple(((v / 255) / 12.92 if v / 255 <= 0.04045 else ((v / 255 + 0.055) / 1.055) ** 2.4) for v in colour)


@lru_cache(maxsize=24)
def sawn(seed, px, start, depth, tilt):
    """Sawing takes longer than rendering, and the same boards come up by day and by night."""
    return tuple(a.astype(np.float32) for a in make_timber.cut(seed, px, start, depth, tilt))


def timber(name, seed, high, theme, start=3.0, depth=2.0, tilt=1.6, rough=0.44, coat=0.14, tint=1.0):
    """A sawn piece, [high] units across the grain. Along the grain it closes after 2048 pixels, 30 to a unit."""
    px = max(48, int(high * 30) + 6)
    c, relief = sawn(seed, px, start, depth, tilt)
    c = np.clip(c / c.mean() * 0.86, 0, 1) * (np.array(WOODS[theme]) / 255 / 0.86 * tint)
    gy, gx = np.gradient(relief)
    n = np.stack([-gx * 1.3, gy * 1.3, np.ones_like(gx)], -1)
    n /= np.linalg.norm(n, axis=-1, keepdims=True)
    m = st.material(name, (0.5, 0.3, 0.2), rough, coat=coat)
    nt, b, nodes, links = st.nodes(m)
    st.colour_from(m, textured(m, picture(name + "-c", np.clip(c, 0, 1), True), (1, 1)).outputs[0])
    k = nodes.new("ShaderNodeNormalMap")
    k.inputs["Strength"].default_value = 0.6
    links.new(textured(m, picture(name + "-n", n / 2 + 0.5), (1, 1)).outputs[0], k.inputs["Color"])
    links.new(k.outputs[0], b.inputs["Normal"])
    m["px"] = px
    return m


def plank(name, x0, x1, y0, y1, z0, z1, mat, bevel=0.10, upright=False, shift=(0, 0), segments=3):
    """A box with rounded edges and its grain along x, or along z when it stands upright. [shift] picks the piece of the timber."""
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1)
    for v in bm.verts:
        v.co = Vector(((x0 + x1) / 2 + v.co.x * (x1 - x0), (y0 + y1) / 2 + v.co.y * (y1 - y0), (z0 + z1) / 2 + v.co.z * (z1 - z0)))
    if bevel:
        bmesh.ops.bevel(bm, geom=bm.edges[:], offset=bevel, segments=segments, profile=0.6, affect="EDGES")
    uv = bm.loops.layers.uv.new("uv")
    px = mat.get("px", 300)
    for f in bm.faces:
        axis = max(range(3), key=lambda i: abs(f.normal[i]))
        for loop in f.loops:
            p = loop.vert.co
            if axis == 1:
                u, v = (p.z, p.x) if upright else (p.x, p.z)
            elif axis == 2:
                u, v = (p.y, p.x) if upright else (p.x, p.y)
            else:
                u, v = (p.z, p.y) if upright else (p.y, p.z)
            loop[uv].uv = ((u + shift[0]) * 30 / 2048, (v + shift[1]) * 30 / px)
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    for p in me.polygons:
        p.use_smooth = True
    me.set_sharp_from_angle(angle=math.radians(50))
    o = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(o)
    me.materials.append(mat)
    return o


def rounded(w, h, r, n=8):
    """The outline of a rectangle with round corners, around nought."""
    out = []
    for cx, cz, a0 in ((w / 2 - r, h / 2 - r, 0), (-w / 2 + r, h / 2 - r, 90), (-w / 2 + r, -h / 2 + r, 180), (w / 2 - r, -h / 2 + r, 270)):
        for i in range(n + 1):
            a = math.radians(a0 + 90 * i / n)
            out.append((cx + r * math.cos(a), cz + r * math.sin(a)))
    return out


def outline(name, points, y, mat, thick, bevel=0.0, turn=0.0, at=(0, 0, 0)):
    """A flat piece with this outline, [thick] deep."""
    bm = bmesh.new()
    bm.faces.new([bm.verts.new((x, y, z)) for x, z in points])
    bm.normal_update()
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    o = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(o)
    me.materials.append(mat)
    o.location, o.rotation_euler = at, (turn, 0, 0)
    solid = o.modifiers.new("s", "SOLIDIFY")
    solid.thickness, solid.offset = thick, 0
    if bevel:
        b = o.modifiers.new("b", "BEVEL")
        b.width, b.segments, b.limit_method = bevel, 5, "ANGLE"
    return o


def ring(name, x, z, w, h, inner, y, thick, r, mat, bevel=0.06):
    """A flat frame around a window, standing [thick] out of the plane y."""
    a, b = rounded(w, h, r), rounded(w - 2 * inner, h - 2 * inner, max(0.05, r - inner * 0.6))
    n = len(a)
    bm = bmesh.new()
    va = [bm.verts.new((x + p[0], y, z + p[1])) for p in a]
    vb = [bm.verts.new((x + p[0], y, z + p[1])) for p in b]
    for i in range(n):
        bm.faces.new((va[i], va[(i + 1) % n], vb[(i + 1) % n], vb[i]))
    bm.normal_update()
    me = bpy.data.meshes.new(name)
    bm.to_mesh(me)
    bm.free()
    for p in me.polygons:
        p.use_smooth = True
    o = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(o)
    me.materials.append(mat)
    solid = o.modifiers.new("s", "SOLIDIFY")
    solid.thickness, solid.offset = thick, 0
    edge = o.modifiers.new("b", "BEVEL")
    edge.width, edge.segments, edge.limit_method = bevel, 3, "ANGLE"
    return o


def card_stock(name, colour, rough=0.92):
    """Card: fibres, a little unevenness, a hint of age."""
    m = st.material(name, colour, rough)
    cloud, fibre = st.noise(m, 0.35, 6, 0.6), st.noise(m, 9, 4, 0.7, (1, 1, 2.2))
    base = st.ramp(m, cloud, [(0.30, tuple(c * 0.95 for c in colour)), (0.62, colour), (0.85, tuple(min(1, c * 1.03) for c in colour))])
    st.colour_from(m, mixed(m, base, st.ramp(m, fibre, [(0.35, (0.94, 0.93, 0.91)), (0.65, (1, 1, 1))]), 1.0))
    st.bump(m, fibre, 0.18, 0.01)
    return m


class Workshop:
    """The materials of one wood, and the fittings."""

    def __init__(self, theme):
        self.theme = theme

    # Each is made when it is first asked for: sawing timber takes longer than rendering a small piece.

    @cached_property
    def metal(self):
        return st.brass("brass", 0.30, 0.25)

    @cached_property
    def plate(self):
        m = st.material("plate", (0.83, 0.62, 0.30), 0.42, metal=0.55)
        st.bump(m, st.noise(m, 14, 5, 0.6, (0.2, 1, 1)), 0.05, 0.01)
        return m

    @cached_property
    def card(self):
        return card_stock("card", lin((250, 240, 216)))

    @cached_property
    def dark(self):
        return st.material("dark", (0.010, 0.007, 0.005), 0.95)

    @cached_property
    def frame(self):
        return timber("frame", 41, 3.0, self.theme, 1.2, 2.0, 1.1)

    @cached_property
    def side(self):
        return timber("side", 42, 3.0, self.theme, 2.0, 1.4, 1.2)

    @cached_property
    def top(self):
        return timber("top", 43, 10.5, self.theme, 4.4, 1.7, 1.6)

    def face(self, i):
        """One of five boards that drawers are sawn from."""
        if i not in self._faces:
            start, depth, tilt, tint = ((3.0, 1.9, 1.7, 1.0), (6.5, 1.3, 1.2, 0.96), (1.4, 2.7, 2.0, 1.03), (8.2, 1.6, 1.5, 0.98), (2.2, 1.2, 2.2, 1.01))[i]
            self._faces[i] = timber(f"face{i}", 60 + i, 9.0, self.theme, start, depth, tilt, tint=tint)
        return self._faces[i]

    @cached_property
    def _faces(self):
        return {}

    def screw(self, x, z, y, r=0.17):
        st.ball("screw", r, (x, y, z), self.metal, (1, 0.45, 1), 20)

    def holder(self, x, z, w, h, y):
        """A frame of brass with a card behind it, held by two pins. Gives back where the card can be written on."""
        plank("card", x - w / 2 + 0.25, x + w / 2 - 0.25, y - 0.035, y + 0.02, z - h / 2 + 0.25, z + h / 2 - 0.25, self.card, 0)
        ring("frame", x, z, w, h, 0.42, y - 0.10, 0.20, 0.42, self.metal, 0.075)
        for d in (-1, 1):
            st.ball("ear", 0.42, (x + d * (w / 2 + 0.12), y - 0.06, z), self.metal, (1.0, 0.28, 0.9), 28)
            self.screw(x + d * (w / 2 + 0.26), z, y - 0.17)
        return (x - w / 2 + 0.55, x + w / 2 - 0.55, y, z + h / 2 - 0.5, z - h / 2 + 0.5)

    def cup(self, x, z, y, w=4.4, h=1.75, out=1.15):
        """A cup to put the fingers in: half of a hollow shell, open below, on a plate."""
        verts, faces = [], []
        nu, nv = 40, 14
        for j in range(nv + 1):
            t = j / nv * math.pi / 2
            for i in range(nu + 1):
                u = math.pi * i / nu
                verts.append((x - math.cos(u) * w / 2 * math.sin(t) ** 0.55, y - out * math.sin(t) * math.sin(u) ** 0.8, z + h * math.cos(t) * 0.95))
        for j in range(nv):
            for i in range(nu):
                k = j * (nu + 1) + i
                faces.append((k, k + 1, k + nu + 2, k + nu + 1))
        o = st.mesh("cup", verts, faces, self.metal)
        solid = o.modifiers.new("s", "SOLIDIFY")
        solid.thickness, solid.offset = 0.13, 1
        plank("cup-plate", x - w / 2 - 0.35, x + w / 2 + 0.35, y - 0.07, y + 0.02, z - 0.10, z + h + 0.28, self.metal, 0.05)
        for d in (-1, 1):
            self.screw(x + d * (w / 2 + 0.12), z + 0.32, y - 0.10)

    def nameplate(self, x0, x1, z0, z1, y, proud=0.14, bevel=0.10, screws=True):
        """A plate of brass to write on. One that stands far out is one to press."""
        plank("nameplate", x0, x1, y - proud, y + 0.2, z0, z1, self.plate, bevel, segments=5)
        if screws:
            for x in (x0 + 0.45, x1 - 0.45):
                self.screw(x, (z0 + z1) / 2, y - proud - 0.04, 0.15)
        return (x0 + 0.6, x1 - 0.6, y - proud, z1 - 0.15, z0 + 0.15)


def catcher(at, turn=(math.pi / 2, 0, 0)):
    """A surface that shows nothing but the shadow that falls on it."""
    bpy.ops.mesh.primitive_plane_add(size=160, location=at, rotation=turn)
    bpy.context.object.is_shadow_catcher = True


def eye(width, high, above, distance=200.0, px_per_unit=30, middle=0.0):
    """A camera straight at the front and high above it: fronts stay rectangles, the tops of things show.
    The picture shows [width] by [high] units, its upper edge at z = 0. Gives back where a point lands, in dp."""
    s = bpy.context.scene
    d = bpy.data.cameras.new("cam")
    cam = bpy.data.objects.new("cam", d)
    bpy.context.collection.objects.link(cam)
    s.camera = cam
    s.render.resolution_x, s.render.resolution_y = round(width * px_per_unit), round(high * px_per_unit)
    cam.location, cam.rotation_euler = (middle, -distance, above), (math.pi / 2, 0, 0)
    d.sensor_fit, d.sensor_width, d.lens, d.clip_end = "HORIZONTAL", 36, 36 * distance / width, 2000
    d.shift_x, d.shift_y = 0, (-high / 2 - above) / width

    def lands(x, y, z):
        near = distance / (distance + y)
        return ((x - middle) * near + width / 2) * 10, -(above + (z - above) * near) * 10

    return lands


def daylight(theme, key=1.0, room=1.0):
    """The same light on every piece, so that pieces can stand next to each other: from the upper left and the front.
    The pool of light of a lamp is laid over the whole page by the clients."""
    st.room_world((0.92 if theme == "day" else 0.20) * room)
    sun = bpy.data.lights.new("sun", "SUN")
    sun.energy = (2.75 if theme == "day" else 2.55) * key
    sun.angle = 0.17
    sun.color = (1, 0.98, 0.95) if theme == "day" else (1, 0.83, 0.60)
    o = bpy.data.objects.new("sun", sun)
    bpy.context.collection.objects.link(o)
    o.rotation_euler = Vector((0.40, 0.72, -0.62)).to_track_quat("-Z", "Y").to_euler()


def shoot(path, samples, threads=3, transparent=True):
    s = bpy.context.scene
    s.cycles.samples = samples
    s.render.threads = threads
    s.render.film_transparent = transparent
    s.render.filepath = str(path)
    bpy.ops.render.render(write_still=True)
