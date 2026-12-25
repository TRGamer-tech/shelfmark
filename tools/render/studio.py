"""The studio the shelf ornaments are photographed in: camera, light passes and materials.

Needs Blender as a Python module: pip install bpy (5.3), numpy, Pillow.
One Blender unit is 10 dp of the shelf. An ornament stands on z = 0, x = 0 is its middle,
the camera looks along +y from the front and a little from above.
"""

import math
import random

import bpy
import numpy as np
from mathutils import Vector

TILT = math.radians(7)      # the camera looks down on the shelf by this much
PASSES = ("room", "left", "right", "back")


# --- scene -------------------------------------------------------------------------------

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.render.engine = "CYCLES"
    s.cycles.device = "CPU"
    s.cycles.use_denoising = True
    s.cycles.max_bounces = 10
    s.cycles.transparent_max_bounces = 16
    s.cycles.sample_clamp_indirect = 6
    s.render.film_transparent = True
    s.cycles.film_transparent_glass = True
    s.cycles.film_transparent_roughness = 0.1
    s.render.image_settings.file_format = "PNG"
    s.render.image_settings.color_mode = "RGBA"
    s.render.image_settings.color_depth = "16"
    s.view_settings.view_transform = "Standard"
    s.view_settings.look = "None"
    s.render.threads_mode = "FIXED"
    s.render.threads = 2
    world = bpy.data.worlds.new("room")
    s.world = world
    world.use_nodes = True
    return s


def camera(width, height, middle, px, py):
    """Frames width by height (units) around the height `middle` on the z axis."""
    cam_data = bpy.data.cameras.new("cam")
    cam_data.type = "ORTHO"
    cam = bpy.data.objects.new("cam", cam_data)
    bpy.context.collection.objects.link(cam)
    s = bpy.context.scene
    s.camera = cam
    s.render.resolution_x, s.render.resolution_y = px, py
    cam_data.ortho_scale = max(width, height)
    centre = Vector((0, 0, middle))
    away = 60
    cam.location = centre + Vector((0, -away * math.cos(TILT), away * math.sin(TILT)))
    cam.rotation_euler = (math.pi / 2 - TILT, 0, 0)
    cam_data.clip_end = 200
    return cam


def floor():
    """The shelf board: it bounces warm light up and darkens the foot, but is not in the picture."""
    bpy.ops.mesh.primitive_plane_add(size=60)
    o = bpy.context.object
    o.name = "floor"
    o.data.materials.append(material("board", (0.36, 0.20, 0.10), rough=0.6))
    o.visible_camera = False
    o.visible_transmission = False      # nor seen through glass
    return o


def room_world(strength=1.0, on=True):
    """A room as the ornaments reflect it: a tall window upper left, warm dim walls, dark floor."""
    nt = bpy.context.scene.world.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputWorld")
    bg = nt.nodes.new("ShaderNodeBackground")
    nt.links.new(bg.outputs[0], out.inputs[0])
    if not on:
        bg.inputs[0].default_value = (0, 0, 0, 1)
        bg.inputs[1].default_value = 0
        return
    w, h = 512, 256
    lon = (np.arange(w) + 0.5) / w * 2 * np.pi - np.pi      # 0 looks along +x in Blender's map
    lat = (np.arange(h) + 0.5) / h * np.pi - np.pi / 2
    lon, lat = np.meshgrid(lon, lat)
    img = np.zeros((h, w, 4), np.float32)
    up = np.clip((lat + 0.5) / 1.6, 0, 1)
    img[..., 0] = 0.20 + 0.20 * up
    img[..., 1] = 0.17 + 0.185 * up
    img[..., 2] = 0.145 + 0.17 * up

    def window(clon, clat, wlon, wlat, colour, soft=0.05):
        dlon = np.abs((lon - clon + np.pi) % (2 * np.pi) - np.pi)
        dx = 1 / (1 + np.exp((dlon - wlon) / soft))
        dy = 1 / (1 + np.exp((np.abs(lat - clat) - wlat) / soft))
        for i in range(3):
            img[..., i] += dx * dy * colour[i]
    # Behind the camera is -y, which is lon = -pi/2. The window hangs to the left of the camera.
    window(-math.pi / 2 - 0.75, 0.55, 0.26, 0.34, (7.5, 7.6, 7.9))
    window(-math.pi / 2 - 1.35, 0.55, 0.20, 0.34, (6.0, 6.1, 6.4))
    window(-math.pi / 2 + 1.05, 0.25, 0.10, 0.40, (0.9, 0.75, 0.55), 0.12)
    img[..., 3] = 1
    image = bpy.data.images.new("room", w, h, float_buffer=True)
    image.pixels.foreach_set(img.ravel())
    env = nt.nodes.new("ShaderNodeTexEnvironment")
    env.image = image
    nt.links.new(env.outputs[0], bg.inputs[0])
    bg.inputs[1].default_value = strength


