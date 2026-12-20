package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.bridge.FarmersFutureDelight;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * <b>采蜜执行器</b>（{@code honey}）—— 收割成熟的 FFD 蜂巢，不破坏方块、不放飞蜜蜂。
 *
 * <p>移植自 backport.5，按本工程范式重写入库与导航：
 * <ul>
 *   <li>蜂巢来源：遍历已加载 chunk 的 TileEntity，{@link FarmersFutureDelight#isHive} 判定；</li>
 *   <li>成熟度：{@code IBlockState#getComparatorInputOverride >= 5}（原版红石比较器口径）；</li>
 *   <li>剪刀主手 → 取 3 个蜂巢并损耗 1 耐久；玻璃瓶 → 取 1 瓶蜂蜜并消耗瓶子；</li>
 *   <li>空蜂巢：{@link FarmersFutureDelight#emptyHive} 写回 tile 的 honeyLevel（仅 setBlockState 会在下一 tick 回满）；</li>
 *   <li>入库走 {@code MaidInventory#absorb}，装不下则不收割（不做凭空消失的假实现）。</li>
 * </ul>
 *
 * <p>1.12.2 没有蜂巢 POI 索引，只扫描已加载 chunk；未加载区域不触发强制加载，
 * 与上游「只看 loaded chunk」的克制策略一致。该任务由
 * {@code MaidTaskExecutors.registerContentBridges()} 在 FFD 蜂巢注册成功后条件注册。
 */
public final class HoneyTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<BlockPos> approach = new ApproachMemory<>();


    /** 到达蜂巢的水平距离平方阈值（约 2 格）。 */
    private static final double REACH_SQ = 4.0D;
    /** 扫描冷却（tick）。 */
    private static final int SCAN_COOLDOWN = 100;
    /** 任务默认搜索半径（用户未改工作范围档位时）。 */
    private static final double SEARCH_RANGE = 10.0D;

    private long nextScan;
    private BlockPos target;

    @Override
    public String taskId() {
        return "honey";
    }

    @Override
    public void reset() {
        approach.clear();
        this.nextScan = 0;
        this.target = null;
    }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (!(world instanceof WorldServer)) return false;
        WorldServer server = (WorldServer) world;

        double range = WorkRange26.effective(maid.getRestrictRadius(), SEARCH_RANGE);
        BlockPos center = maid.isHomeModeEnable() ? maid.getRestrictCenter() : maid.getPosition();

        if (this.target != null) {
            if (!MaidTargets.take(maid, this.target) || center.distanceSq(this.target) > range * range || !isRipe(server, this.target)) {
                this.target = null;
            } else if (distanceSq(maid, this.target) < REACH_SQ) {
                approach.resetProgress();
                BlockPos hive = this.target;
                this.target = null;
                this.nextScan = (long) maid.ticksExisted + 20;
                return collect(maid, server, hive);
            } else {
                // 抢占时调度器会释放旧路径。复工后重新寻路，不能把中断当成不可达。
                if (WorkNavigation.walk(maid, this.target, approach, 0.6D)) return true;
                this.target = null;
                this.nextScan = 0;
                return false;
            }
        }

        if (maid.ticksExisted < this.nextScan) return false;
        this.nextScan = (long) maid.ticksExisted + SCAN_COOLDOWN;

        // 没有剪刀、也没有玻璃瓶时不做无用扫描
        boolean hasShears = maid.getHeldItemMainhand().getItem() instanceof ItemShears
                || maid.getMaidInventory().has(Items.SHEARS);
        if (!hasShears && bottle(maid).isEmpty()) return false;
        // 保证主手真拿着工具（渲染层可见），与剪毛/挤奶任务一致
        if (hasShears) {
            maid.equipFromBackpack(stack -> !stack.isEmpty() && stack.getItem() instanceof ItemShears);
        }

        List<BlockPos> hives = scanRipeHives(server, center, (int) Math.ceil(range));
        hives.sort(Comparator.comparingDouble(pos -> distanceSq(maid, pos)));
        for (BlockPos pos : hives) {
            if (approach.blocked(pos, maid.ticksExisted) || !MaidTargets.available(maid, pos)) continue;
            if (!MaidTargets.take(maid, pos)) continue;
            if (distanceSq(maid, pos) < REACH_SQ) {
                return collect(maid, server, pos);
            }
            if (WorkNavigation.walk(maid, pos, approach, 0.6D)) {
                this.target = pos;
                return true;
            }
        }
        return false;
    }

    /** 扫描已加载 chunk 中成熟的 FFD 蜂巢。 */
    private static List<BlockPos> scanRipeHives(WorldServer world, BlockPos center, int radius) {
        List<BlockPos> hives = new ArrayList<>();
        int minX = (center.getX() - radius) >> 4;
        int maxX = (center.getX() + radius) >> 4;
        int minZ = (center.getZ() - radius) >> 4;
        int maxZ = (center.getZ() + radius) >> 4;
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                Chunk chunk = world.getChunkProvider().getLoadedChunk(cx, cz);
                if (chunk == null) continue;
                for (TileEntity tile : chunk.getTileEntityMap().values()) {
                    BlockPos pos = tile.getPos();
                    if (center.distanceSq(pos) <= (long) radius * radius
                            && isRipe(world, pos)) {
                        hives.add(pos);
                    }
                }
            }
        }
        return hives;
    }

    private static double distanceSq(EntityMaid maid, BlockPos pos) {
        return pos.distanceSqToCenter(maid.posX, maid.posY, maid.posZ);
    }

    /** 方块仍加载、仍是蜂巢、且红石比较器输出 >= 5（成熟）。 */
    static boolean isRipe(WorldServer world, BlockPos pos) {
        if (!world.isBlockLoaded(pos)) return false;
        TileEntity tile = world.getTileEntity(pos);
        if (!FarmersFutureDelight.isHive(tile)) return false;
        IBlockState state = world.getBlockState(pos);
        return state.getComparatorInputOverride(world, pos) >= 5;
    }

    /** 找一个玻璃瓶：优先双手，其次背包。 */
    private static ItemStack bottle(EntityMaid maid) {
        for (EnumHand hand : EnumHand.values()) {
            ItemStack held = maid.getHeldItem(hand);
            if (held.getItem() == Items.GLASS_BOTTLE) return held;
        }
        int slot = maid.getMaidInventory().findSlot(Items.GLASS_BOTTLE);
        return slot < 0 ? ItemStack.EMPTY : maid.getMaidInventory().getStackInSlot(slot);
    }

    /** 真正收割：产出必须先能全部装进背包，否则不空蜂巢、不消耗工具。 */
    private static boolean collect(EntityMaid maid, WorldServer world, BlockPos pos) {
        TileEntity hive = world.getTileEntity(pos);
        if (!FarmersFutureDelight.isHive(hive)) return false;

        boolean shear = maid.getHeldItemMainhand().getItem() instanceof ItemShears;
        ItemStack output = ItemStack.EMPTY;
        Item honeycomb = FarmersFutureDelight.item("honeycomb");
        if (shear && honeycomb != null) {
            ItemStack comb = new ItemStack(honeycomb, 3);
            // build220：对齐大佬版——剪刀产出（3 个蜂巢）装不下时不要直接罢工，
            // 回退到「空瓶装蜂蜜」形态。背包接近满是常见场景，有瓶子就该能取蜜。
            if (maid.getMaidInventory().canFit(comb)) {
                output = comb;
            } else {
                shear = false; // 形态切到瓶装，下面按瓶装分支消耗空瓶、播装瓶音
            }
        }

        if (output.isEmpty()) {
            // 瓶装路径：找空瓶 + 蜂蜜瓶物品，两者缺一不可
            ItemStack bottle = bottle(maid);
            Item honeyBottle = FarmersFutureDelight.item("honey_bottle");
            if (bottle.isEmpty() || honeyBottle == null) return false;
            output = new ItemStack(honeyBottle);
        }

        // build218/220：入库预检必须用无副作用的 canFit()。旧代码用 absorb(output.copy())
        // 做预检，但 absorb 是真插入：装不下时部分已进包、蜂巢却未清空 → 物品复制；
        // 或 emptyHive 失败时产出已入包 → 同样复制。对齐大佬版 insertItemStacked(simulate=true)。
        // 蜂巢清空前先确认产出（无论蜂巢块还是蜂蜜瓶）能全装下，避免清空后产出丢失。
        if (!maid.getMaidInventory().canFit(output)) return false;
        if (!FarmersFutureDelight.emptyHive(hive)) return false;
        // 蜂巢已清空，此时真插入；canFit 已保证能全装下，remaining 必为 0。
        maid.getMaidInventory().absorb(output);

        if (shear && honeycomb != null) {
            maid.damageMainHand(1);
        } else {
            // 瓶装分支（含剪刀装不下而回退的情况）：消耗一个空瓶
            bottle(maid).shrink(1);
        }
        maid.swingArm(EnumHand.MAIN_HAND);
        SoundEvent sound = shear ? SoundEvents.ENTITY_SHEEP_SHEAR : SoundEvents.ITEM_BOTTLE_FILL;
        world.playSound(null, pos, sound, SoundCategory.BLOCKS, 1.0F, 1.0F);
        return true;
    }
}
