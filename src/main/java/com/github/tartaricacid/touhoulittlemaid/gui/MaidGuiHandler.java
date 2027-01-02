package com.github.tartaricacid.touhoulittlemaid.gui;

import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage;
import com.github.tartaricacid.touhoulittlemaid.client.GuiMaidStorage;
import com.github.tartaricacid.touhoulittlemaid.client.MaidScreenFactory;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBackpack;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidStorage;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.IGuiHandler;

/**
 * <b>1.12.2 容器屏路由</b>。
 *
 * <p><b>v29 的重要变化</b>：主界面也从「纯 Screen」改成容器屏。
 * 原因很直接 —— 26.1 的 {@code AbstractMaidContainerGui} 本身就是
 * {@code AbstractContainerScreen}，护甲 4 格、主手、副手、背包 6 格全都在主界面里。
 * 我们之前把它做成纯 {@code GuiScreen}，结果界面上根本没有地方放剑和护甲，
 * 任务执行器也就无从取用工具 —— 这是「女仆不会干活」的一半原因。
 *
 * <p>现在两个界面共用同一个 {@link ContainerMaidBackpack}：
 * <ul>
 *   <li>{@link #GUI_MAID_MAIN} → {@code GuiMaidMain}（立绘 + 状态条 + 任务 + 装备/背包槽）</li>
 *   <li>{@link #GUI_MAID_BACKPACK} → 同一套 {@code GuiMaidMain}（见下方合并说明）</li>
 * </ul>
 *
 * <p>{@code x} 传的是<b>实体 id</b>，因为 1.12.2 的 {@code openGui} 只能带三个 int，
 * 用 (x, y, z) 里最自然的那个承载实体引用是社区通行做法。
 */
public class MaidGuiHandler implements IGuiHandler {

