package com.github.tartaricacid.touhoulittlemaid.crafting;

import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarStructure;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** r48：祭坛多方块结构数据的纯 Java 校验（4 朝向各 38 格 / 6 柱顶 / 偏移）。 */
class MaidAltarStructureTest {

    @Test
    void allFourFacingsHave38CellsAnd6PillarTops() {
        for (int facing = 0; facing < 4; facing++) {
            MaidAltarStructure.Layout layout = MaidAltarStructure.of(facing);
            assertEquals(38, layout.cells().length, "facing " + facing);
            assertEquals(6, layout.itemTops().length, "facing " + facing);
            for (MaidAltarStructure.Cell top : layout.itemTops()) {
                assertEquals(2, top.y());
                assertEquals(MaidAltarStructure.Kind.PILLAR, top.kind());
            }
        }
    }

    @Test
    void facingsRemainOffsetAlignedWithUpstreamCentrePos() {
        // BY_FACING 索引对齐 EnumFacing.getHorizontalIndex()：0=SOUTH 1=WEST 2=NORTH 3=EAST
        // 布局与偏移逐项对齐上游 MultiBlockAltar / getCenterPos。
        assertEquals(-4, MaidAltarStructure.of(0).offsetX());
        assertEquals(-3, MaidAltarStructure.of(0).offsetY());
        assertEquals(0, MaidAltarStructure.of(0).offsetZ());
        assertEquals(0, MaidAltarStructure.of(1).offsetX());
        assertEquals(-3, MaidAltarStructure.of(1).offsetY());
        assertEquals(-3, MaidAltarStructure.of(1).offsetZ());
        assertEquals(-3, MaidAltarStructure.of(2).offsetX());
        assertEquals(-3, MaidAltarStructure.of(2).offsetY());
        assertEquals(-7, MaidAltarStructure.of(2).offsetZ());
        assertEquals(-7, MaidAltarStructure.of(3).offsetX());
        assertEquals(-3, MaidAltarStructure.of(3).offsetY());
        assertEquals(-4, MaidAltarStructure.of(3).offsetZ());
    }

    @Test
    void wrappingNegativeFacingWorks() {
        assertEquals(MaidAltarStructure.of(0).offsetX(), MaidAltarStructure.of(4).offsetX());
        assertEquals(MaidAltarStructure.of(0).offsetZ(), MaidAltarStructure.of(-4).offsetZ());
    }

    @Test
    void centreAndCoreConstantsStayStable() {
        assertEquals(3, MaidAltarStructure.CENTRE_DX);
        assertEquals(2, MaidAltarStructure.CENTRE_DY);
        assertEquals(3, MaidAltarStructure.CENTRE_DZ);
        assertEquals(4, MaidAltarStructure.CORE_DY);
    }
}
