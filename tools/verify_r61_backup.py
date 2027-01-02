#!/usr/bin/env python3
"""r61 女仆自动备份、查询与照片恢复闭环静态门禁。"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"

passed = 0
failed = 0


def check(label: str, ok: bool, detail: str = "") -> None:
    global passed, failed
    if ok:
        passed += 1
        print("PASS", label)
    else:
        failed += 1
        print("FAIL", label, detail)


def java(rel: str) -> str:
    return (SRC / (rel + ".java")).read_text(encoding="utf-8")


policy = java("playbook/MaidBackupPolicy")
spec = java("playbook/MaidGlobalConfigSpec")
main = java("TouhouLittleMaid")
gui = java("client/GuiGlobalConfig")
manager = java("world/backups/MaidBackupsManager")
store = java("world/backups/MaidBackupStore")
file_ops = java("world/backups/MaidBackupFileOps")
cmd = java("command/CommandMaidBackup")
root_cmd = java("command/CommandMaidSkin")
entity = java("entity/EntityMaid")
maid_store = java("item/MaidStore")
store_spec = java("playbook/MaidStoreSpec")
selftest = java("runtime/MaidAiSelfTest")
goals = java("entity/ai/MaidGoals")
zh = (RES / "lang/zh_cn.lang").read_text(encoding="utf-8")
en = (RES / "lang/en_us.lang").read_text(encoding="utf-8")

print("[A] 配置类型与服务端项")
check("统一配置表加入 INT 类型与严格整数解析",
      "BOOL, INT, FLOAT, STRING_LIST" in spec and "parseInteger(" in spec
      and "Integer.parseInt(text)" in spec)
check("备份配置默认值 / 范围来自同一规则表",
      "DEFAULT_INTERVAL_SECONDS = 180" in policy
      and "MIN_INTERVAL_SECONDS = 5" in policy and "MAX_INTERVAL_SECONDS = 86400" in policy
      and "DEFAULT_MAX_COUNT = 3" in policy
      and 'Entry.intRange("MaidBackupIntervalSeconds"' in spec
      and 'Entry.intRange("MaidBackupMaxCount"' in spec)
check("两个配置项都标为服务端项",
      spec.count("已加载且有主人的女仆多久保存一次备份") == 1
      and spec.count("每只女仆最多保留多少份备份") == 1
      and re.search(r'Entry\.intRange\("MaidBackupIntervalSeconds".*?false\)', spec, re.S)
      and re.search(r'Entry\.intRange\("MaidBackupMaxCount".*?false\)', spec, re.S))
check("读取 / 写回 / 运行值都覆盖 INT",
      "cfg.getInt(" in main and "property.setValue(Integer.parseInt" in main
      and "property.getInt()" in main and "private static int currentInt" in main)
check("GUI 整数项可加减且枚举无遗漏", "case INT, FLOAT" in gui and "bumpInt(" in gui
      and "Kind.INT" in gui)
check("备份配置项的全局页面名与说明中英齐全",
      all((f"gui.touhou_little_maid.global.{key}{suffix}=") in text
          for key in ("MaidBackupIntervalSeconds", "MaidBackupMaxCount")
          for suffix in ("", ".desc") for text in (zh, en)))

print("[B] 自动触发与异步写入")
check("服务端 tick 接入自动备份且仅服务端调用",
      "MaidBackupsManager.tick(" in entity
      and entity.find("world.isRemote") < entity.find("MaidBackupsManager.tick("))
check("只备份已加载、已驯服且有主人的女仆",
      "maid.world == null || maid.world.isRemote" in manager
      and "maid.getOwnerId()" in manager and "!maid.isTamed()" in manager)
check("按 UUID 哈希与总 tick 错峰且防负哈希溢出",
      "Math.floorMod(maidHash, ticks)" in policy
      and "Math.floorMod(gameTime, ticks)" in policy
      and "maid.world.getTotalWorldTime()" in manager)
check("实体 NBT 在服务端线程采集，磁盘任务交给单一守护线程",
      "MaidStore.captureForBackup(maid)" in manager
      and "Executors.newSingleThreadExecutor" in manager and "setDaemon(true)" in manager)
check("同一女仆待写任务使用最新快照合并", "ConcurrentHashMap" in manager
      and "PENDING.put(key" in manager and "PENDING.remove(entry.getKey(), entry.getValue())" in manager)
check("停服有有界排空，不让磁盘慢无限阻塞", "FMLServerStoppingEvent" in main
      and "awaitPending(2000L)" in main and ".get(" in manager)

print("[C] 文件布局、安全与轮换")
check("固定目录含 owner / maid / index 与时间备份",
      'INDEX_FILE = "index.dat"' in store
      and 'resolve(ownerId.toString())' in store and 'resolve(maidId.toString())' in store
      and 'resolve("maid_backups")' in manager)
check("备份名由服务端 UTC 时间生成且同秒冲突加后缀",
      "yyyy-MM-dd-HH-mm-ss" in policy and '"." + suffix' not in policy
      and '"-" + suffix' in policy)
check("读取拒绝路径穿越与不受控文件名",
      'backup path escaped storage root' in store
      and "isValidFileName(fileName)" in store
      and 'Pattern.compile' in policy and "index.dat" not in policy.split("FILE_NAME")[1].split(";")[0])
check("索引只是缓存：缺项 / 损坏从真实备份重建",
      "sameFileSet(cached, ownerDir)" in store and "scanOwner(ownerDir, ownerId)" in store
      and "索引不可读，将从备份重建" in store)
check("快照和索引先写临时文件、fsync、再原子替换",
      "Files.createTempFile" in file_ops and "file.getFD().sync()" in file_ops
      and "ATOMIC_MOVE" in file_ops and "REPLACE_EXISTING" in file_ops
      and "writeNbtAtomic" in store)
check("新文件写成功后才轮换，且刚写入文件受保护",
      "retentionProtected" in store and "protectedName.equals(file.name())" in store
      and "retentionProtected" in policy and "protectedName.equals(file.name())" in policy
      and store.find("writeNbtAtomic(maidDir.resolve(fileName)") < store.find("rotate("))
check("读取校验大小、主人、女仆身份，损坏项不会进入列表",
      "MAX_BACKUP_BYTES" in policy and "backup file is too large" in file_ops
      and "backup identity mismatch" in store
      and "跳过损坏备份" in store)

print("[D] 查询命令与照片恢复")
check("/tlm 根命令接入 backup 子域", "CommandMaidBackup.owns" in root_cmd
      and "CommandMaidBackup.handle" in root_cmd and "backup>" in root_cmd)
check("三级 get 命令与精确参数数量", "backup get" in cmd
      and "args.length == 3" in cmd and "args.length == 4" in cmd
      and "args.length > 5" in cmd)
check("本人可读，查询他人和导出照片均要求 OP 2",
      "!self && !sender.canUseCommand(2" in cmd
      and "export_requires_op" in cmd and 'canUseCommand(2, "tlm")' in cmd)
check("导出由玩家领取，背包满不消耗备份", "EntityPlayerMP" in cmd
      and "addItemStackToInventory" in cmd and "inventory_full" in cmd
      and "Files.delete" not in cmd and "deleteIfExists" not in cmd)
check("恢复只生成普通照片，不直接 spawn 女仆",
      "MaidStore.createFromBackupSnapshot(" in cmd and "MaidItems.PHOTO" in cmd
      and "spawnEntity" not in cmd and "new EntityMaid" not in cmd)
check("恢复副本清 UUID / 会话态，保留主人与血量",
      'tag.removeTag("UUIDMost")' in maid_store
      and 'tag.removeTag("UUIDLeast")' in maid_store
      and "STRIP_ON_BACKUP_RESTORE" in maid_store and '"OwnerUUID"' not in store_spec
      and '"Health"' not in store_spec.split("STRIP_ON_BACKUP_RESTORE")[1].split("};")[0])
check("备份快照采集不关闭家模式", "captureForBackup" in maid_store
      and "return captureEntityData(maid, false)" in maid_store
      and "setHomeModeEnable(false)" not in maid_store.split("captureForBackup")[1].split("private static")[0])

keys = re.findall(r"message\.touhou_little_maid\.maid_backup\.[A-Za-z0-9_.]+", cmd)
keys.append("command.touhou_little_maid.backup.usage")
check("命令玩家文本全走翻译键且中英齐全",
      "new TextComponentTranslation" in cmd
      and all((k + "=") in zh and (k + "=") in en for k in sorted(set(keys))),
      str([k for k in sorted(set(keys)) if (k + "=") not in zh or (k + "=") not in en]))

print("[E] 自检与红线")
check("代码自检登记备份用例并扩至 107 题（手办/雕像暂缓后）",
      "CASE_COUNT = 107" in selftest
      and "maid_backup_policy_and_photo_snapshot" in selftest and "lifeCase109" in selftest)
check("AI 红线：5 个非移动 Goal / MaidGoals moveTo 5 处",
      goals.count("requiresMovement() { return false; }") == 5
      and goals.count("MaidMovement.moveTo(") == 5)
check("进游戏 quick_tip 三行教程保持删除", "quick_tip" not in zh and "quick_tip" not in en)

print(f"TOTAL pass={passed} fail={failed}")
raise SystemExit(1 if failed else 0)
