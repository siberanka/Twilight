"""W6-P0 spike: hand-made original test resource pack (one entity, original geometry) for Geyser.
Usage: make_pack.py OUT.mcpack VERSION_PATCH [CLONES] [BIG_BONES]
Entities: twilight:m_test (2 body bones + arms/head/hat, properties drive animation, visibility, tint),
twilight:m_big (chain of BIG_BONES bones, always animated), twilight:m_c<i> clones of m_test (definition-count test)."""
import json, sys, zipfile
from PIL import Image, ImageDraw

out, patch = sys.argv[1], int(sys.argv[2])
clones = int(sys.argv[3]) if len(sys.argv) > 3 else 0
big = int(sys.argv[4]) if len(sys.argv) > 4 else 30

def bit(prop, k):
    return f"math.mod(math.floor(q.property('{prop}')/{2 ** k}),2)>=1"

# Box UV regions on a 64x64 sheet: (name, u, v, size, pivot-origin, colour)
BONES = [
    ("body", None, [-4, 12, -2], [8, 12, 4], (0, 16), (170, 200, 235)),
    ("head", "body", [-4, 24, -4], [8, 8, 8], (0, 32), (240, 200, 150)),
    ("arm_l", "body", [4, 12, -2], [4, 12, 4], (32, 16), (170, 230, 170)),
    ("arm_r", "body", [-8, 12, -2], [4, 12, 4], (32, 32), (170, 230, 170)),
    ("hat", "head", [-5, 32, -5], [10, 2, 10], (0, 0), (235, 150, 150)),
]
PIVOTS = {"body": [0, 12, 0], "head": [0, 24, 0], "arm_l": [6, 22, 0], "arm_r": [-6, 22, 0], "hat": [0, 32, 0]}

def region(u, v, size):
    w, h, d = size
    return u, v, u + 2 * (w + d), v + d + h

img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
draw = ImageDraw.Draw(img)
for name, parent, origin, size, (u, v), colour in BONES:
    x0, y0, x1, y1 = region(u, v, size)
    draw.rectangle([x0, y0, x1 - 1, y1 - 1], fill=colour + (255,), outline=(60, 60, 60, 255))
    draw.line([x0, y0, x1 - 1, y1 - 1], fill=(90, 90, 90, 255))
draw.rectangle([8, 40, 12, 44], fill=(20, 20, 20, 255))  # face marks on the head sheet corner
import io
buf = io.BytesIO(); img.save(buf, "PNG"); texture_png = buf.getvalue()

def cube(origin, size, uv):
    return {"origin": origin, "size": size, "uv": list(uv)}

def geometry(identifier, bones):
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": identifier, "texture_width": 64, "texture_height": 64,
                        "visible_bounds_width": 4, "visible_bounds_height": 4, "visible_bounds_offset": [0, 1, 0]},
        "bones": bones}]}

test_bones = []
for name, parent, origin, size, uv, colour in BONES:
    bone = {"name": name, "pivot": PIVOTS[name], "cubes": [cube(origin, size, uv)]}
    if parent: bone["parent"] = parent
    test_bones.append(bone)

for i in range(5):
    test_bones.append({"name": f"p{i}", "pivot": [-14 + 7 * i, 2, 6], "cubes": [cube([-15 + 7 * i, 1, 5], [2, 2, 2], (0, 0))]})

big_bones = []
for i in range(big):
    bone = {"name": f"s{i}", "pivot": [0, i * 2, 0], "cubes": [cube([-1.5, i * 2, -1.5], [3, 2, 3], (0, 16 + (i % 4) * 0))]}
    if i: bone["parent"] = f"s{i - 1}"
    big_bones.append(bone)

