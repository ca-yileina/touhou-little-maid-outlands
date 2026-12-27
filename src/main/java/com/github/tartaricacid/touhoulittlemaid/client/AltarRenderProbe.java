package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarBuilder;
import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarStructure;
import com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.block.BlockColored;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * <b>祭坛外观与还原真机取证探针</b>（仅 {@code TLM_ALTAR_PROBE=1} 注册，正常游戏零开销）。
 *
 * <p>自动铺平台搭祭坛 → 放 6 件样品材料 → 切换 3 个机位截图（鸟居正面斜俯视 / 背面斜俯视 /
 * 高位俯视法阵与漂浮物）→ 拆除祭坛并断言 38 格原方块全部还原 → 打
 * {@code [TLM/altar-probe] RESULT=...} 并关闭客户端。
 */
public final class AltarRenderProbe {

    private static final Logger LOG = LogManager.getLogger("TLM-AltarProbe");
    private static final String P = "[TLM/altar-probe] ";

    private int tick;
    private int step;
    private int waitTicks;
    private BlockPos origin;
    private volatile boolean builtOk;
    private boolean modelResOk;
    private volatile boolean pass = true;
    private volatile boolean cleanupDone;
    private boolean launching;

    public static void installIfRequested() {
        if (!"1".equals(System.getenv("TLM_ALTAR_PROBE"))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) mc.gameSettings.pauseOnLostFocus = false;
        MinecraftForge.EVENT_BUS.register(new AltarRenderProbe());
        LOG.info(P + "enabled (TLM_ALTAR_PROBE=1)");
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        if (mc.world == null || mc.player == null) {
            if (!launching && mc.currentScreen instanceof net.minecraft.client.gui.GuiMainMenu) {
                launching = true;
                mc.gameSettings.pauseOnLostFocus = false;
                net.minecraft.world.WorldSettings settings = new net.minecraft.world.WorldSettings(
                        0L, net.minecraft.world.GameType.CREATIVE, false, false,
                        net.minecraft.world.WorldType.FLAT);
                mc.launchIntegratedServer("New World", "New World", settings);
            }
            return;
        }
        tick++;
        try {
            run(mc);
        } catch (Throwable t) {
            LOG.error(P + "probe exception", t);
            pass = false;
            finish(mc, "[TLM/altar-probe] exception: " + t);
        }
    }

