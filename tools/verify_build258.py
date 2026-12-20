"""校验清单中全部原生几何、预处理、模型分派与姿态。可提供原始上游模型包交叉验证。"""
import json
import os
from pathlib import Path
from zipfile import ZipFile

from maid_geometry import ASSETS, MODELS, NATIVE_PATHS
from convert_bedrock_packs import normalize_geo

ROOT = ASSETS.parents[3]
CLIENT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client"
assert len(MODELS) == 234 and sum(m["kind"] == "BEDROCK" for m in MODELS) == 207
assert len(NATIVE_PATHS) == 205
source = os.environ.get("TLM_UPSTREAM_2612_ZIP")
archive = ZipFile(source) if source else None
if archive:
    from PIL import Image
    import numpy as np
    from io import BytesIO
    prefix = ("TouhouLittleMaid-26.1-73673c66db4f43bb8f1e750611e3af3696d20bb5/"
              "src/main/resources/assets/touhou_little_maid/tlm_custom_pack/touhou_little_maid-1.0.0/assets/")
    reference = {m["model_id"]: m for n in archive.namelist()
                 if n.startswith(prefix) and n.endswith("/maid_model.json")
                 for m in json.loads(archive.read(n))["model_list"]}
    assert set(reference) == {m["model_id"] for m in MODELS}
    for m in MODELS:
        ref = reference[m["model_id"]]
        assert m["scale"] == ref.get("render_entity_scale", 1), m["model_id"]
        assert m.get("render_item_scale", 1) == ref.get("render_item_scale", 1), m["model_id"]
        path = m["texture"].replace(":", "/")
        original = np.asarray(Image.open(BytesIO(archive.read(prefix + path))).convert("RGBA"))
        actual = np.asarray(Image.open(ASSETS / path).convert("RGBA"))
        assert np.array_equal(original[:, :, 3], actual[:, :, 3]), path
        visible = original[:, :, 3] >= 8
        assert np.array_equal(original[visible], actual[visible]), path
cubes = []
for path in sorted(NATIVE_PATHS):
    doc = json.loads(path.read_bytes())
    bones = doc["minecraft:geometry"][0]["bones"]
    if archive:
        raw = json.loads(archive.read(prefix + path.relative_to(ASSETS).as_posix()))
        ref = normalize_geo(raw, None)["minecraft:geometry"][0]["bones"]
        keys = ("name", "parent", "pivot", "rotation", "mirror", "cubes")
        assert [[b.get(k) for k in keys] for b in ref] == [[b.get(k) for k in keys] for b in bones], path
    cubes.extend(c for b in bones for c in b.get("cubes", []))
assert len(cubes) == 17984
assert sum("inflate" in c for c in cubes) == 2832
assert sum(c.get("inflate", 0) < 0 for c in cubes) == 1936
assert sum("rotation" in c and "pivot" in c for c in cubes) == 229
assert sum(isinstance(c["uv"], list) for c in cubes) == 17635
sample = {"uv": [0, 47], "inflate": -12, "pivot": [0, 2, 0], "rotation": [0, 25, 0]}
doc = {"minecraft:geometry": [{"bones": [{"cubes": [dict(sample)]}]}]}
assert normalize_geo(doc, None)["minecraft:geometry"][0]["bones"][0]["cubes"][0] == sample
animation = (CLIENT / "BedrockAnimation.java").read_text()
assert animation.index('!name.equals("legRight")') < animation.index("String fz = fuzzyBone(name)")
assert 'nb.contains("leggings")' in animation and 'nb.contains("positioning")' in animation
renderer = (CLIENT / "bedrock/BedrockNativeRenderer.java").read_text()
state = (CLIENT / "MaidRenderState.java").read_text()
assert "COLOR_BUF.flip()" not in state and "COLOR_BUF.get(3)" in state
assert "MaidRenderState.beginCutout()" in renderer and "MaidRenderState.endCutout()" in renderer
assert "POSITION_TEX_COLOR_NORMAL" in renderer and ".normal(nx, ny, nz)" in renderer
assert "GlStateManager.pushMatrix()" not in renderer
print("PASS 207 条目，205 份几何，17984 个方块，2832 处 inflate，229 处局部变换")
if archive:
    archive.close()
    print("PASS 已对照上游 26.1 @73673c66 全部原生骨骼和方块、234 项贴图可见像素及缩放")
