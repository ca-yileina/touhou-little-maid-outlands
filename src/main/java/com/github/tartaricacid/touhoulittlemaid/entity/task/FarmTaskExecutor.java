package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.block.Block;
import net.minecraft.block.BlockCocoa;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.BlockNetherWart;
import net.minecraft.block.BlockStem;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.Item;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.IPlantable;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>耕作执行器</b> —— 5 个农活任务的共同实现（farm / grass / melon / sugar_cane / cocoa）。
 *
 * <p>对齐 26.1 {@code MaidFarmTask}：扫描成熟作物 → 走到可收割距离 → 破坏 → 吸收掉落。
 * 上游的 {@code MaidFarmMoveTask} 还会做「走到田垄中间」「绕过水渠」的寻路优化，
 * 1.12.2 这里直接用 {@link MaidReachability} 直连目标，够用但不优雅。
 *
 * <p><b>v30 补上补种</b>：上游收完会消耗背包里的种子重种，v29 之前只收不种，
 * 田会慢慢空掉 —— 这是「核心玩法只做了个框架」最直观的一处。现在收割掉落物
 * 先经 {@link MaidItemPickup#absorbNearby} 进背包（小麦掉种子、胡萝卜掉自身），
 * 紧接着 {@link #replant} 从背包取一份种子放回原格，形成「收 → 吸 → 种」闭环。
 *
 * <p><b>build219 融合大佬版三处关键修复</b>：
 * <ol>
 *   <li><b>空耕地永不播种</b>：旧版只扫「成熟作物」，收完不种时田会越来越空。现在
 *       {@link #findWork} 同时收集 ripe / empty 两类候选，{@code seedSlot} 记录播种槽位，
 *       {@link #plantFromSlot} 从背包真正消耗种子补上幼苗；</li>
 *   <li><b>作物连根挖</b>：旧版对成熟作物一律 {@code destroyBlock}，背包满/无种子时田
 *       直接空掉。现在对 {@link BlockCrops} 且非锄头的情况走大佬版 in-place
 *       {@code withAge(0)} 保根重置，掉落物溢出才落到地上，根始终留在原地；</li>
 *   <li><b>甘蔗绝根</b>：{@code sugar_cane} 改为砍自下而上第 2 格（根必留），见
 *       {@link #isHarvestable}。</li>
 * </ol>
 * 种子识别同时支持 1.12.2 原版 {@link Item} 显式映射与 Forge {@link IPlantable}，
 * 兼容第三方作物的种子。
 */
public final class FarmTaskExecutor implements MaidTaskExecutor {
    private final ApproachMemory<BlockPos> approach = new ApproachMemory<>();


    private static final double SEARCH_RANGE = 8.0D;
    private static final double HARVEST_REACH = 2.2D;
    private static final int SCAN_INTERVAL = 20;

    /** 当前农活模式；决定扫什么、收割后按哪套种子补种。 */
    private final String mode;
    private long scanCooldown;
    private BlockPos target;
    /** build219：>=0 表示当前目标是「空地播种」，值为背包里的种子槽位；-1 表示收割目标。 */
    private int seedSlot = -1;

    public FarmTaskExecutor(String mode) {
        this.mode = mode == null ? "farm" : mode;
    }

    @Override
    public String taskId() { return this.mode; }

    @Override public boolean hasWorkTarget() { return this.target != null; }

    @Override public long nextIdleWorkTick(long now) {
        return this.target != null ? now : Math.max(this.scanCooldown, now + idleRetryTicks());
    }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (world == null || world.isRemote) return false;
        // r16 勘误：build219 起这里有「mobGriefing 关闭时不得收/种」的整体门控，
        // 理由写的是「上游 26.1 也有此门控」。实测上游全源码对 mobGriefing 零引用，
        // 该门控只会让关了规则的世界 / 服务器里所有农活女仆原地罢工。
        // 现改为对齐上游 MaidWorldInteractionManager.canDestroyBlock：
        // 到达后在 harvest() 里逐格判定（见 MaidBlockAccess）。

        // build219：目标失效判定要区分收割目标与播种目标——播种目标看空地是否还在、
        // 种子槽是否还有效；收割目标仍看 isHarvestable。
        if (this.target != null && !isValidTarget(maid, world, this.target)) {
            this.target = null;
            this.seedSlot = -1;
        }

        if (this.target == null) {
            if (maid.ticksExisted < this.scanCooldown) return false;
            this.scanCooldown = (long) maid.ticksExisted + SCAN_INTERVAL;
            findWork(maid, world);
            if (this.target == null) return false;
        }

        if (!MaidTargets.take(maid, this.target)) {
            this.target = null;
            this.scanCooldown = 0;
            return false;
        }

        double dx = maid.posX - (this.target.getX() + 0.5D);
        double dy = maid.posY - this.target.getY();
        double dz = maid.posZ - (this.target.getZ() + 0.5D);
        if (dx * dx + dy * dy + dz * dz <= HARVEST_REACH * HARVEST_REACH) {
            approach.resetProgress();
            BlockPos work = this.target;
            IBlockState oldState = world.getBlockState(work);
            int slot = this.seedSlot;
            boolean changed;
            if (slot >= 0) {
                // 播种目标：从背包槽位真正消耗一份种子
                changed = plantFromSlot(maid, world, work, slot);
            } else {
                // 收割目标：build219 起 BlockCrops 非锄头走保根重置
                changed = harvest(maid, world, work, oldState);
            }
            if (changed) {
                // 对齐 26.1 MaidFarmPlantTask.start：收割 / 播种成功后挥一下主手。
                // 旧版完全没有挥臂动作，方块在女仆手够到之前就没了，像在隔空取物。
                maid.swingArm(EnumHand.MAIN_HAND);
                com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                        maid, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_FARM);
            }
            this.target = null;
            this.seedSlot = -1;
            return changed;
        }
        if (WorkNavigation.walk(maid, this.target, approach, 1.0D)) return true;
        this.target = null;
        this.seedSlot = -1;
        return false;
    }

    @Override
    public void reset() {
        approach.clear();
        this.target = null;
        this.seedSlot = -1;
        this.scanCooldown = 0;
    }

    /**
     * 当前目标是否仍然有效。播种目标：空地还在 + 槽位里还有能种出的种子；
     * 收割目标：仍满足 {@link #isHarvestable}。
     */
    private boolean isValidTarget(EntityMaid maid, World world, BlockPos pos) {
        if (!world.isBlockLoaded(pos) || !MaidMovement.isWorkSearchTargetAllowed(maid, pos)) return false;
        if (this.seedSlot >= 0) {
            if (!world.isAirBlock(pos)) return false;
            ItemStack seed = maid.getMaidInventory().getStackInSlot(this.seedSlot);
            return plantState(this.mode, world, pos, seed) != null;
        }
        return isHarvestable(world, pos, this.mode);
    }

    /**
     * build219：扫描附近的农活目标，<b>优先收成熟的，没有才种空地</b>（对齐大佬版
     * {@code findWork} 的 ripe / empty 双候选）。两类候选都过 {@link MaidReachability}
     * 可达性判定——沿用 v145 的「一次 BFS 覆盖整片田，候选按距离排序逐个查集合」思路，
     * 避免选中沟对面/栅栏外那格导致女仆对着田埂站一天。
     */
    private void findWork(EntityMaid maid, World world) {
        BlockPos center = MaidPerception.searchCenter(maid);
        int r = WorkRange26.effectiveInt(maid.getRestrictRadius(), (int) SEARCH_RANGE);
        List<BlockPos> ripe = new ArrayList<>();
        List<BlockPos> empty = new ArrayList<>();
        for (BlockPos pos : BlockPos.getAllInBox(center.add(-r, -3, -r), center.add(r, 3, r))) {
            // build245：与上游农场任务一致——家模式下只在家园半径内干活，
            // 否则女仆会越界收/种扫描圈里但在家园外的田。
            if (!world.isBlockLoaded(pos) || approach.blocked(pos, maid.ticksExisted)) continue;
            if (!MaidMovement.isWorkSearchTargetAllowed(maid, pos)) continue;
            IBlockState state = world.getBlockState(pos);
            if (isHarvestable(world, pos, this.mode)) {
                if (MaidTargets.available(maid, pos)) ripe.add(pos.toImmutable());
            } else if (state.getBlock() == Blocks.AIR
                    && plantingSlot(this.mode, world, pos, maid) >= 0) {
                if (MaidTargets.available(maid, pos)) empty.add(pos.toImmutable());
            }
        }
        this.seedSlot = -1;
        this.target = MaidReachability.nearest(maid, ripe, r, 4);
        if (this.target == null && !empty.isEmpty()) {
            this.target = MaidReachability.nearest(maid, empty, r, 4);
            if (this.target != null) {
                this.seedSlot = plantingSlot(this.mode, world, this.target, maid);
            }
        }
    }

    /**
     * build219：<b>收割</b>。对齐大佬版 {@code harvest}：
     * <ul>
     *   <li>{@link BlockCrops} 且主手不是锄头 → in-place {@code withAge(0)} 保根重置，
     *       掉落物按 {@code getDrops} 计算后先进背包、溢出才落到地上。背包满/无种子时
     *       作物根仍在，田不会被连根挖空；</li>
     *   <li>其余（西瓜/南瓜/草/甘蔗成熟段/下界疣/可可/持锄头收作物）沿用
     *       {@code destroyBlock} + 吸掉落 + {@link #replant} 的原有闭环。</li>
     * </ul>
     */
    private boolean harvest(EntityMaid maid, World world, BlockPos pos, IBlockState state) {
        // r16：对齐 26.1 MaidFarmPlantTask.start 的 maid.canDestroyBlock(cropPos) 前置。
        // 被方块自身（canEntityDestroy）或领地保护模组（LivingDestroyBlockEvent）拒绝时
        // 放弃这一格并短暂拉黑，避免每 20 tick 走过来再空手而回。
        if (!MaidBlockAccess.canDestroy(maid, world, pos)) {
            approach.reject(pos, maid.ticksExisted);
            return false;
        }
        Block block = state.getBlock();
        if (block instanceof BlockCrops
                && !(maid.getHeldItemMainhand().getItem() instanceof ItemHoe)) {
            List<ItemStack> drops = block.getDrops(world, pos, state, 0);
            IBlockState young = ((BlockCrops) block).withAge(0);
            if (!world.setBlockState(pos, young, 3)) return false;
            world.playEvent(2001, pos, Block.getStateId(state));
            for (ItemStack drop : drops) {
                int rest = maid.getMaidInventory().absorb(drop);
                if (rest > 0) {
                    ItemStack overflow = drop.copy();
                    overflow.setCount(rest);
                    maid.entityDropItem(overflow, 0.4F);
                }
            }
            return true;
        }
        if (!world.destroyBlock(pos, true)) return false;
        MaidItemPickup.absorbNearby(maid, 2.5D);
        replant(maid, world, pos, state);
        return true;
    }

    /**
     * build219：<b>空地播种</b>。从背包指定槽位取一份种子，按 {@link #plantState} 放回
     * 幼苗；槽位被改动（种子已用尽/被换掉）时退回收割判定，绝不凭空生苗。
     */
    private boolean plantFromSlot(EntityMaid maid, World world, BlockPos pos, int slot) {
        MaidInventory inv = maid.getMaidInventory();
        IBlockState state = plantState(this.mode, world, pos, inv.getStackInSlot(slot));
        if (state == null) {
            return isHarvestable(world, pos, this.mode) && harvest(maid, world, pos, world.getBlockState(pos));
        }
        if (!world.setBlockState(pos, state, 3)) return false;
        inv.decrStackSize(slot, 1);
        return true;
    }

    /** 找背包里第一个能把 pos 种出东西的槽位；没有返回 -1。 */
    private static int plantingSlot(String mode, World world, BlockPos pos, EntityMaid maid) {
        MaidInventory inv = maid.getMaidInventory();
        for (int slot = 0; slot < inv.getSizeInventory(); slot++) {
            if (plantState(mode, world, pos, inv.getStackInSlot(slot)) != null) return slot;
        }
        return -1;
    }

    /**
     * build219：<b>种子 → 可放置方块状态</b>（对齐大佬版 {@code plantState}）。
     * 只对当前 mode 认可的种子生效：cocoa=棕色染料、sugar_cane=甘蔗、
     * farm=下界疣或任意 {@link IPlantable}；grass/melon 不播种。
     */
    private static IBlockState plantState(String mode, World world, BlockPos pos, ItemStack seed) {
        if (seed.isEmpty() || !world.isAirBlock(pos)) return null;
        Item item = seed.getItem();
        // 模式化的种子识别：避免 melon 模式下把小麦种进耕地
        if ("cocoa".equals(mode)) {
            if (item != Items.DYE || seed.getMetadata() != EnumDyeColor.BROWN.getDyeDamage()) return null;
            for (EnumFacing side : EnumFacing.Plane.HORIZONTAL) {
                IBlockState cocoa = Blocks.COCOA.getDefaultState().withProperty(BlockCocoa.FACING, side);
                if (((BlockCocoa) Blocks.COCOA).canBlockStay(world, pos, cocoa)) return cocoa;
            }
            return null;
        }
        if ("sugar_cane".equals(mode)) {
            if (item != Items.REEDS) return null;
            Block soil = world.getBlockState(pos.down()).getBlock();
            return soil != Blocks.REEDS && Blocks.REEDS.canPlaceBlockAt(world, pos)
                    ? Blocks.REEDS.getDefaultState() : null;
        }
        if ("farm".equals(mode)) {
            Block soil = world.getBlockState(pos.down()).getBlock();
            if (item == Items.NETHER_WART) {
                return soil == Blocks.SOUL_SAND ? Blocks.NETHER_WART.getDefaultState() : null;
            }
            if (item instanceof IPlantable) {
                if (soil == Blocks.AIR) return null;
                IBlockState crop = ((IPlantable) item).getPlant(world, pos);
                if (crop == null || !(crop.getBlock() instanceof BlockCrops)) return null;
                return ((BlockCrops) crop.getBlock()).canBlockStay(world, pos, crop) ? crop : null;
            }
        }
        return null;
    }

    /**
     * <b>收割后补种</b>。对应 26.1 {@code MaidFarmPlantTask}：
     * 耕地/灵魂沙还在、背包里有对应种子，就消耗一份并放回 age=0 的作物。
     *
     * <p>甘蔗砍「自下而上第 2 格」、根会自己长；西瓜/南瓜是果实、藤蔓留在原地；
     * 这两类都不需要补种。可可附着丛林木侧面（见方法内分支）。
     */
    private static void replant(EntityMaid maid, World world, BlockPos pos, IBlockState oldState) {
        Block block = oldState.getBlock();
        if (!world.isAirBlock(pos)) return;

        // 可可补种（对齐大佬版 plantState 的 cocoa 分支）。可可不像作物种在
        // 耕地上，而是附着在丛林木侧面——遍历 4 个水平朝向找 canBlockStay 通过的那个。
        // 种子是棕色染料（Items.DYE meta=BROWN），需按 metadata 消耗。
        if (block == Blocks.COCOA) {
            for (EnumFacing side : EnumFacing.Plane.HORIZONTAL) {
                IBlockState cocoa = Blocks.COCOA.getDefaultState().withProperty(BlockCocoa.FACING, side);
                if (!((BlockCocoa) Blocks.COCOA).canBlockStay(world, pos, cocoa)) continue;
                if (!maid.getMaidInventory().consumeOne(Items.DYE,
                        EnumDyeColor.BROWN.getDyeDamage())) return;
                world.setBlockState(pos, cocoa, 3);
                return;
            }
            return;
        }

        Item seed = seedFor(block);
        if (seed == null) return;

        Block soil = world.getBlockState(pos.down()).getBlock();
        if (block == Blocks.NETHER_WART) {
            if (soil != Blocks.SOUL_SAND) return;
        } else if (soil != Blocks.FARMLAND) {
            return;
        }

        if (!maid.getMaidInventory().consumeOne(seed)) return;
        world.setBlockState(pos, block.getDefaultState(), 3);
    }

    /** 作物方块 → 种子物品。1.12.2 的 {@code BlockCrops#getSeed} 是 protected，这里显式映射。 */
    private static Item seedFor(Block block) {
        if (block == Blocks.WHEAT) return Items.WHEAT_SEEDS;
        if (block == Blocks.CARROTS) return Items.CARROT;
        if (block == Blocks.POTATOES) return Items.POTATO;
        if (block == Blocks.BEETROOTS) return Items.BEETROOT_SEEDS;
        if (block == Blocks.NETHER_WART) return Items.NETHER_WART;
        return null;
    }

    /**
     * <b>按任务模式分流的可收割判定（v30 / build219）</b>。
     *
     * <p>每个 id 对应 26.1 自己那套 {@code isCropMature}：
     * <ul>
     *   <li>{@code farm}：小麦 / 胡萝卜 / 马铃薯 / 甜菜满龄、下界疣 age≥3；</li>
     *   <li>{@code grass}：26.1 的 SHORT_GRASS 在 1.12.2 对应 tallgrass 与花；</li>
     *   <li>{@code melon}：西瓜 / 南瓜果实；</li>
     *   <li>{@code sugar_cane}：build219 改为自下而上第 2 格（保住根）；</li>
     *   <li>{@code cocoa}：可 age≥2。</li>
     * </ul>
     */
    private static boolean isHarvestable(World world, BlockPos pos, String mode) {
        IBlockState state = world.getBlockState(pos);
        Block block = state.getBlock();
        switch (mode) {
            case "grass":
                // 1.12.2 的双格植物（向日葵/丁香/高草等）是 DOUBLE_PLANT，只认下半格——
                // destroyBlock 破坏下半格时 MC 会连带清掉上半格并正确掉落。
                if (block == Blocks.DOUBLE_PLANT) {
                    return world.getBlockState(pos.down()).getBlock() != Blocks.DOUBLE_PLANT;
                }
                // r16：补枯灌木 —— 上游 TASK_GRASS_HARVEST 标签含 Blocks.DEAD_BUSH，
                // 旧实现漏掉，沙漠 / 恶地里的枯灌木永远留着。
                return block == Blocks.TALLGRASS
                        || block == Blocks.RED_FLOWER
                        || block == Blocks.YELLOW_FLOWER
                        || block == Blocks.DEADBUSH;
            case "melon":
                if (block == Blocks.MELON_BLOCK || block == Blocks.PUMPKIN) {
                    Block stem = block == Blocks.MELON_BLOCK
                            ? Blocks.MELON_STEM : Blocks.PUMPKIN_STEM;
                    for (EnumFacing facing : EnumFacing.Plane.HORIZONTAL) {
                        BlockPos side = pos.offset(facing);
                        IBlockState sideState = world.getBlockState(side);
                        if (sideState.getBlock() == stem
                                && sideState.getValue(BlockStem.FACING) != EnumFacing.UP) {
                            return true;
                        }
                    }
                }
                return false;
            case "sugar_cane":
                // build219：砍「自下而上第 2 格」保根（对齐大佬版 / 上游）。
                // 旧实现砍最顶格，2 格→1 格→0 格最终绝根，甘蔗林越收越少；
                // 现在只在「下格是根、下下格没有甘蔗」时砍这一格，根永远留着继续长。
                return block == Blocks.REEDS
                        && world.getBlockState(pos.down()).getBlock() == Blocks.REEDS
                        && world.getBlockState(pos.down(2)).getBlock() != Blocks.REEDS;
            case "cocoa":
                return block instanceof BlockCocoa
                        && state.getValue(BlockCocoa.AGE) >= 2;
            case "farm":
            default:
                if (block instanceof BlockCrops) {
                    return ((BlockCrops) block).isMaxAge(state);
                }
                if (block instanceof BlockNetherWart) {
                    return state.getValue(BlockNetherWart.AGE) >= 3;
                }
                return false;
        }
    }
}
