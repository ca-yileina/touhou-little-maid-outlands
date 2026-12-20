package com.github.tartaricacid.touhoulittlemaid.block;

/**
 * <b>祭坛多方块结构</b>——数据由 {@code tools/gen_altar_structure.py} 从上游
 * 26.1 的 {@code data/touhou_little_maid/structure/altar_*.nbt} 直接生成，
 * <b>请勿手改</b>，改上游后重新跑脚本。
 *
 * <p>为什么不是运行时读 NBT：1.12.2 的 {@code Template} 是 {@code palette}（单数）
 * 格式，26.1 是 {@code palettes}（列表），文件不能直拷；而 1.12.2 的
 * {@code TemplateManager} 只认 {@code assets/<ns>/structures/} 且对 dataVersion 敏感。
 * 内联成常量既保持数据来源可追溯，又不引入运行时解析风险。
 *
 * <p>结构尺寸 8×6×8、38 个方块：6 根原木桩（3 格高）+ 一座鸟居（两根红羊毛立柱
 * 加三根横梁）。6 个柱顶（y=2 的原木）是可放置位；y=0..2 每层 8 个方块的
 * 平均坐标正好 (3,3)，合成产物固定生成在 {@code posStart + (3, 2, 3)}。
 */
public final class MaidAltarStructure {

    /** 结构里的方块种类。 */
    public enum Kind {
        /** 原木桩，对应上游 tag {@code altar_pillar}（#minecraft:logs）。 */
        PILLAR,
        /** 鸟居，对应上游 tag {@code altar_torii}（红羊毛 / 红混凝土）。 */
        TORII
    }

    /** 一个结构单元：相对结构原点的坐标 + 期望的方块种类。 */
    public record Cell(int x, int y, int z, Kind kind) {}

    /** 一个朝向下的完整结构。 */
    public record Layout(int offsetX, int offsetY, int offsetZ, Cell[] cells) {
        /** 点击方块（绝对坐标）-> 结构原点（绝对坐标）。 */
        public int originX(int clickX) { return clickX + offsetX; }
        public int originY(int clickY) { return clickY + offsetY; }
        public int originZ(int clickZ) { return clickZ + offsetZ; }

        /** 6 个柱顶：可放置物品的位置。 */
        public Cell[] itemTops() {
            return java.util.Arrays.stream(cells)
                    .filter(c -> c.y() == 2 && c.kind() == Kind.PILLAR)
                    .toArray(Cell[]::new);
        }
    }

    /** NORTH：源文件 altar_south.nbt，点击偏移 (-4, -3, 0) */
    static final Cell[] NORTH = {
            new Cell(0, 0, 2, Kind.PILLAR),
            new Cell(0, 0, 5, Kind.PILLAR),
            new Cell(0, 1, 2, Kind.PILLAR),
            new Cell(0, 1, 5, Kind.PILLAR),
            new Cell(0, 2, 2, Kind.PILLAR),
            new Cell(0, 2, 5, Kind.PILLAR),
            new Cell(1, 3, 0, Kind.TORII),
            new Cell(1, 5, 0, Kind.TORII),
            new Cell(2, 0, 0, Kind.TORII),
            new Cell(2, 0, 7, Kind.PILLAR),
            new Cell(2, 1, 0, Kind.TORII),
            new Cell(2, 1, 7, Kind.PILLAR),
            new Cell(2, 2, 0, Kind.TORII),
            new Cell(2, 2, 7, Kind.PILLAR),
            new Cell(2, 3, 0, Kind.TORII),
            new Cell(2, 4, 0, Kind.TORII),
            new Cell(2, 5, 0, Kind.TORII),
            new Cell(3, 3, 0, Kind.TORII),
            new Cell(3, 5, 0, Kind.TORII),
            new Cell(4, 3, 0, Kind.TORII),
            new Cell(4, 5, 0, Kind.TORII),
            new Cell(5, 0, 0, Kind.TORII),
            new Cell(5, 0, 7, Kind.PILLAR),
            new Cell(5, 1, 0, Kind.TORII),
            new Cell(5, 1, 7, Kind.PILLAR),
            new Cell(5, 2, 0, Kind.TORII),
            new Cell(5, 2, 7, Kind.PILLAR),
            new Cell(5, 3, 0, Kind.TORII),
            new Cell(5, 4, 0, Kind.TORII),
            new Cell(5, 5, 0, Kind.TORII),
            new Cell(6, 3, 0, Kind.TORII),
            new Cell(6, 5, 0, Kind.TORII),
            new Cell(7, 0, 2, Kind.PILLAR),
            new Cell(7, 0, 5, Kind.PILLAR),
            new Cell(7, 1, 2, Kind.PILLAR),
            new Cell(7, 1, 5, Kind.PILLAR),
            new Cell(7, 2, 2, Kind.PILLAR),
            new Cell(7, 2, 5, Kind.PILLAR),
    };

