# build202 旋转/UV 语义审计（推翻 build201）

> 证据等级：真实 SauriaLib 3.2.0 字节码 + 真实 `Converter→GeoBuilder` 解析 dump +
> 上游 26.1.2 源码逐行对照。**不使用任何自写离线渲染器作为结论依据**。

## 1. 背景

build201 声称「SauriaLib 对 rotation 三分量原样保留，故需对 Y/Z 取负补偿」，
并据此在 `MaidGeoModel.getModel` 里对下载 Bedrock 包做了
`compensateRotationForSauriaLib`（Y/Z 取负）。用户反馈「修了之后反而更严重、
一堆图形错误、依旧白裙」，触发本次重查。

## 2. 决定性证据

### 2.1 真实 SauriaLib `createFromPojoCube` 字节码

```
javap -c -p software.bernie.geckolib3.geo.render.built.GeoCube.class
  ...
  198: getRotation()
  205: VectorUtils.convertDoubleToFloat -> Vector3f (slot 12)
  210: aload 12; getfield x; ldc -1.0f; fmul; putfield x     // rotation.x *= -1
  222: aload 12; getfield y; ldc -1.0f; fmul; putfield y     // rotation.y *= -1
  234..278: getX/Y/Z -> Math.toRadians -> setX/Y/Z           // rotation.z 仅转弧度，不变
  291: pivot.x *= -1
```

**结论**：SauriaLib 对 `rotation` 是 **X 取负、Y 取负、Z 不变**，pivot.x 取负。
build201 的「三分量原样」前提错误。

### 2.2 真实解析 dump（不是模拟）

用真实 jar + `Converter.fromJsonString` + `RawGeometryTree.parseHierarchy` +
`new GeoBuilder().constructGeoModel()` 解析 Elaina，读取 `GeoBone.getRotationX/Y/Z()`：

| bone | 原始 JSON rotation | SauriaLib 内部（度） | 变换 |
|------|-------------------|---------------------|------|
| ahoge | `[0,-60,0]` | `(0,+60,0)` | Y 取负 |
| bone149 | `[-90,-82.5,90]` | `(+90,+82.5,+90)` | X/Y 取负，Z 不变 |

与 2.1 字节码完全一致。

### 2.3 build201 补偿错在哪

build201 对 `rotation[1]/[2]`（Y/Z）取负。对照真实语义：
- X：SauriaLib 已取负，build201 从未补偿 → 保持 SauriaLib 语义（这部分"碰巧没动"）；
- Y：SauriaLib 取负 + build201 再取负 → 相对原始**反转**；
- Z：SauriaLib 不动 + build201 取负 → 相对原始**反转**。

即 build201 实际改动的是 **Y 和 Z**，而 SauriaLib 已经隐式处理的是 **X 和 Y**。
分量完全错配。这是"一堆图形错误 / 袍子主体翻到背面只剩两个角"的直接原因。

### 2.4 为什么根本不该补偿

- 上游 `simplebedrockmodel.BedrockModelUtil.convertRotation` = `degree*PI/180`（原样弧度），
  但它的 `convertPivot` / `convertOrigin` 走另一套坐标约定（y 轴 `24-pivot`、
  origin y 反转等），与 SauriaLib 的 X 镜像约定**视觉语义对齐**。
  「内部 rotation 数值相等」从来不是目标。
- 内置 234 个模型原样 rotation 交给 SauriaLib 渲染正常；构建期脚本
  `convert_gecko_pack.py` 从不补偿 rotation（只删 uv_rotation）。
- 下载包与内置包走完全相同的 `Converter→RawGeometryTree→GeoBuilder` 链路。
  没有任何证据支持下载包需要特殊补偿。

### 2.5 Box UV 展开本来就是正确的（顺带澄清）

用真实 SauriaLib 解析 adapt 后的 Elaina，dump 每 quad 顶点 UV（×256 像素）：

```
bone61 size=(2,3,0) west  UV=(64,20)(64,20)(64,23)(64,23)
                   east  UV=(66,20)(66,20)(66,23)(66,23)
                   north UV=(66,20)(64,20)(64,23)(66,23)
```

对照上游 `BedrockCubeBox`：dx=2,dy=3,dz=0；
`uvs[0]=64,uvs[1]=64,uvs[2]=66,uvs[3]=68,uvs[4]=66,uvs[5]=68,uvs[6]=20,uvs[7]=20,uvs[8]=23`；
`UV_ORDER_NO_MIRROR` west={0,1,7,8}→(64,20)(64,20)(64,23)(64,23)、
north={1,2,7,8}→(66,20)(64,20)(64,23)(66,23)。**逐顶点一致**。
build195–200 反复修改的 Box UV 展开公式没有错，不要再动。

### 2.6 「纯红袍」对象存疑（更正 build201 夸大）

上传包 `elaina.png` 与 fixture MD5 均为 `9df8fca3531c2c909e0798fa6934e719`。真实颜色统计：

- 主色：深灰 `(44,44,52)`×1285、紫灰 `(118,100,139)`×478、白 `(255,255,255)`×450；
- 宽松口径红色系（r>g+30,r>b+20,r>70）仅 537 像素；严格口径 (r>180,g<100,b<100) 仅 4 像素；
- `elaina` / `elaina_casual_1` / `elaina_casual_2` 三张贴图**逐像素相同**（灰蓝紫魔女装）；
- 唯一明显红的是 `elaina_maid`（红白女仆装，红 37 像素）与 `miss_broom`（红 153 像素）。

build201 所称「酒红 2582 像素 / 青色 (46,248,233)」与实际不符。
**这份包里没有「纯红袍」皮肤**，用户对比的红袍图需进一步核对来源（可能是另一模型/另一版本贴图）。

## 3. 处置

1. 删除 `MaidGeoModel.getModel` 的 `compensateRotationForSauriaLib` 调用；
2. 删除 `GeoCompat` 的 `compensateRotationForSauriaLib` / `negateIndex` / `compensateBones`；
3. 删除 `DynamicGeoStore` 的 `bedrockPaths` 字段 / `isBedrock()` / `clear()` 清理；
4. 重写 `verify_rotation_compensation.py` 为「禁止补偿」门禁（17 条），纳入 CI；
5. 撤销补偿后跑真实取证，目录 `/workspace/elaina-build202-取证/`。

## 4. 复现命令

```bash
# 反编译证据
javap -c -p software.bernie.geckolib3.geo.render.built.GeoCube.class | grep -A40 createFromPojoCube
# 真实解析 dump（tools/ 下的 DumpUV.java / DumpPos.java 探针）
# 门禁
python3 tools/verify_rotation_compensation.py
```