animations = {"format_version": "1.10.0", "animations": {
    "animation.w6.spin": {"loop": True, "animation_length": 1, "bones": {"arm_l": {"rotation": [0, 0, "math.sin(q.anim_time*360)*60"]}}},
    "animation.w6.bob": {"loop": True, "animation_length": 1, "bones": {"body": {"position": [0, "math.sin(q.anim_time*360)*2", 0]}}},
    "animation.w6.once": {"loop": "hold_on_last_frame", "animation_length": 1, "bones": {"arm_r": {"rotation": {
        "0.0": [0, 0, 0], "0.5": [-120, 0, 0], "1.0": [-60, 0, 0]}}}},
    "animation.w6.look": {"loop": True, "bones": {"head": {"rotation": ["q.target_x_rotation", "q.target_y_rotation", 0]}}},
    "animation.w6.probe": {"loop": True, "bones": {
        "p0": {"position": ["q.property('twilight:f0')", 0, 0]},
        "p1": {"scale": [1, "1+q.property('twilight:flag')*3", 1]},
        "p2": {"position": [0, "q.property('twilight:mode')=='walk'?6:(q.property('twilight:mode')=='run'?12:0)", 0]},
        "p3": {"rotation": [0, 0, "math.mod(q.property('twilight:big'),360)"]},
        "p4": {"position": [0, "math.mod(q.property('twilight:huge'),64)", 0]}}},
    "animation.w6.sway": {"loop": True, "animation_length": 2, "bones": {
        f"s{i}": {"rotation": [0, 0, f"math.sin(q.anim_time*180+{i * 14})*9"]} for i in range(big)}},
}}

controllers = {"format_version": "1.10.0", "animation_controllers": {"controller.animation.w6.once": {
    "initial_state": "idle", "states": {
        "idle": {"transitions": [{"play": bit("twilight:anim", 2)}]},
        "play": {"animations": ["once"], "transitions": [{"idle": "!(" + bit("twilight:anim", 2) + ")"}]}}}}}

def render(name, colour_expr=True):
    t = "q.property('twilight:tint')"
    channel = lambda div: f"math.mod(math.floor({t}/{div}),64)/63"
    parts = [{b: bit("twilight:bones", k)} for k, b in enumerate(["hat", "arm_l", "arm_r", "head", "body"])]
    return {"geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"],
            "part_visibility": parts,
            "color": {"r": channel(4096), "g": channel(64), "b": channel(1), "a": 1},
            "overlay_color": {"r": channel(4096), "g": channel(64), "b": channel(1), "a": "q.property('twilight:ovr')/255"},
            "is_hurt_color": {"r": 1, "g": 0, "b": 0, "a": 0.6}}

big_render = {"geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"],
              "is_hurt_color": {"r": 1, "g": 0, "b": 0, "a": 0.6}}
def sub(*keys):
    full = render("x")
    return {k: v for k, v in full.items() if k in ("geometry", "materials", "textures") + keys}

plain_render = {"geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"]}
renders = {"format_version": "1.8.0", "render_controllers": {"controller.render.w6_test": render("test"), "controller.render.w6_plain": plain_render, "controller.render.w6_pv": sub("part_visibility"), "controller.render.w6_col": sub("color"), "controller.render.w6_ov": sub("overlay_color"), "controller.render.w6_hurt": sub("is_hurt_color"), "controller.render.w6_van": {"geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"]},
                                                           "controller.render.w6_big": big_render}}

def entity(identifier, geo, extra_anims, animate, rc):
    return {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": identifier, "materials": {"default": "entity_alphatest"},
        "textures": {"default": "textures/entity/w6_test"}, "geometry": {"default": geo},
        "render_controllers": [rc]}}} if not animate else {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": identifier, "materials": {"default": "entity_alphatest"},
        "textures": {"default": "textures/entity/w6_test"}, "geometry": {"default": geo},
        "animations": extra_anims, "scripts": {"animate": animate}, "render_controllers": [rc]}}}

test_anims = {"spin": "animation.w6.spin", "bob": "animation.w6.bob", "once": "animation.w6.once", "look": "animation.w6.look",
              "ctl": "controller.animation.w6.once", "probe": "animation.w6.probe"}
