#!/usr/bin/env python3
"""用最小游戏接口替身执行实际事件、目标和数值判定，覆盖 1.12.2 的多诱饵与换人。"""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

PKG = "com.github.tartaricacid.touhoulittlemaid"
SRC = Path(__file__).resolve().parents[1] / "src/main/java" / PKG.replace(".", "/")
MC = "net.minecraft."
STUBS = {
    MC+"item.Item": "class Item {}",
    MC+"item.ItemStack": "record ItemStack(Item getItem) {public boolean isEmpty(){return getItem==null;}}",
    MC+"entity.ai.EntityAIBase": """class EntityAIBase {
        public void setMutexBits(int n) {}
        public boolean shouldExecute(){return false;}
        public boolean shouldContinueExecuting(){return false;}
        public void startExecuting(){} public void resetTask(){} public void updateTask(){}
    }""",
    # 只提供运行时 SRG 名，防止回退到只认 MCP。
    MC+"entity.ai.EntityAITempt": """class EntityAITempt extends EntityAIBase {
        private double field_75282_b;
        private Set<Item> field_151484_k;
        private boolean field_75285_l;
        public EntityAITempt(double speed, boolean scared, Item... bait) {
            field_75282_b=speed; field_75285_l=scared; field_151484_k=Set.of(bait);
        }
    }""",
    MC+"entity.ai.EntityAITasks": """class EntityAITasks {
        public static class EntityAITaskEntry { public int priority; public EntityAIBase action; }
        public List<EntityAITaskEntry> taskEntries=new ArrayList<>();
        public void addTask(int p, EntityAIBase a) {
            var e=new EntityAITaskEntry(); e.priority=p; e.action=a; taskEntries.add(e);
        }
    }""",
    MC+"entity.EntityCreature": """class EntityCreature {
        public EntityAITasks tasks=new EntityAITasks();
        public EntityCreature world=this;
        public boolean isRemote;
        public List<EntityMaid> maids=new ArrayList<>();
        public List<EntityMaid> getEntitiesWithinAABB(Class<EntityMaid> type, EntityCreature box){return maids;}
        public EntityCreature getEntityBoundingBox(){return this;}
        public EntityCreature grow(double x,double y,double z){return this;}
        public double getDistanceSq(EntityMaid m){return m.getDistanceSq(0,0,0);}
        public EntityCreature getNavigator(){return this;}
        public EntityCreature getLookHelper(){return this;}
        public int getHorizontalFaceSpeed(){return 0;}
        public int getVerticalFaceSpeed(){return 0;}
        public void setLookPositionWithEntity(EntityMaid m,float h,float v){}
        public EntityMaid target; public double speed;
        public void clearPath(){target=null;}
        public void tryMoveToEntityLiving(EntityMaid m,double s){target=m; speed=s;}
    }""",
    PKG+".entity.EntityMaid": """class EntityMaid extends EntityCreature {
        public double posX,posY,posZ; public float rotationPitch,rotationYaw;
        public Item bait;
        public EntityMaid(double x, Item item){posX=x; bait=item;}
        public boolean isEntityAlive(){return true;}
        public ItemStack getHeldItemMainhand(){return new ItemStack(null);}
        public ItemStack getHeldItemOffhand(){return new ItemStack(bait);}
        public double getDistanceSq(double x,double y,double z){return (posX-x)*(posX-x);}
    }""",
    "net.minecraftforge.event.entity.EntityJoinWorldEvent":
        "record EntityJoinWorldEvent(EntityCreature getWorld,Object getEntity) {}",
    "net.minecraftforge.fml.common.eventhandler.SubscribeEvent": "@interface SubscribeEvent {}",
}