def lamp(name, kind, loc, power, colour=(1, 1, 1), size=1.0, target=None):
    data = bpy.data.lights.new(name, kind)
    data.energy = power
    data.color = colour
    if kind == "AREA":
        data.shape = "DISK"
        data.size = size
    elif kind in ("POINT", "SPOT"):
        data.shadow_soft_size = size
    o = bpy.data.objects.new(name, data)
    o.location = loc
    bpy.context.collection.objects.link(o)
    if target is not None:
        o.rotation_euler = (Vector(target) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    return o


def light_for(which, width, height):
    """Sets the light of one pass and gives back the lamps, to be taken away again."""
    if which == "room":
        room_world(0.62)
        return [lamp("key", "AREA", (-13, -15, height + 13), 3300, (1, 0.985, 0.96), 7, (0, 0, height * 0.45))]
    room_world(on=False)
    h = height * 0.55
    if which == "left":
        return [lamp("l", "POINT", (-width / 2 - 5.5, -3.2, h), 1500, size=0.45)]
    if which == "right":
        return [lamp("r", "POINT", (width / 2 + 5.5, -3.2, h), 1500, size=0.45)]
    if which == "back":
        return [lamp("b", "AREA", (0, 11, height + 5), 4200, size=9, target=(0, 0, height * 0.5))]
    raise ValueError(which)


# --- materials ---------------------------------------------------------------------------

def material(name, colour=(0.8, 0.8, 0.8), rough=0.5, metal=0.0, coat=0.0, sheen=0.0, sss=0.0, sss_radius=(1, 0.4, 0.2), sss_scale=0.3, ior=1.5):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*colour, 1)
    b.inputs["Roughness"].default_value = rough
    b.inputs["Metallic"].default_value = metal
    b.inputs["IOR"].default_value = ior
    b.inputs["Coat Weight"].default_value = coat
    b.inputs["Coat Roughness"].default_value = 0.06
    b.inputs["Sheen Weight"].default_value = sheen
    b.inputs["Subsurface Weight"].default_value = sss
    b.inputs["Subsurface Radius"].default_value = sss_radius
    b.inputs["Subsurface Scale"].default_value = sss_scale
    return m


def nodes(m):
    nt = m.node_tree
    return nt, nt.nodes["Principled BSDF"], nt.nodes, nt.links


def noise(m, scale=5.0, detail=6.0, rough=0.55, stretch=(1, 1, 1), distortion=0.0, coords="Object"):
    nt, _, n, l = nodes(m)
    tc = n.new("ShaderNodeTexCoord")
    mp = n.new("ShaderNodeMapping")
    mp.inputs["Scale"].default_value = stretch
    t = n.new("ShaderNodeTexNoise")
    t.inputs["Scale"].default_value = scale
    t.inputs["Detail"].default_value = detail
    t.inputs["Roughness"].default_value = rough
    t.inputs["Distortion"].default_value = distortion
    l.new(tc.outputs[coords], mp.inputs[0])
    l.new(mp.outputs[0], t.inputs["Vector"])
    return t.outputs["Fac"] if "Fac" in t.outputs else t.outputs[0]


def ramp(m, value, stops):
    nt, _, n, l = nodes(m)
    r = n.new("ShaderNodeValToRGB")
    el = r.color_ramp.elements
    while len(el) > 2:
        el.remove(el[-1])
    for i, (pos, colour) in enumerate(stops):
        e = el[i] if i < 2 else el.new(pos)
        e.position = pos
        e.color = (*colour, 1)
    l.new(value, r.inputs[0])
    return r.outputs[0]


def bump(m, value, strength=0.3, distance=0.05, before=None):
    nt, b, n, l = nodes(m)
    k = n.new("ShaderNodeBump")
    k.inputs["Strength"].default_value = strength
    k.inputs["Distance"].default_value = distance
    l.new(value, k.inputs["Height"])
    if before is not None:
        l.new(before, k.inputs["Normal"])
    l.new(k.outputs[0], b.inputs["Normal"])
    return k.outputs[0]


def colour_from(m, socket):
    nt, b, n, l = nodes(m)
    l.new(socket, b.inputs["Base Color"])


def rough_from(m, value, low, high):
    nt, b, n, l = nodes(m)
    mr = n.new("ShaderNodeMapRange")
    mr.inputs["To Min"].default_value = low
    mr.inputs["To Max"].default_value = high
    l.new(value, mr.inputs[0])
    l.new(mr.outputs[0], b.inputs["Roughness"])


# --- shapes ------------------------------------------------------------------------------

def smooth_points(points, steps=8):
    """A soft curve through the points (Catmull-Rom). A point given twice stays a corner."""
    out = []
    n = len(points)
    for i in range(n - 1):
        p1, p2 = np.array(points[i], float), np.array(points[i + 1], float)
        if np.allclose(p1, p2):
            continue
        p0 = np.array(points[i - 1], float) if i > 0 else p1
        p3 = np.array(points[i + 2], float) if i + 2 < n else p2
        for k in range(steps):
            t = k / steps
            t2, t3 = t * t, t * t * t
            out.append(0.5 * ((2 * p1) + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (3 * p1 - p0 - 3 * p2 + p3) * t3))
    out.append(np.array(points[-1], float))
    return out