test_animate = [{"spin": bit("twilight:anim", 0)}, {"bob": bit("twilight:anim", 1)}, {"look": bit("twilight:anim", 3)}, "ctl", "probe"]

files = {
    "manifest.json": json.dumps({"format_version": 2, "header": {"name": "W6 P0 spike", "description": "Twilight W6 spike test entity",
        "uuid": "6c0a7e0e-7a31-4e0b-9d5b-5a0b6a1d0a11", "version": [1, 0, patch], "min_engine_version": [1, 21, 0]},
        "modules": [{"type": "resources", "uuid": "6c0a7e0e-7a31-4e0b-9d5b-5a0b6a1d0a12", "version": [1, 0, patch]}]}),
    "textures/entity/w6_test.png": texture_png,
    "models/entity/w6_test.geo.json": json.dumps(geometry("geometry.w6_test", test_bones)),
    "models/entity/w6_big.geo.json": json.dumps(geometry("geometry.w6_big", big_bones)),
    "animations/w6.animation.json": json.dumps(animations),
    "animation_controllers/w6.ac.json": json.dumps(controllers),
    "render_controllers/w6.rc.json": json.dumps(renders),
    "entity/w6_test.entity.json": json.dumps(entity("twilight:m_test", "geometry.w6_test", test_anims, test_animate, "controller.render.w6_test")),
    "entity/w6_big.entity.json": json.dumps(entity("twilight:m_big", "geometry.w6_big", {"sway": "animation.w6.sway"}, ["sway"], "controller.render.w6_big")),
    "entity/w6_plain.entity.json": json.dumps(entity("twilight:m_plain", "geometry.w6_test", {}, [], "controller.render.w6_plain")),
    "entity/w6_rcprop.entity.json": json.dumps(entity("twilight:m_rcprop", "geometry.w6_test", {}, [], "controller.render.w6_test")),
}
for name in ("pv", "col", "ov", "hurt"):
    files[f"entity/w6_{name}.entity.json"] = json.dumps(entity(f"twilight:m_{name}", "geometry.w6_test", {}, [], f"controller.render.w6_{name}"))
vanilla = entity("twilight:m_van", "geometry.humanoid.custom", {}, [], "controller.render.w6_van")
vanilla["minecraft:client_entity"]["description"]["textures"] = {"default": "textures/entity/steve"}
vanilla["minecraft:client_entity"]["description"]["materials"] = {"default": "entity"}
files["entity/w6_van.entity.json"] = json.dumps(vanilla)
mat = entity("twilight:m_mat", "geometry.w6_test", {}, [], "controller.render.w6_plain")
mat["minecraft:client_entity"]["description"]["materials"] = {"default": "entity"}
files["entity/w6_mat.entity.json"] = json.dumps(mat)
nb = entity("twilight:m_nb", "geometry.w6_nb", {}, [], "controller.render.w6_plain")
files["entity/w6_nb.entity.json"] = json.dumps(nb)
nbgeo = geometry("geometry.w6_nb", test_bones)
del nbgeo["minecraft:geometry"][0]["description"]["visible_bounds_width"]
del nbgeo["minecraft:geometry"][0]["description"]["visible_bounds_height"]
del nbgeo["minecraft:geometry"][0]["description"]["visible_bounds_offset"]
files["models/entity/w6_nb.geo.json"] = json.dumps(nbgeo)
for i in range(clones):
    files[f"entity/w6_c{i}.entity.json"] = json.dumps(entity(f"twilight:m_c{i}", "geometry.w6_test", test_anims, test_animate, "controller.render.w6_test"))
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for name, data in files.items():
        z.writestr(name, data)
print(out, sum(len(d) if isinstance(d, (bytes, str)) else 0 for d in files.values()), "bytes raw,", len(files), "files")