    /** SOUTH：源文件 altar_north.nbt，点击偏移 (-3, -3, -7) */
    static final Cell[] SOUTH = {
            new Cell(0, 0, 2, Kind.PILLAR),
            new Cell(0, 0, 5, Kind.PILLAR),
            new Cell(0, 1, 2, Kind.PILLAR),
            new Cell(0, 1, 5, Kind.PILLAR),
            new Cell(0, 2, 2, Kind.PILLAR),
            new Cell(0, 2, 5, Kind.PILLAR),
            new Cell(1, 3, 7, Kind.TORII),
            new Cell(1, 5, 7, Kind.TORII),
            new Cell(2, 0, 0, Kind.PILLAR),
            new Cell(2, 0, 7, Kind.TORII),
            new Cell(2, 1, 0, Kind.PILLAR),
            new Cell(2, 1, 7, Kind.TORII),
            new Cell(2, 2, 0, Kind.PILLAR),
            new Cell(2, 2, 7, Kind.TORII),
            new Cell(2, 3, 7, Kind.TORII),
            new Cell(2, 4, 7, Kind.TORII),
            new Cell(2, 5, 7, Kind.TORII),
            new Cell(3, 3, 7, Kind.TORII),
            new Cell(3, 5, 7, Kind.TORII),
            new Cell(4, 3, 7, Kind.TORII),
            new Cell(4, 5, 7, Kind.TORII),
            new Cell(5, 0, 0, Kind.PILLAR),
            new Cell(5, 0, 7, Kind.TORII),
            new Cell(5, 1, 0, Kind.PILLAR),
            new Cell(5, 1, 7, Kind.TORII),
            new Cell(5, 2, 0, Kind.PILLAR),
            new Cell(5, 2, 7, Kind.TORII),
            new Cell(5, 3, 7, Kind.TORII),
            new Cell(5, 4, 7, Kind.TORII),
            new Cell(5, 5, 7, Kind.TORII),
            new Cell(6, 3, 7, Kind.TORII),
            new Cell(6, 5, 7, Kind.TORII),
            new Cell(7, 0, 2, Kind.PILLAR),
            new Cell(7, 0, 5, Kind.PILLAR),
            new Cell(7, 1, 2, Kind.PILLAR),
            new Cell(7, 1, 5, Kind.PILLAR),
            new Cell(7, 2, 2, Kind.PILLAR),
            new Cell(7, 2, 5, Kind.PILLAR),
    };

    /** EAST：源文件 altar_west.nbt，点击偏移 (-7, -3, -4) */
    static final Cell[] EAST = {
            new Cell(0, 0, 2, Kind.PILLAR),
            new Cell(0, 0, 5, Kind.PILLAR),
            new Cell(0, 1, 2, Kind.PILLAR),
            new Cell(0, 1, 5, Kind.PILLAR),
            new Cell(0, 2, 2, Kind.PILLAR),
            new Cell(0, 2, 5, Kind.PILLAR),
            new Cell(2, 0, 0, Kind.PILLAR),
            new Cell(2, 0, 7, Kind.PILLAR),
            new Cell(2, 1, 0, Kind.PILLAR),
            new Cell(2, 1, 7, Kind.PILLAR),
            new Cell(2, 2, 0, Kind.PILLAR),
            new Cell(2, 2, 7, Kind.PILLAR),
            new Cell(5, 0, 0, Kind.PILLAR),
            new Cell(5, 0, 7, Kind.PILLAR),
            new Cell(5, 1, 0, Kind.PILLAR),
            new Cell(5, 1, 7, Kind.PILLAR),
            new Cell(5, 2, 0, Kind.PILLAR),
            new Cell(5, 2, 7, Kind.PILLAR),
            new Cell(7, 0, 2, Kind.TORII),
            new Cell(7, 0, 5, Kind.TORII),
            new Cell(7, 1, 2, Kind.TORII),
            new Cell(7, 1, 5, Kind.TORII),
            new Cell(7, 2, 2, Kind.TORII),
            new Cell(7, 2, 5, Kind.TORII),
            new Cell(7, 3, 1, Kind.TORII),
            new Cell(7, 3, 2, Kind.TORII),
            new Cell(7, 3, 3, Kind.TORII),
            new Cell(7, 3, 4, Kind.TORII),
            new Cell(7, 3, 5, Kind.TORII),
            new Cell(7, 3, 6, Kind.TORII),
            new Cell(7, 4, 2, Kind.TORII),
            new Cell(7, 4, 5, Kind.TORII),
            new Cell(7, 5, 1, Kind.TORII),
            new Cell(7, 5, 2, Kind.TORII),
            new Cell(7, 5, 3, Kind.TORII),
            new Cell(7, 5, 4, Kind.TORII),
            new Cell(7, 5, 5, Kind.TORII),
            new Cell(7, 5, 6, Kind.TORII),
    };

