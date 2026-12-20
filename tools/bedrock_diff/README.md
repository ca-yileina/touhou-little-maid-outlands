# BEDROCK 几何对照

在工程根使用 JDK 25 执行。可传入一个或多个 BEDROCK 包路径。无参数时仅运行新版合成样例。

```bash
python3 tools/bedrock_diff/run.py /path/to/pack.zip
```

脚本从 ../参考-上游26.1.2 读取源码。独立快照可以用 TLM_UPSTREAM 指向包含 com/ 的上游根目录。依赖从 GRADLE_USER_HOME 或 ~/.gradle 缓存读取，版本见 run.py。只使用临时编译目录。输入包中的 models/entity/*.json 应全部是上游可以直接读取的 BEDROCK 几何，混合包需先单独选出对应几何。

直接编译 LegacyModelReader、NewModelReader、BedrockPart、BedrockCubeBox、BedrockCubePerFace 和相关 POJO。Minecraft 容器和顶点接口由本地适配器代替，矩阵栈使用 JOML。自研侧编译实际 BedrockNativeModel，按 drawOrder 遍历可见节点，比较四边形的变换后顶点与 UV。两组输入分别是初始姿态和根节点下移 0.3 格、指定骨骼旋转、隐藏 blink。任一顶点分量误差超过 1e-5 格或 UV 超过 1e-6、顶点数不同或空输出都会报错。

上游重名节点覆盖与本地保留重名几何的策略不同，遇到重名或声明顺序差异，应先检查顶点对应关系。此工具不执行任意包脚本，不比较 GPU 光照、剔除、半透明、装备或动画时间轴。实际动画与画面由隔离客户端单独检查。