    public static final int GUI_MAID_BACKPACK = 1;
    /** 女仆主界面（容器屏）。 */
    public static final int GUI_MAID_MAIN = 2;
    /** v78 家具储物屏：openGui 的 (x,y,z) 直接是方块坐标。 */
    public static final int GUI_MAID_STORAGE = 3;
    /** v79 女仆饰品栏：对齐上游 {@code BaubleContainerScreen}，由主界面的箱子按钮进入。 */
    public static final int GUI_MAID_BAUBLE = 4;
    /** 野餐篮 / 野餐垫食物屏：x=-1 表示手持篮（y 为玩家槽位），否则 x/y/z 为中心格坐标。 */
    public static final int GUI_PICNIC_BASKET = 5;
    /** r60 无线 IO（隙间）过滤 / 黑白名单 / 槽位配置屏。 */
    public static final int GUI_WIRELESS_IO = 6;

    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == GUI_WIRELESS_IO) {
            if (!(player.getHeldItemMainhand().getItem()
                    instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO)) {
                return null;
            }
            return new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerWirelessIO(player);
        }
        if (id == GUI_PICNIC_BASKET) {
            if (x == -1) {
                int slot = y;
                if (slot < 0 || slot >= player.inventory.getSizeInventory()) {
                    slot = player.inventory.currentItem;
                }
                net.minecraft.item.ItemStack stack = player.inventory.getStackInSlot(slot);
                if (!(stack.getItem() instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket)) {
                    return null;
                }
                return new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerPicnicBasket(
                        player.inventory,
                        new com.github.tartaricacid.touhoulittlemaid.inventory.PicnicBasketItemInventory(player, slot),
                        true, slot);
            }
            com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat center =
                    com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.centerTile(
                            world, new BlockPos(x, y, z));
            if (center == null) return null;
            return new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerPicnicBasket(
                    player.inventory, center, false, -1);
        }
        if (id == GUI_MAID_STORAGE) {
            TileEntity te = world.getTileEntity(new BlockPos(x, y, z));
            if (!(te instanceof TileEntityMaidStorage storage)) return null;
            return new ContainerMaidStorage(player.inventory, storage);
        }
        if (id != GUI_MAID_BACKPACK && id != GUI_MAID_MAIN && id != GUI_MAID_BAUBLE) return null;
        Entity entity = world.getEntityByID(x);
        if (!(entity instanceof EntityMaid maid)) return null;
        if (maid.isDead || !maid.isOwnedBy(player)) return null;
        if (id == GUI_MAID_BAUBLE) {
            // y 通道带好感度解锁行数（MaidGuiOpener 编码），两侧用同一确定值建槽，
            // 不依赖客户端 dataManager 到达时序（对齐背包 v92 槽数兜底）。
            return new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBauble(
                    player.inventory, maid, y);
        }
        return new ContainerMaidBackpack(player.inventory, maid);
    }

    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == GUI_WIRELESS_IO) {
            com.github.tartaricacid.touhoulittlemaid.inventory.ContainerWirelessIO container =
                    new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerWirelessIO(player);
            player.openContainer = container;
            return new com.github.tartaricacid.touhoulittlemaid.client.GuiWirelessIO(container);
        }
        // 家具储物屏：与服务端同坐标取客户端 TileEntity 副本构造容器。
        // 下面这句 player.openContainer = container 是 v74 修好的关键契约，
        // 少了它会出现「槽位点不动 / 关窗后破坏方块异常」，新界面必须照做。
        if (id == GUI_PICNIC_BASKET) {
            com.github.tartaricacid.touhoulittlemaid.inventory.ContainerPicnicBasket container;
            if (x == -1) {
                int slot = (y >= 0 && y < player.inventory.getSizeInventory())
                        ? y : player.inventory.currentItem;
                container = new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerPicnicBasket(
                        player.inventory,
                        new com.github.tartaricacid.touhoulittlemaid.inventory.PicnicBasketItemInventory(player, slot),
                        true, slot);
            } else {
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat center =
                        com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.centerTile(
                                world, new BlockPos(x, y, z));
                if (center == null) return null;
                container = new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerPicnicBasket(
                        player.inventory, center, false, -1);
            }
            player.openContainer = container;
            return new com.github.tartaricacid.touhoulittlemaid.client.GuiPicnicBasket(container);
        }
        if (id == GUI_MAID_STORAGE) {
            TileEntity te = world.getTileEntity(new BlockPos(x, y, z));
            if (!(te instanceof TileEntityMaidStorage storage)) return null;
            ContainerMaidStorage container = new ContainerMaidStorage(player.inventory, storage);
            player.openContainer = container;
            return new GuiMaidStorage(container);
        }
        // 饰品栏：独立容器（对齐上游 BaubleContainerScreen），同样必须先
        // 把客户端 openContainer 指过去，否则点击发的是默认 windowId=0。
        if (id == GUI_MAID_BAUBLE) {
            Entity entity = world.getEntityByID(x);
            if (!(entity instanceof EntityMaid maid)) return null;
            // y = 服务端编码的好感度解锁行数；非法值回退到客户端女仆当前好感度推算。
            com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBauble bauble =
                    new com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBauble(
                            player.inventory, maid, y);
            player.openContainer = bauble;
            return new com.github.tartaricacid.touhoulittlemaid.client.GuiMaidBauble(bauble);
        }

        // ★ v92 槽数兜底：服务端在 openGui 的 y 里带了「本会话女仆侧格数」。
        //   必须在 new ContainerMaidBackpack 之前把客户端背包数组对齐 ——
        //   否则 dataManager 的等级同步只要晚到一 tick，容器就会按旧格数建，
        //   SPacketWindowItems.setAll() 按服务端槽数索引 → 越界 + 覆盖玩家背包（物品消失）。
        Entity clientMaid = world.getEntityByID(x);
        if (clientMaid instanceof EntityMaid m) m.alignClientBackpackCapacity(y);

        Object server = this.getServerGuiElement(id, player, world, x, y, z);
        if (!(server instanceof ContainerMaidBackpack container)) return null;
        // ★ 1.12.2 Forge 的关键契约（看 FMLNetworkHandler.openGui 客户端分支 +
        //   OpenGuiHandler.process 的字节码）：客户端分支只调 showGuiScreen，
        //   **不会把 player.openContainer 换成我们的容器**；随后 process 只做
        //   `player.openContainer.windowId = 服务端窗口号`。
        //
        // 不补这一句会同时出现三个实机症状：
        //   1) GuiContainer 点击发的是 inventorySlots.windowId（默认 0），
        //      服务端 openContainer.windowId=1 → 女仆背包槽位全部点不动；
        //   2) 客户端 ContainerPlayer 却被改成窗口号 1，之后玩家点自己背包 /
        //      快捷栏发的包被服务端当女仆容器槽位解析 → 物品被搬空「消失」；
        //   3) 关窗后 openContainer 状态残留 → 连破坏方块都不正常。
        //
        // 把客户端 openContainer 指向同一个容器，process 就会把正确的
        // windowId 写到它上面，点击、同步、关闭三条链路才一致。
        player.openContainer = container;

        // 背包路径不再单独开一个屏。
        //
        // 上游 Empty/Small/Middle/BigBackpackContainerScreen 全部继承
        // AbstractMaidContainerGui，画的是「底图 + 角色立绘 + 血/护甲/经验/好感 +
        // 任务区底 + 侧边栏」。本地原 GuiMaidBackpack 只 blit 了一张底图，
        // 实机左侧是一整块黑、底部快捷栏被裁（build186 真机截图 a06b）。
        // 主界面已经完整包含同一套背包区（同一个 ContainerMaidBackpack），
        // 两条入口合并到同一套屏，避免同一个容器出现两种外观。
        return MaidScreenFactory.createMainScreen(x, container);
    }
}