def mesh(name, verts, faces, mat=None, smooth=True):
    me = bpy.data.meshes.new(name)
    me.from_pydata([tuple(v) for v in verts], [], faces)
    me.update()
    if smooth:
        me.polygons.foreach_set("use_smooth", [True] * len(me.polygons))
    o = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(o)
    if mat is not None:
        me.materials.append(mat)
    return o


def lathe(name, profile, mat, seg=128, steps=8, shape=None):
    """Turns a profile of (radius, height) points around the z axis. shape(angle, z) scales the radius."""
    pts = smooth_points(profile, steps)
    verts, faces = [], []
    for r, z in pts:
        for a in range(seg):
            t = 2 * math.pi * a / seg
            k = shape(t, z) if shape else 1.0
            verts.append((max(r, 1e-4) * k * math.cos(t), max(r, 1e-4) * k * math.sin(t), z))
    for i in range(len(pts) - 1):
        for a in range(seg):
            b = (a + 1) % seg
            faces.append((i * seg + a, i * seg + b, (i + 1) * seg + b, (i + 1) * seg + a))
    return mesh(name, verts, faces, mat)


def tube(name, points, radius, mat, radius_end=None, resolution=6):
    cu = bpy.data.curves.new(name, "CURVE")
    cu.dimensions = "3D"
    cu.bevel_depth = radius
    cu.bevel_resolution = resolution
    cu.use_fill_caps = True
    sp = cu.splines.new("NURBS")
    sp.points.add(len(points) - 1)
    for i, p in enumerate(points):
        sp.points[i].co = (*p, 1)
        if radius_end is not None:
            t = i / (len(points) - 1)
            sp.points[i].radius = 1 + (radius_end / radius - 1) * t
    sp.use_endpoint_u = True
    sp.order_u = 4
    sp.resolution_u = 12
    o = bpy.data.objects.new(name, cu)
    bpy.context.collection.objects.link(o)
    cu.materials.append(mat)
    return o


def box(name, size, loc, mat, bevel=0.05, segments=4, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc, rotation=rot)
    o = bpy.context.object
    o.name = name
    o.scale = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if bevel:
        mod = o.modifiers.new("bevel", "BEVEL")
        mod.width = bevel
        mod.segments = segments
        mod.harden_normals = True
    o.data.polygons.foreach_set("use_smooth", [True] * len(o.data.polygons))
    o.data.materials.append(mat)
    return o


def ball(name, radius, loc, mat, scale=(1, 1, 1), seg=64):
    bpy.ops.mesh.primitive_uv_sphere_add(radius=radius, location=loc, segments=seg, ring_count=seg // 2)
    o = bpy.context.object
    o.name = name
    o.scale = scale
    o.data.polygons.foreach_set("use_smooth", [True] * len(o.data.polygons))
    o.data.materials.append(mat)
    return o


# --- common materials --------------------------------------------------------------------

def brass(name="brass", rough=0.22, age=0.5):
    m = material(name, (0.80, 0.55, 0.22), rough, metal=1.0)
    n1 = noise(m, 1.6, 8, 0.65)
    colour_from(m, ramp(m, n1, [(0.35, (0.86, 0.61, 0.26)), (0.75, (0.60 - 0.2 * age, 0.38 - 0.14 * age, 0.14 - 0.04 * age))]))
    rough_from(m, n1, rough * 0.7, rough * 1.9)
    return m


def wood(name, light, dark, scale=1.0, along="x", coat=0.25, rough=0.42):
    m = material(name, light, rough, coat=coat)
    stretch = {"x": (0.12, 1.6, 1.6), "z": (1.6, 1.6, 0.12), "y": (1.6, 0.12, 1.6)}[along]
    rings = noise(m, 2.6 * scale, 5, 0.6, stretch, 1.4)
    fibre = noise(m, 16 * scale, 4, 0.6, stretch)
    colour_from(m, ramp(m, rings, [(0.30, light), (0.52, tuple((a + b) / 2 for a, b in zip(light, dark))), (0.60, dark), (0.72, light)]))
    bump(m, fibre, 0.12, 0.02)
    return m


def terracotta():
    m = material("terracotta", (0.55, 0.20, 0.10), 0.85)
    big, fine = noise(m, 1.1, 8, 0.7), noise(m, 22, 6, 0.6)
    colour_from(m, ramp(m, big, [(0.30, (0.60, 0.235, 0.12)), (0.58, (0.50, 0.17, 0.085)), (0.74, (0.66, 0.40, 0.29))]))
    bump(m, fine, 0.25, 0.015)
    return m


def soil():
    m = material("soil", (0.035, 0.022, 0.015), 0.95)
    n1 = noise(m, 9, 8, 0.7)
    colour_from(m, ramp(m, n1, [(0.35, (0.018, 0.011, 0.007)), (0.7, (0.085, 0.052, 0.032))]))
    bump(m, n1, 0.9, 0.12)
    return m


rng = random.Random(1887)
