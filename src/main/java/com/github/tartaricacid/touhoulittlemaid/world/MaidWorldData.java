package com.github.tartaricacid.touhoulittlemaid.world;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 跨维度女仆与墓碑登记册（1.12.2 {@link WorldSavedData}，等价上游 MaidWorldData）。
 *
 * <p>固定存于主世界存档目录的 {@code data/tlm_maid_world_data.dat}（通过 {@code server.getWorld(0)}），
 * 由所有维度共享读写。记录结构按「主人 UUID → (目标 UUID → 信息)」双层 Map 组织，幂等去重。
 */
public final class MaidWorldData extends WorldSavedData {

    public static final String DATA_NAME = "tlm_maid_world_data";

    /** 纯数据条目（不依赖 MC 实体类，方便序列化与合并）。 */
    public static final class Record {
        public final UUID uuid;
        public int dim;
        public int x;
        public int y;
        public int z;
        public String name;
        public long timestamp;

        public Record(UUID uuid, int dim, int x, int y, int z, String name, long timestamp) {
            this.uuid = uuid;
            this.dim = dim;
            this.x = x;
            this.y = y;
            this.z = z;
            this.name = name == null ? "" : name;
            this.timestamp = timestamp;
        }

        public Record copy() {
            return new Record(uuid, dim, x, y, z, name, timestamp);
        }

        public NBTTagCompound toNBT() {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setUniqueId("UUID", uuid);
            tag.setInteger("Dim", dim);
            tag.setInteger("X", x);
            tag.setInteger("Y", y);
            tag.setInteger("Z", z);
            tag.setString("Name", name);
            tag.setLong("Time", timestamp);
            return tag;
        }

        public static Record fromNBT(NBTTagCompound tag) {
            UUID id = tag.hasUniqueId("UUID") ? tag.getUniqueId("UUID") : new UUID(tag.getLong("UUIDMost"), tag.getLong("UUIDLeast"));
            return new Record(id, tag.getInteger("Dim"), tag.getInteger("X"), tag.getInteger("Y"),
                    tag.getInteger("Z"), tag.getString("Name"), tag.getLong("Time"));
        }
    }

    private final Map<String, Map<UUID, Record>> maidByOwner = new LinkedHashMap<>();
    private final Map<String, Map<UUID, Record>> tombByOwner = new LinkedHashMap<>();

    public MaidWorldData(String name) {
        super(name);
    }

    public static MaidWorldData get(MinecraftServer server) {
        if (server == null) return null;
        WorldServer overworld = server.getWorld(0);
        if (overworld == null) return null;
        MapStorage storage = overworld.getMapStorage();
        if (storage == null) return null;
        WorldSavedData existing = storage.getOrLoadData(MaidWorldData.class, DATA_NAME);
        if (existing instanceof MaidWorldData maidWorldData) {
            return maidWorldData;
        }
        MaidWorldData created = new MaidWorldData(DATA_NAME);
        storage.setData(DATA_NAME, created);
        return created;
    }

    private static String keyOf(UUID ownerUuid) {
        return ownerUuid == null ? null : ownerUuid.toString();
    }

    private static Map<UUID, Record> bucket(Map<String, Map<UUID, Record>> root, UUID ownerUuid) {
        String key = keyOf(ownerUuid);
        if (key == null) return null;
        return root.computeIfAbsent(key, k -> new LinkedHashMap<>());
    }

    public void putMaid(UUID ownerUuid, Record record) {
        if (ownerUuid == null || record == null) return;
        bucket(maidByOwner, ownerUuid).put(record.uuid, record);
        markDirty();
    }

    public void removeMaid(UUID ownerUuid, UUID entityUuid) {
        if (ownerUuid == null || entityUuid == null) return;
        Map<UUID, Record> map = maidByOwner.get(keyOf(ownerUuid));
        if (map != null && map.remove(entityUuid) != null) {
            markDirty();
        }
    }

    public void removeMaidByUuid(UUID entityUuid) {
        if (entityUuid == null) return;
        for (Map<UUID, Record> map : maidByOwner.values()) {
            if (map.remove(entityUuid) != null) {
                markDirty();
            }
        }
    }

    public void putTomb(UUID ownerUuid, Record record) {
        if (ownerUuid == null || record == null) return;
        bucket(tombByOwner, ownerUuid).put(record.uuid, record);
        markDirty();
    }

    public void removeTomb(UUID ownerUuid, UUID tombUuid) {
        if (ownerUuid == null || tombUuid == null) return;
        Map<UUID, Record> map = tombByOwner.get(keyOf(ownerUuid));
        if (map != null && map.remove(tombUuid) != null) {
            markDirty();
        }
    }

    public List<Record> listMaids(UUID ownerUuid) {
        Map<UUID, Record> map = maidByOwner.get(keyOf(ownerUuid));
        List<Record> out = new ArrayList<>();
        if (map != null) {
            for (Record r : map.values()) out.add(r.copy());
        }
        return out;
    }

