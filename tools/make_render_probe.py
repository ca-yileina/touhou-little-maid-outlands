"""在开发客户端的独立目录生成跨命名空间的 GECKO 对照皮肤，用完可直接移出。"""
import json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

project = Path(__file__).resolve().parents[1]
assets = project / "src/main/resources/assets/geckolib"
target = project / "run/client/tlm_custom_pack/tlm_probe.zip"
target.parent.mkdir(exist_ok=True, parents=True)
entry = dict(model_id="probe:sample", is_gecko=True, render_entity_scale=0.65,
             animation=["probe:animation/base.json", "probe:animation/test.json"])
# 所有素材均来自工程。第二个动画让尾巴在待机时偏向一侧，以检查覆盖顺序。
extra = {"animations": {"parallel7": {"loop": True, "animation_length": 1,
         "bones": {"MTail": {"rotation": [0, 65, 0]}}}}}
with ZipFile(target, "x", ZIP_DEFLATED) as z:
    z.writestr("assets/probe/maid_model.json", json.dumps({"model_list": [entry]}))
    z.write(assets/"geo/winefox.json", "assets/probe/models/entity/sample.json")
    z.write(assets/"textures/entity/winefox.png", "assets/probe/textures/entity/sample.png")
    z.write(assets/"animations/winefox.json", "assets/probe/animation/base.json")
    z.writestr("assets/probe/animation/test.json", json.dumps(extra))
print(target)
