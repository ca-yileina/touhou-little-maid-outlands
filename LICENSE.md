# 许可（License）

本项目是 [Touhou Little Maid](https://github.com/TartaricAcid/TouhouLittleMaid) 的**非官方**
Minecraft 1.12.2 / Outlands 移植，许可沿用上游：

| 部分 | 许可 |
|---|---|
| Java 代码（含移植新增代码） | **MIT** |
| 美术 / 音频 / 模型 / 语言文件等资源 | **CC BY-NC-SA 4.0** |
| 第三方依赖（GeckoLib、McLib、象棋引擎等） | 见 [`licenses/`](licenses/) |

上游许可信息来源：上游 `gradle.properties` 的 `mod_license = MIT / CC BY-NC-SA 4.0`。

---

## MIT License（代码）

Copyright (c) TartaricAcid and contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

---

## CC BY-NC-SA 4.0（资源）

美术、音频、模型、语言文件等资源采用
[Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International](https://creativecommons.org/licenses/by-nc-sa/4.0/)。
要点（以官方文本为准）：

- **署名**：需注明原作者 TartaricAcid 及贡献者；
- **非商业**：不得用于商业目的；
- **相同方式共享**：修改后的资源须以相同许可分发。

---

## 注意事项

1. **非官方项目**：与上游作者 tartaricacid、Outlands / Cleanroom 团队均无隶属关系，
   不代表其立场，也不受其支持。
2. **GPL-2.0 组件**：`licenses/chess` 与 `licenses/xqwlight` 为中国象棋引擎，采用 **GPL-2.0**，
   被棋盘游戏任务引用。若整体公开分发，需自行评估 GPL 的传染性影响，或移除该部分实现。
3. **`libs/SauriaLib-3.2.0-outlands-test.jar`**：GeckoLib 3 的 1.12.2 分叉，版权归其作者，
   不属于本项目产物，仅因编译期需要而随仓库提供。
4. **上游源码不在本仓库内**。需要对照实现时请自行获取上游 26.1.2 源码
   （可用 `tools/fetch_261_reference.py` 拉取到本地参考目录）。