    public List<Record> listTombs(UUID ownerUuid) {
        Map<UUID, Record> map = tombByOwner.get(keyOf(ownerUuid));
        List<Record> out = new ArrayList<>();
        if (map != null) {
            for (Record r : map.values()) out.add(r.copy());
        }
        return out;
    }

    /** 女仆或墓碑的档案 NBT（供网络/探针核对用）。 */
    public NBTTagCompound serializeRecordMap(Map<String, Map<UUID, Record>> root) {
        NBTTagCompound out = new NBTTagCompound();
        for (Map.Entry<String, Map<UUID, Record>> entry : root.entrySet()) {
            NBTTagList list = new NBTTagList();
            for (Record r : entry.getValue().values()) list.appendTag(r.toNBT());
            out.setTag(entry.getKey(), list);
        }
        return out;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        maidByOwner.clear();
        tombByOwner.clear();
        readOwnerMap(nbt, "Maids", maidByOwner);
        readOwnerMap(nbt, "Tombs", tombByOwner);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        compound.setTag("Maids", serializeRecordMap(maidByOwner));
        compound.setTag("Tombs", serializeRecordMap(tombByOwner));
        return compound;
    }

    private static void readOwnerMap(NBTTagCompound nbt, String rootKey, Map<String, Map<UUID, Record>> target) {
        if (nbt == null || !nbt.hasKey(rootName(rootKey), 10)) return;
        NBTTagCompound root = nbt.getCompoundTag(rootName(rootKey));
        for (String ownerKey : root.getKeySet()) {
            Map<UUID, Record> map = target.computeIfAbsent(ownerKey, k -> new LinkedHashMap<>());
            NBTTagList list = root.getTagList(ownerKey, 10);
            for (int i = 0; i < list.tagCount(); i++) {
                Record r = Record.fromNBT(list.getCompoundTagAt(i));
                if (r.uuid != null) map.put(r.uuid, r);
            }
        }
    }

    private static String rootName(String k) {
        return k;
    }

    /** 实时已加载女仆 + 档案合并（实时坐标优先、UUID 去重、按维度与距离排序）。 */
    public List<Record> mergedMaids(MinecraftServer server, UUID ownerUuid, double refX, double refZ) {
        Map<UUID, Record> byId = new LinkedHashMap<>();
        for (Record r : listMaids(ownerUuid)) byId.put(r.uuid, r);
        if (server != null && server.worlds != null) {
            for (WorldServer ws : server.worlds) {
                if (ws == null) continue;
                for (net.minecraft.entity.Entity e : ws.loadedEntityList) {
                    if (e instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid maid
                            && !maid.isDead && maid.isTamed() && maid.getOwnerId() != null
                            && maid.getOwnerId().equals(ownerUuid)) {
                        byId.put(maid.getUniqueID(), new Record(maid.getUniqueID(), ws.provider.getDimension(),
                                maid.getPosition().getX(), maid.getPosition().getY(), maid.getPosition().getZ(),
                                maid.getName(), System.currentTimeMillis()));
                    }
                }
            }
        }
        return sortRecords(new ArrayList<>(byId.values()), refX, refZ);
    }

    /** 实时已加载墓碑 + 档案合并。 */
    public List<Record> mergedTombs(MinecraftServer server, UUID ownerUuid, double refX, double refZ) {
        Map<UUID, Record> byId = new LinkedHashMap<>();
        for (Record r : listTombs(ownerUuid)) byId.put(r.uuid, r);
        if (server != null && server.worlds != null) {
            for (WorldServer ws : server.worlds) {
                if (ws == null) continue;
                for (net.minecraft.entity.Entity e : ws.loadedEntityList) {
                    if (e instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone tomb
                            && !tomb.isDead && ownerUuid != null && ownerUuid.equals(tomb.getOwnerId())) {
                        byId.put(tomb.getUniqueID(), new Record(tomb.getUniqueID(), ws.provider.getDimension(),
                                tomb.getPosition().getX(), tomb.getPosition().getY(), tomb.getPosition().getZ(),
                                tomb.getMaidName().getUnformattedText(), System.currentTimeMillis()));
                    }
                }
            }
        }
        return sortRecords(new ArrayList<>(byId.values()), refX, refZ);
    }

    private static List<Record> sortRecords(List<Record> list, double refX, double refZ) {
        list.sort(java.util.Comparator.<Record>comparingInt(r -> r.dim)
                .thenComparingLong(r -> {
                    double dx = r.x - refX;
                    double dz = r.z - refZ;
                    return (long) (dx * dx + dz * dz);
                })
                .thenComparing(r -> r.name));
        int limit = com.github.tartaricacid.touhoulittlemaid.playbook.MaidWorldDataPolicy.MAX_SCROLL_ENTRIES;
        return list.size() <= limit ? list : new ArrayList<>(list.subList(0, limit));
    }
}
