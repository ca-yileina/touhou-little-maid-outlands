import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.item.ItemServantBell;
import com.github.tartaricacid.touhoulittlemaid.item.TlmNbt;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import static net.minecraft.util.EnumActionResult.*;
import static net.minecraft.util.EnumHand.*;

public class ServantBellTest {
    private final World world = new World();
    private final EntityPlayer player = new EntityPlayer();
    private final ItemServantBell bell = new ItemServantBell();
    private final ItemStack stack = new ItemStack(bell);
    private final EntityMaid near = new EntityMaid(world, player, 2);
    private final EntityMaid target = new EntityMaid(world, player, 31);
    private final EntityMaid other = new EntityMaid(world, new EntityPlayer(), 4);

    ServantBellTest() {
        player.main = stack;
        player.off = new ItemStack(bell);
        MaidAchievements.triggers = 0;
    }

    private void untouched(EntityMaid maid) {
        assert maid.moves == 0 && maid.home && maid.riding && maid.path && maid.fallDistance == 8;
    }

    private void recalled(EntityMaid maid) {
        assert maid.moves == 1 && !maid.home && !maid.riding && !maid.path && maid.fallDistance == 0;
        assert maid.y == player.posY && Math.abs(Math.hypot(maid.x - player.posX, maid.z - player.posZ) - 1.5) < 1e-6;
    }

    private void failRecall() {
        assert bell.onItemRightClick(world, player, MAIN_HAND).getType() == FAIL : "绑定失效时不应群召";
        for (var maid : world.maids) untouched(maid);
        assert world.sounds == 0 && MaidAchievements.triggers == 0;
    }

    private void unavailable() {
        var data = TlmNbt.rootForWrite(stack);
        String id = target.id.toString();
        data.setString("MaidUUID", id);
        target.x = player.posX + 33;
        failRecall();
        target.x = player.posX + 2;
        target.owner = other.owner;
        failRecall();
        target.owner = player;
        target.dying = true;
        failRecall();
        target.dying = false;
        assert data.getString("MaidUUID").equals(id);
        assert bell.onItemRightClick(world, player, MAIN_HAND).getType() == SUCCESS;
        recalled(target);
        untouched(near);
        untouched(other);
    }

    private void bind() {
        world.isRemote = true;
        assert near.processInteract(player, MAIN_HAND) : "客户端必须消费交互";
        assert other.processInteract(player, MAIN_HAND);
        assert bell.onItemRightClick(world, player, MAIN_HAND).getType() == SUCCESS;
        assert !stack.hasTagCompound();
        world.isRemote = false;
        var root = new NBTTagCompound();
        stack.setTagCompound(root);
        root.setString("MaidUUID", "foreign");
        var caps = new NBTTagCompound();
        root.setTag("ForgeCaps", caps);
        assert near.processInteract(player, MAIN_HAND);
        var data = root.getCompoundTag("TLMItemData");
        assert data.getString("MaidUUID").equals(near.id.toString());
        data.setString("keep", "ok");
        assert target.processInteract(player, MAIN_HAND);
        assert other.processInteract(player, MAIN_HAND);
        near.dying = true;
        assert near.processInteract(player, MAIN_HAND);
        near.dying = false;
        near.processInteract(player, OFF_HAND);
        assert !player.off.hasTagCompound();
        player.main = new ItemStack(new Item());
        assert !near.processInteract(player, MAIN_HAND) && !player.main.hasTagCompound();
        player.main = stack;
        assert root == stack.getTagCompound() && root.getCompoundTag("ForgeCaps") == caps;
        assert root.getString("MaidUUID").equals("foreign") && data.getString("keep").equals("ok");
        assert data.getString("MaidUUID").equals(target.id.toString());
        assert world.sounds == 0 && MaidAchievements.triggers == 0;
        for (var maid : world.maids) untouched(maid);
        assert bell.onItemRightClick(world, player, MAIN_HAND).getType() == SUCCESS;
        recalled(target);
        untouched(near);
        untouched(other);
        assert data.getString("MaidUUID").equals(target.id.toString());
        assert world.sounds == 1 && MaidAchievements.triggers == 1;
    }

    private void damaged() {
        var root = new NBTTagCompound();
        stack.setTagCompound(root);
        root.setString("TLMItemData", "damaged");
        failRecall();
        assert root.getString("TLMItemData").equals("damaged");
        var data = TlmNbt.rootForWrite(stack);
        for (Object bad : new Object[]{"", "not-a-uuid", "1-1-1-1-1", 123, new NBTTagCompound()}) {
            data.tags.put("MaidUUID", bad);
            failRecall();
            assert TlmNbt.rootForRead(stack).tags.get("MaidUUID") == bad;
        }
        assert near.processInteract(player, MAIN_HAND);
        assert data.getString("MaidUUID").equals(near.id.toString());
    }

    private void group() {
        var far = new EntityMaid(world, player, 33);
        var dead = new EntityMaid(world, player, 3);
        dead.isDead = true;
        var dying = new EntityMaid(world, player, 3);
        dying.dying = true;
        assert bell.onItemRightClick(world, player, MAIN_HAND).getType() == SUCCESS;
        recalled(near);
        recalled(target);
        untouched(other);
        untouched(far);
        untouched(dead);
        untouched(dying);
        assert !stack.hasTagCompound() : "未绑定群召不应自动绑定";
        TlmNbt.rootForWrite(stack).setString("other", "ok");
        stack.getTagCompound().setString("MaidUUID", near.id.toString());
        assert bell.onItemRightClick(world, player, MAIN_HAND).getType() == SUCCESS;
        assert near.moves == 2 && target.moves == 2 && !TlmNbt.rootForRead(stack).hasKey("MaidUUID");
        assert world.sounds == 2 && MaidAchievements.triggers == 2;
    }

    public static void main(String[] args) {
        new ServantBellTest().unavailable();
        new ServantBellTest().bind();
        new ServantBellTest().damaged();
        new ServantBellTest().group();
        System.out.println("PASS 从者之铃：目标失效、双端交互与改绑、损坏记录、未绑定群召");
    }
}
