"""按清单划分原生几何和需要预处理的资源。"""
import json
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets"
MODELS = json.loads((ASSETS / "touhou_little_maid/maid_models.json").read_text("utf-8"))["models"]
NATIVE_PATHS = {ASSETS / m["geo"].replace(":", "/", 1) for m in MODELS if m["kind"] == "BEDROCK"}


def compatibility_view(doc, bedrock=False):
    """旧版逐面 UV 验证只读取兼容路径的内存副本，禁止写回原生数据。

    与运行时 GeoCompat.adapt 同步到 r16：补完缺面后，作者声明的 uv_size==[0,0]
    面按模型类型落位（settle_flat_faces）。bedrock=True 用于 NATIVE_PATHS 里的
    BEDROCK 来源模型：游戏里它们走原生引擎，零尺寸面照上游跳过，兼容视图只是
    给旧门禁对照，所以同样改写成缺面占位；默认 False 是 GECKO 语义（照画）。
    """
    from convert_boxuv_to_perface import convert_doc, inherit_bone_mirror
    from convert_bedrock_packs import fill_missing_faces, settle_flat_faces
    inherit_bone_mirror(doc)
    convert_doc(doc)
    fill_missing_faces(doc, None)
    settle_flat_faces(doc, bedrock)
    return doc