PROBE = """
import com.github.tartaricacid.touhoulittlemaid.event.MaidAnimalEvents;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTemptGoal;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;

class Probe {
    static int failures;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ")+name);
        if (!ok) failures++;
    }
    static void join(EntityCreature mob) {
        new MaidAnimalEvents().onEntityJoinWorld(new EntityJoinWorldEvent(mob,mob));
    }
    public static void main(String[] args) {
        var pig=new EntityCreature();
        Item rod=new Item(), carrot=new Item(), potato=new Item(), fish=new Item();
        pig.tasks.addTask(4,new EntityAITempt(1.2,false,rod));
        pig.tasks.addTask(4,new EntityAITempt(1.2,false,carrot,potato));
        pig.isRemote=true; join(pig);
        check("客户端不挂任务",pig.tasks.taskEntries.size()==2);
        pig.isRemote=false; join(pig); join(pig);
        var tasks=pig.tasks.taskEntries;
        var follow=(MaidTemptGoal)tasks.get(2).action;
        check("保留玩家任务，同参数合并，重复入场不重复挂载",
            tasks.size()==3 && tasks.get(2).priority==4 && tasks.get(0).action instanceof EntityAITempt
            && tasks.get(1).action instanceof EntityAITempt);
        check("猪能识别两组诱饵",follow.isTempting(new ItemStack(rod))
            && follow.isTempting(new ItemStack(carrot)) && follow.isTempting(new ItemStack(potato))
            && !follow.isTempting(new ItemStack(fish)));

        var rabbit=new EntityCreature();
        Item gold=new Item(), flower=new Item();
        for (Item bait : List.of(carrot,gold,flower)) rabbit.tasks.addTask(3,new EntityAITempt(1,false,bait));
        join(rabbit);
        var rabbitGoal=(MaidTemptGoal)rabbit.tasks.taskEntries.get(3).action;
        check("兔子三组诱饵",rabbit.tasks.taskEntries.size()==4 && rabbitGoal.isTempting(new ItemStack(carrot))
            && rabbitGoal.isTempting(new ItemStack(gold)) && rabbitGoal.isTempting(new ItemStack(flower)));

        var cat=new EntityCreature();
        cat.tasks.addTask(3,new EntityAITempt(0.6,true,fish));
        cat.tasks.addTask(3,new EntityAITempt(0.6,false,carrot));
        cat.tasks.addTask(3,new EntityAITempt(1.0,true,rod));
        cat.tasks.addTask(4,new EntityAITempt(0.6,true,potato));
        join(cat);
        var g=(MaidTemptGoal)cat.tasks.taskEntries.get(4).action;
        check("速度、受惊或优先级不同的任务保持独立",cat.tasks.taskEntries.size()==8
            && !g.isTempting(new ItemStack(carrot)));
        EntityMaid a=new EntityMaid(3,fish), b=new EntityMaid(5,fish);
        cat.maids.addAll(List.of(a,b));
        check("副手诱饵可启动",g.shouldExecute());
        g.startExecuting(); g.updateTask();
        check("选择最近目标，保留原速",cat.target==a && cat.speed==0.6);
        a.bait=null; b.rotationYaw=179;
        check("换人后下一帧仍跟随",g.shouldContinueExecuting() && g.shouldContinueExecuting());
        g.updateTask();
        check("路径切换至新目标",cat.target==b);
        b.rotationYaw=-179;
        check("跨角度边界转两度不受惊",g.shouldContinueExecuting());
        b.posX+=0.2;
        check("同一目标突然移动仍受惊",!g.shouldContinueExecuting());
        g.resetTask();
        boolean cooling=cat.target==null;
        for(int i=0;i<100;i++) cooling &= !g.shouldExecute();
        check("清路径并冷却 100 次判定",cooling && g.shouldExecute());
        if(failures!=0) throw new AssertionError(failures);
    }
}
"""


def main():
    imports = f"""import java.util.*;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.ai.*;
import net.minecraft.item.*;
import {PKG}.entity.EntityMaid;
"""
    with TemporaryDirectory() as tmp:
        folder = Path(tmp)
        for name, body in STUBS.items():
            package, _, short = name.rpartition(".")
            (folder / (short + ".java")).write_text(
                f"package {package};\n{imports}public {body}\n", encoding="utf-8")
        (folder / "Probe.java").write_text(imports + PROBE, encoding="utf-8")
        run(["javac", "-encoding", "UTF-8", "-d", folder, *folder.glob("*.java"),
             SRC / "event/MaidAnimalEvents.java", SRC / "entity/ai/MaidTemptGoal.java",
             SRC / "ai/TemptFollow.java"], check=True)
        run(["java", "-cp", folder, "Probe"], check=True)


if __name__ == "__main__":
    main()
