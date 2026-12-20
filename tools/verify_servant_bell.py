#!/usr/bin/env python3
"""用 JDK 25 离线运行从者之铃、TlmNbt 和 EntityMaid.processInteract 的生产代码。"""
from pathlib import Path
import os
import subprocess
import tempfile

TOOLS = Path(__file__).resolve().parent
PKG = 'com.github.tartaricacid.touhoulittlemaid'
SRC = TOOLS.parent / 'src/main/java' / PKG.replace('.', '/')
MC = 'net.minecraft'

# 只替代游戏环境和无关交互，绑定、选取、NBT 读写、传送流程均来自工程源码。
imports = f'''
import {PKG}.entity.EntityMaid;
import {PKG}.item.*;
import net.minecraft.entity.player.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.*;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import java.util.*;
'''
maid = (SRC / 'entity/EntityMaid.java').read_text(encoding='utf-8')
start = maid.index('public boolean processInteract(EntityPlayer player, EnumHand hand)')
interact = maid[start:maid.index('\n    }', start) + 6]

stubs = {
    MC + '.util.EnumHand': 'enum EnumHand { MAIN_HAND, OFF_HAND }',
    MC + '.util.EnumActionResult': 'enum EnumActionResult { SUCCESS, FAIL, PASS }',
    MC + '.util.ActionResult': 'record ActionResult<T>(EnumActionResult getType, T getResult) {}',
    MC + '.util.SoundCategory': 'enum SoundCategory { PLAYERS }',
    MC + '.init.SoundEvents': 'enum SoundEvents { ENTITY_EXPERIENCE_ORB_PICKUP }',
    MC + '.util.text.TextComponentString': 'record TextComponentString(String text) {}',
    MC + '.util.text.TextComponentTranslation': 'record TextComponentTranslation(String key, Object... args) {}',
    MC + '.util.math.AxisAlignedBB': '''record AxisAlignedBB(double x, double y, double z,
            double maxX, double maxY, double maxZ) {}''',
    MC + '.nbt.NBTTagCompound': '''class NBTTagCompound {
        public final Map<String,Object> tags = new HashMap<>();
        public boolean hasKey(String k) { return tags.containsKey(k); }
        public boolean hasKey(String k, int type) {
            return type == 10 ? tags.get(k) instanceof NBTTagCompound : type == 8 && tags.get(k) instanceof String;
        }
        public NBTTagCompound getCompoundTag(String k) {
            return tags.get(k) instanceof NBTTagCompound n ? n : new NBTTagCompound();
        }
        public String getString(String k) { return tags.get(k) instanceof String s ? s : ""; }
        public void setString(String k, String v) { tags.put(k, v); }
        public void setTag(String k, NBTTagCompound v) { tags.put(k, v); }
    }''',
    MC + '.item.Item': '''class Item {
        protected void setMaxStackSize(int n) {}
        protected void setMaxDamage(int n) {}
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand h) { return null; }
    }''',
    MC + '.item.ItemStack': '''class ItemStack {
        private final Item item;
        private NBTTagCompound tag;
        public ItemStack(Item item) { this.item = item; }
        public boolean isEmpty() { return item == null; }
        public Item getItem() { return item; }
        public boolean hasTagCompound() { return tag != null; }
        public NBTTagCompound getTagCompound() { return tag; }
        public void setTagCompound(NBTTagCompound t) { tag = t; }
        public void damageItem(int n, EntityPlayer p) { throw new AssertionError(); }
    }''',
    MC + '.entity.player.EntityPlayer': '''class EntityPlayer {
        public double posX = 7, posY = 70, posZ = -5;
        public ItemStack main, off;
        public EntityPlayer capabilities = this;
        public boolean isCreativeMode;
        public boolean isSneaking() { return false; }
        public ItemStack getHeldItem(EnumHand h) { return h == EnumHand.MAIN_HAND ? main : off; }
        public Random getRNG() { return new Random(1); }
        public void sendStatusMessage(Object s, boolean bar) {}
    }''',
    MC + '.entity.player.EntityPlayerMP': 'class EntityPlayerMP extends EntityPlayer {}',
    MC + '.world.World': '''class World {
        public boolean isRemote;
        public int sounds;
        public final List<EntityMaid> maids = new ArrayList<>();
        public List<EntityMaid> getEntitiesWithinAABB(Class<EntityMaid> type, AxisAlignedBB b) {
            if (isRemote) throw new AssertionError("客户端搜索");
            return maids.stream().filter(m -> m.x >= b.x() && m.x <= b.maxX()
                    && m.y >= b.y() && m.y <= b.maxY() && m.z >= b.z() && m.z <= b.maxZ()).toList();
        }
        public void playSound(Object... args) { sounds++; }
    }''',
    PKG + '.registry.MaidItems': 'class MaidItems { public static Item PHOTO, FILM, SMART_SLAB_HAS_MAID, SMART_SLAB_INIT; }',
    PKG + '.advancements.MaidAchievements': '''class MaidAchievements {
        public static final String USE_SERVANT_BELL = "use_servant_bell";
        public static int triggers;
        public static void trigger(EntityPlayer p, String key) { triggers++; }
    }''',
    PKG + '.gui.MaidGuiHandler': 'class MaidGuiHandler { public static int GUI_MAID_MAIN; }',
    PKG + '.gui.MaidGuiOpener': 'class MaidGuiOpener { public static void open(Object... args) { throw new AssertionError(); } }',
    PKG + '.item.ItemOwnerConversionTool': '''class ItemOwnerConversionTool extends Item {
        public boolean convert(EntityMaid m, EntityPlayer p) { throw new AssertionError(); }
    }''',
    PKG + '.entity.EntityMaid': '''class EntityMaid extends Base {
        public final UUID id = UUID.randomUUID();
        public World world;
        public EntityPlayer owner;
        public boolean isDead, dying, home = true, riding = true, path = true;
        public double x, y, z;
        public float fallDistance = 8;
        public int moves;
        public EntityMaid(World w, EntityPlayer p, double dx) {
            world = w; owner = p; x = p.posX + dx; y = p.posY; z = p.posZ; w.maids.add(this);
        }
        public UUID getUniqueID() { return id; }
        public String getName() { return "maid"; }
        public boolean isEntityAlive() { return !isDead && !dying; }
        public boolean isTamed() { return owner != null; }
        public boolean isOwnedBy(EntityPlayer p) { return p == owner; }
        public void setHomeModeEnable(boolean v) { home = v; }
        public boolean isRiding() { return riding; }
        public void dismountRidingEntity() { riding = false; }
        public void setPositionAndUpdate(double a, double b, double c) {
            if (home || riding) throw new AssertionError("传送前未关家模式/下马");
            x = a; y = b; z = c; moves++;
        }
        public EntityMaid getNavigator() { return this; }
        public void clearPath() { path = false; }
        public double getDistanceSq(EntityPlayer p) { return (x - p.posX) * (x - p.posX); }
        ''' + interact + '''
    }
    class Base {
        public boolean processInteract(EntityPlayer p, EnumHand h) { return false; }
        boolean applyHeldItem(EntityPlayer p, ItemStack s, EnumHand h) { return false; }
        boolean feedWith(EntityPlayer p, ItemStack s) { return false; }
        boolean isOwner(EntityPlayer p) { return false; }
        boolean isSitting() { return false; }
        void setSitting(boolean b) {}
        void setAttackTarget(Object target) {}
        void setWorking(boolean b) {}
    }''',
}


def jdk(tool):
    return Path(os.environ['JAVA_HOME']) / 'bin' / tool if os.getenv('JAVA_HOME') else tool


with tempfile.TemporaryDirectory(prefix='tlm-bell-') as tmp:
    sources = [SRC / 'item/ItemServantBell.java', SRC / 'item/TlmNbt.java', TOOLS / 'servantbell/ServantBellTest.java']
    for name, body in stubs.items():
        package, _, simple = name.rpartition('.')
        path = Path(tmp) / (simple + '.java')
        path.write_text(f'package {package};\n{imports}\npublic {body}', encoding='utf-8')
        sources.append(path)
    subprocess.run([jdk('javac'), '--release', '25', '-encoding', 'UTF-8', '-proc:none', '-cp', tmp,
                    '-d', tmp, *sources], cwd=tmp, check=True)
    subprocess.run([jdk('java'), '-ea', '-cp', tmp, 'ServantBellTest'], cwd=tmp, check=True)