    /** WEST：源文件 altar_east.nbt，点击偏移 (0, -3, -3) */
    static final Cell[] WEST = {
            new Cell(0, 0, 2, Kind.TORII),
            new Cell(0, 0, 5, Kind.TORII),
            new Cell(0, 1, 2, Kind.TORII),
            new Cell(0, 1, 5, Kind.TORII),
            new Cell(0, 2, 2, Kind.TORII),
            new Cell(0, 2, 5, Kind.TORII),
            new Cell(0, 3, 1, Kind.TORII),
            new Cell(0, 3, 2, Kind.TORII),
            new Cell(0, 3, 3, Kind.TORII),
            new Cell(0, 3, 4, Kind.TORII),
            new Cell(0, 3, 5, Kind.TORII),
            new Cell(0, 3, 6, Kind.TORII),
            new Cell(0, 4, 2, Kind.TORII),
            new Cell(0, 4, 5, Kind.TORII),
            new Cell(0, 5, 1, Kind.TORII),
            new Cell(0, 5, 2, Kind.TORII),
            new Cell(0, 5, 3, Kind.TORII),
            new Cell(0, 5, 4, Kind.TORII),
            new Cell(0, 5, 5, Kind.TORII),
            new Cell(0, 5, 6, Kind.TORII),
            new Cell(2, 0, 0, Kind.PILLAR),
            new Cell(2, 0, 7, Kind.PILLAR),
            new Cell(2, 1, 0, Kind.PILLAR),
            new Cell(2, 1, 7, Kind.PILLAR),
            new Cell(2, 2, 0, Kind.PILLAR),
            new Cell(2, 2, 7, Kind.PILLAR),
            new Cell(5, 0, 0, Kind.PILLAR),
            new Cell(5, 0, 7, Kind.PILLAR),
            new Cell(5, 1, 0, Kind.PILLAR),
            new Cell(5, 1, 7, Kind.PILLAR),
            new Cell(5, 2, 0, Kind.PILLAR),
            new Cell(5, 2, 7, Kind.PILLAR),
            new Cell(7, 0, 2, Kind.PILLAR),
            new Cell(7, 0, 5, Kind.PILLAR),
            new Cell(7, 1, 2, Kind.PILLAR),
            new Cell(7, 1, 5, Kind.PILLAR),
            new Cell(7, 2, 2, Kind.PILLAR),
            new Cell(7, 2, 5, Kind.PILLAR),
    };

    private static final Layout[] BY_FACING = new Layout[4];

    static {
        // 索引对齐 net.minecraft.util.EnumFacing.getHorizontalIndex()：
        // SOUTH=0, WEST=1, NORTH=2, EAST=3
        BY_FACING[0] = new Layout(-4, -3, 0, NORTH);
        BY_FACING[1] = new Layout(0, -3, -3, WEST);
        BY_FACING[2] = new Layout(-3, -3, -7, SOUTH);
        BY_FACING[3] = new Layout(-7, -3, -4, EAST);
    }

    /**
     * @param horizontalIndex {@code EnumFacing.getHorizontalIndex()}（0=SOUTH 1=WEST 2=NORTH 3=EAST）
     */
    public static Layout of(int horizontalIndex) {
        return BY_FACING[Math.floorMod(horizontalIndex, 4)];
    }

    /** 合成产物生成点：结构原点 + (3, 2, 3)，与柱身各层的对称中心一致。 */
    public static final int CENTRE_DX = 3;
    public static final int CENTRE_DY = 2;
    public static final int CENTRE_DZ = 3;

    /**
     * 核心方块距结构原点的高度。
     *
     * <p><b>不要和 {@link #CENTRE_DY} 混用</b>：那个是「产物从哪冒出来」（第 3 层，
     * 与柱身对称中心齐平），这个是「承载 TE 的隐形方块在哪」—— 结构共 6 层
     * (y=0..5)，核心必须放在第 5 层 (y=4) 的空中，否则会与柱顶的鸟居抢同一格。
     *
     * <p>以前这个 4 在 {@code MaidAltarBuilder#buildOne} 里是硬编码的，
     * {@code TileEntityMaidAltar#readFromNBT} 的兜底又要再写一遍 —— 两处只要
     * 有一处改错，祭坛的渲染原点就会整体偏一层。提到这里由两处共用。
     */
    public static final int CORE_DY = 4;

    private MaidAltarStructure() {}
}