    private void run(Minecraft mc) {
        if (step == 0) {
            if (tick < 40) return;
            mc.gameSettings.hideGUI = true;
            mc.gameSettings.thirdPersonView = 0;
            mc.gameSettings.smoothCamera = false;
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) return;
            server.addScheduledTask(() -> setupScene(server));
            step = 1;
            return;
        }
        if (step == 1) {
            if (!builtOk || ++waitTicks < 40) return;
            // 校验客户端模型资源与贴图资源真实存在
            BedrockFurnitureModel m = BedrockFurnitureModel.get("altar");
            boolean meshOk = m.quads.size() >= 1000;
            boolean texOk = false;
            try (net.minecraft.client.resources.IResource r =
                         mc.getResourceManager().getResource(m.texture)) {
                texOk = r != null;
            } catch (Exception ignored) {
            }
            modelResOk = meshOk && texOk;
            LOG.info(P + "model mesh quads={} (>=1000 expected {}), texture {} ok={}",
                    m.quads.size(), meshOk, m.texture, texOk);
            pass &= modelResOk;
            view(mc, 0);
            step = 2;
            waitTicks = 0;
            return;
        }
        if (step == 2) {
            holdCamera(mc);
            if (++waitTicks < 25) return;
            shot(mc, "altar-r49-1-torii-front");
            view(mc, 1);
            step = 3;
            waitTicks = 0;
            return;
        }
        if (step == 3) {
            holdCamera(mc);
            if (++waitTicks < 20) return;
            shot(mc, "altar-r49-2-back-view");
            view(mc, 2);
            step = 4;
            waitTicks = 0;
            return;
        }
        if (step == 4) {
            holdCamera(mc);
            if (++waitTicks < 20) return;
            shot(mc, "altar-r49-3-top-items");
            step = 5;
            waitTicks = 0;
            return;
        }
        if (step == 5) {
            // 客户端收到 NBT 同步后再读一次 TE（验证 origin / items 同步）
            if (origin != null) {
                BlockPos corePos = origin.add(3, 4, 3);
                TileEntity te = mc.world.getTileEntity(corePos);
                boolean clientTeOk = te instanceof TileEntityMaidAltar alt
                        && alt.getOrigin().equals(origin) && alt.itemCount() == 6;
                LOG.info(P + "client TE sync ok={} (te={})", clientTeOk, te != null);
                pass &= clientTeOk;
            }
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server != null) server.addScheduledTask(this::teardownOnServer);
            step = 6;
            waitTicks = 0;
            return;
        }
        if (step == 6) {
            if (cleanupDone || ++waitTicks > 200) {
                finish(mc, "timeout=" + !cleanupDone);
            }
        }
    }

    private void setupScene(MinecraftServer server) {
        try {
            World world = server.getWorld(0);
            world.getWorldInfo().setWorldTime(6000L);
            world.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
            world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
            world.getWorldInfo().setRaining(false);
            world.getWorldInfo().setThundering(false);
            EntityPlayerMP player = server.getPlayerList().getPlayers().get(0);
            BlockPos spawn = world.getSpawnPoint();
            // 搭 16×16 石头平台（保证 FLAT / DEFAULT 都有平整空地），上方 16×10×16 清空气
            origin = new BlockPos(spawn.getX() - 8, spawn.getY() + 6, spawn.getZ() + 8);
            for (int x = -4; x < 12; x++) {
                for (int z = -4; z < 12; z++) {
                    // 外圈石灯保证 blockLight=15，模型材质细节看得清
                    boolean lampRing = (x == -3 || x == 11 || z == -3 || z == 11)
                            && (x % 4 == 1 || z % 4 == 1);
                    world.setBlockState(origin.add(x, -1, z),
                            lampRing ? Blocks.GLOWSTONE.getDefaultState() : Blocks.STONE.getDefaultState(), 3);
                    for (int y = 0; y < 12; y++) {
                        BlockPos p = origin.add(x, y, z);
                        if (!world.isAirBlock(p)) world.setBlockToAir(p);
                    }
                }
            }
            // 用 h=2 的 SOUTH 布局（鸟居在 z=7 南侧 +Z），点击点 O+(3,3,7)
            MaidAltarStructure.Layout layout = MaidAltarStructure.of(2);
            for (MaidAltarStructure.Cell cell : layout.cells()) {
                BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
                if (cell.kind() == MaidAltarStructure.Kind.PILLAR) {
                    world.setBlockState(pos, Blocks.LOG.getDefaultState(), 2);
                } else {
                    world.setBlockState(pos, Blocks.WOOL.getDefaultState()
                            .withProperty(BlockColored.COLOR, EnumDyeColor.RED), 2);
                }
            }
            BlockPos click = origin.add(3, 3, 7);
            boolean ok = MaidAltarBuilder.tryBuild(world, click, player);
            if (!ok) {
                LOG.error(P + "tryBuild returned false!");
                pass = false;
                builtOk = false;
                return;
            }
            BlockPos corePos = origin.add(3, 4, 3);
            TileEntity te = world.getTileEntity(corePos);
            TileEntityMaidAltar altar = te instanceof TileEntityMaidAltar a ? a : null;
            if (altar == null) {
                LOG.error(P + "core TE missing at {}", corePos);
                pass = false;
                return;
            }
            boolean validateOk = MaidAltarBuilder.validate(world, altar);
            int replaced = 0, snapshotted = 0;
            for (MaidAltarStructure.Cell cell : layout.cells()) {
                BlockPos p = origin.add(cell.x(), cell.y(), cell.z());
                if (world.getBlockState(p).getBlock() == MaidBlocks.ALTAR) replaced++;
                if (altar.originalStateAt(new BlockPos(cell.x(), cell.y(), cell.z())) != null) snapshotted++;
            }
            // 6 件展品摆上去（不会触发合成，直接用 setItem 摆放展示）
            ItemStack[] show = {
                    new ItemStack(MaidItems.HAKUREI_GOHEI),
                    new ItemStack(MaidItems.FILM),
                    new ItemStack(Items.DIAMOND),
                    new ItemStack(Items.EMERALD),
                    new ItemStack(Items.GOLD_INGOT),
                    new ItemStack(Items.ENDER_PEARL),
            };
            BlockPos[] tops = altar.topPositions();
            for (int i = 0; i < 6 && i < tops.length; i++) {
                altar.setItem(i, show[i].copy());
            }
            LOG.info(P + "built h={} validate={} replaced38={} snapshots={} slots={} origin={}",
                    altar.getHorizontalIndex(), validateOk, replaced, snapshotted,
                    altar.itemCount(), origin);
            pass &= validateOk && replaced == 38 && snapshotted == 38 && altar.getHorizontalIndex() == 2;
            builtOk = true;
        } catch (Throwable t) {
            LOG.error(P + "setupScene failed", t);
            pass = false;
        }
    }

    private void teardownOnServer() {
        try {
            World world = FMLCommonHandler.instance().getMinecraftServerInstance().getWorld(0);
            BlockPos corePos = origin.add(3, 4, 3);
            TileEntity te = world.getTileEntity(corePos);
            if (te instanceof TileEntityMaidAltar altar) {
                MaidAltarBuilder.teardown(world, altar, true);
            }
            MaidAltarStructure.Layout layout = MaidAltarStructure.of(2);
            int restored = 0;
            for (MaidAltarStructure.Cell cell : layout.cells()) {
                BlockPos p = origin.add(cell.x(), cell.y(), cell.z());
                net.minecraft.block.Block b = world.getBlockState(p).getBlock();
                if (cell.kind() == MaidAltarStructure.Kind.PILLAR
                        ? (b == Blocks.LOG || b == Blocks.LOG2) : b == Blocks.WOOL) {
                    restored++;
                }
            }
            boolean coreGone = world.getBlockState(corePos).getBlock() != MaidBlocks.ALTAR;
            LOG.info(P + "teardown restored={}/38 coreGone={}", restored, coreGone);
            pass &= restored == 38 && coreGone;
            cleanupDone = true;
        } catch (Throwable t) {
            LOG.error(P + "teardownOnServer failed", t);
            pass = false;
            cleanupDone = true;
        }
    }

    private double[] camPos = new double[3];
    private double[] lookTarget = new double[3];

    private void view(Minecraft mc, int idx) {
        switch (idx) {
            case 0:
                // 鸟居在 z=7（+Z 南侧）：从南东方向斜看正面鸟居 + 木柱 + 法阵
                camPos = new double[]{origin.getX() + 10.5D, origin.getY() + 6.5D, origin.getZ() + 14.0D};
                lookTarget = new double[]{origin.getX() + 4.0D, origin.getY() + 2.5D, origin.getZ() + 4.0D};
                break;
            case 1:
                camPos = new double[]{origin.getX() - 4.5D, origin.getY() + 7.5D, origin.getZ() - 3.5D};
                lookTarget = new double[]{origin.getX() + 4.0D, origin.getY() + 2.5D, origin.getZ() + 4.0D};
                break;
            default:
                camPos = new double[]{origin.getX() + 4.0D, origin.getY() + 10.0D, origin.getZ() + 11.0D};
                lookTarget = new double[]{origin.getX() + 4.0D, origin.getY() + 2.0D, origin.getZ() + 4.0D};
                break;
        }
        holdCamera(mc);
    }

    private void holdCamera(Minecraft mc) {
        net.minecraft.client.entity.EntityPlayerSP p = mc.player;
        double cx = camPos[0], cy = camPos[1], cz = camPos[2];
        double dx = lookTarget[0] - cx, dy = lookTarget[1] - cy, dz = lookTarget[2] - cz;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        p.noClip = true;
        p.setVelocity(0.0D, 0.0D, 0.0D);
        p.motionX = 0.0D;
        p.motionY = 0.0D;
        p.motionZ = 0.0D;
        p.setPosition(cx, cy, cz);
        p.prevPosX = cx;
        p.prevPosY = cy;
        p.prevPosZ = cz;
        p.posX = cx;
        p.posY = cy;
        p.posZ = cz;
        p.rotationYaw = yaw;
        p.rotationPitch = pitch;
        p.prevRotationYaw = yaw;
        p.prevRotationPitch = pitch;
        p.renderYawOffset = yaw;
        p.prevRenderYawOffset = yaw;
    }

    private void shot(Minecraft mc, String name) {
        try {
            holdCamera(mc);
            ScreenShotHelper.saveScreenshot(mc.gameDir, name + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            LOG.info(P + "SHOT {}", name);
        } catch (Throwable t) {
            LOG.warn(P + "截图失败 {}", name, t);
            pass = false;
        }
    }

    private void finish(Minecraft mc, String note) {
        mc.gameSettings.hideGUI = false;
        LOG.info("[TLM/altar-probe] RESULT={} ({})", pass && builtOk && modelResOk && cleanupDone ? "PASS" : "FAIL", note);
        mc.shutdown();
    }
}
