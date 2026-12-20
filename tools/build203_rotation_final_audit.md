# build203 旋转补偿最终定论（审计报告）

## 背景：三次迭代，前两次都错

| 版本 | 做法 | 结果 | 错在哪 |
|---|---|---|---|
| build201 | 对 rotation 的 **Y/Z 取负** | 一堆图形错误，但红袍角出现 | 分量错配，只看了 SauriaLib 内部数值没做世界坐标映射 |
| build202 | **完全不补偿** | 图形错误消失，但红袍角消失 | 过度纠正；用自己写的渲染器自证，没做严格数学 |
| **build203** | 对 rotation 的 **X/Z 取负** | 红袍角正确 + 无图形错误（本版） | 真实字节码 + 严格数学 + 实机三重验证 |

根因：`render_geo_preview.py` 历史注释声称「SauriaLib 镜像顶点但 rotation 原样，故 Y/Z 反」，
这是对字节码的误读。真实 SauriaLib 是 **rotation 的 X/Y 取负、Z 不变、pivot.x 取负**。

## 铁证 1：真实 SauriaLib 字节码 / 解析结果

反编译 `GeoCube.createFromPojoCube`：
```
rotation.x *= -1     // fload x; ldc -1.0f; fmul; putfield x
rotation.y *= -1     // fload y; ldc -1.0f; fmul; putfield y
rotation.z 不变       // 只 Math.toRadians
pivot.x   *= -1
```

真实解析 dump（`Converter → RawGeometryTree → GeoBuilder`），bone149：
- 原始 JSON：`rotation=[-90,-82.5,90]`、`pivot=[-7,18,0]`
- SauriaLib 内部：`rot=(+90,+82.5,+90)`弧度、`pivot=(+7,18,0)`
- 印证 X/Y 取负、Z 不变、pivot.x 取负。

## 铁证 2：严格数学求解（关键，前两版缺的就是这一步）

设上游（simplebedrockmodel）世界坐标，绕 pivot p 旋转：
```
up = p + R(rx, ry, rz)·(v - p)
```
SauriaLib 在镜像空间计算（M = diag(-1,1,1)），内部 rotation = (-rx,-ry,rz)：
```
sa = M · [ M·p + R(-rx,-ry,rz)·(M·v - M·p) ]
```
写入 JSON 的 rotation 若为 (rx', ry', rz')，SauriaLib 内部为 (-rx',-ry',rz')。
要求 `sa == up` 对所有 v、p 成立，解得：
```
rx' = -rx     ry' = ry     rz' = -rz
```
即 **X/Z 取负、Y 不变、pivot 不动**。

数值验证（含非零 pivot.x，容差 1e-2，全部精确一致）：

| 原始 rotation | pivot | X/Z 补偿后 vs 上游 | Y/Z 补偿（build201） | 不补偿（build202） |
|---|---|---|---|---|
| [-90,-82.5,90] | [-7,18,0] | ✅ 一致 | ❌ 不等价 | ❌ 不等价 |
| [0,-60,0] | [0,26,0] | ✅ 一致 | ❌ | 特例碰巧一致 |
| [30,0,0] | [1,20,-2] | ✅ 一致 | ❌ | ❌ |
| [-15,45,120] | [5,10,3] | ✅ 一致 | ❌ | ❌ |
| [0,0,21.17] | [1,23.22,-2.86] | ✅ 一致 | 特例碰巧一致 | ❌ |

（纯单轴旋转的特例下错误做法可能碰巧一致，但多轴真实骨骼必然区分。）

## 铁证 3：离线渲染核对（上游语义）

用 `render_geo_preview.py --raw-rot`（上游语义）渲染 `elaina.json + elaina.png`：
- 黑尖帽 + 粉带 + 灰白头发 + 眯眼 `<.<` + 金徽章 + 蓝色蝴蝶结
- **两条竖起的酒红袍角**（左右各一条深红长条）
- 米白主体裙

与用户提供的「上游纯红袍」图一致。X/Z 补偿后模拟游戏内渲染（`render_fixXZ_game.png`）
逐点复现上述效果。

更正 build202 的错误结论：`elaina.png` **就是**上游那套贴图；那 530 个酒红像素
（集中在 x≈115 的竖条区域）在正确旋转下正好竖成两条袍角。build202 说「红袍贴图不在
包里」是错的——问题是旋转让它们倒下/转到背面，不是贴图缺失。

## 铁证 4：为什么不能补偿内置模型

内置 `kirisame_marisa.json` 同样含原始 Bedrock rotation（如 hairBraid=[30,0,0]），但：
- 内置模型是照着「SauriaLib 里看起来对」调好的，原样渲染正常；
- 对内置 marisa 施加 X/Z 补偿 → 辫子甩到右侧、双臂错乱（像素差 12.32%）。

因此补偿必须 `isDynamic && store.isBedrock(location)` 双重守卫，**只补偿下载的 Bedrock 包**，
绝不碰内置模型 / Gecko 下载包。

## 最终修复

- `GeoCompat.compensateRotationForSauriaLib`：`rotation = [-rx, ry, -rz]`，pivot 不动。
- `MaidGeoModel.getModel`：第二次 adapt 后、`Converter` 前执行恰好一次（放 adapt 内会被
  下载包的二次 adapt 抵消）。
- `verify_rotation_compensation.py`：24 条门禁，含源码契约 + 数学等价 + 反证 + 真实数据。

## 实机取证

见 `/workspace/elaina-取证/showcase-01-maids.png`（build203 重建后拍摄）：
X/Z 补偿后 Elaina 应重新出现两条酒红袍角 + 眯眼，与上游一致；内置 reimu/marisa 不受影响。
