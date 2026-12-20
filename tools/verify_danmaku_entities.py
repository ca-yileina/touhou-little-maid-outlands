#!/usr/bin/env python3
"""
弹幕实体契约校验（build177）。

玩家两次反馈「御币/妖精发射的依旧是箭矢」，而箭矢与弹幕在观感上差别极大
（重力、插地、贴图、命中音效）。本脚本锁定三条发射链路必须使用
本模组的 EntityDanmaku，禁止再退回 EntityTippedArrow：

  1. 女仆御币（AttackTaskExecutor#fireDanmaku）
  2. 女仆妖精（EntityFairy#spawnDanmaku）
  3. 渲染与注册（RenderDanmaku / MaidEntities / ClientProxy）

纯离线源码契约校验。
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAVA = ROOT + "/src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = 0
failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  [OK]   {name}")
    else:
        failed += 1
        print(f"  [FAIL] {name}" + (f"  <- {detail}" if detail else ""))


def read(path):
    return open(path, encoding="utf-8").read()


def method_body(src, signature):
    """截取从 signature 起、括号配对结束的方法体。

    必须跳过注释与字符串：本项目的 javadoc 里大量使用 {@code ...}、{@link ...}，
    里面的花括号如果不忽略，会把方法体截断在错误的位置（真实踩过的坑）。
    """
    i = src.find(signature)
    if i < 0:
        return ""
    k = i + len(signature)
    while k < len(src) and src[k] != "{":
        if src.startswith("/*", k):
            k = src.find("*/", k) + 2
        elif src.startswith("//", k):
            k = src.find("\n", k) + 1
        else:
            k += 1
    if k >= len(src):
        return ""
    depth = 0
    j = k
    in_block = in_line = in_str = False
    while j < len(src):
        c = src[j]
        if in_line:
            if c == "\n":
                in_line = False
        elif in_block:
            if src.startswith("*/", j):
                in_block = False
                j += 1
        elif in_str:
            if c == '"' and src[j - 1] != "\\":
                in_str = False
        else:
            if src.startswith("//", j):
                in_line = True
                j += 1
            elif src.startswith("/*", j):
                in_block = True
                j += 1
            elif c == '"':
                in_str = True
            elif c == "{":
                depth += 1
            elif c == "}":
                depth -= 1
                if depth == 0:
                    return src[k:j + 1]
        j += 1
    return ""


def strip_comments(code):
    code = re.sub(r"/\*.*?\*/", "", code, flags=re.S)
    code = re.sub(r"//[^\n]*", "", code)
    return code


def main():
    exec_src = read(JAVA + "/entity/task/AttackTaskExecutor.java")
    fairy_src = read(JAVA + "/entity/EntityFairy.java")
    danmaku_src = read(JAVA + "/entity/projectile/EntityDanmaku.java")
    render_src = read(JAVA + "/client/RenderDanmaku.java")
    entities_src = read(JAVA + "/registry/MaidEntities.java")
    proxy_src = read(JAVA + "/client/ClientProxy.java")

    print("\n=== 1. 女仆御币 ===")
    body = method_body(exec_src, "private void fireDanmaku(")
    check("fireDanmaku 存在", bool(body))
    check("fireDanmaku 生成 EntityDanmaku", "new com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku(" in body
          or "new EntityDanmaku(" in body, "未找到 EntityDanmaku 构造")
    code = strip_comments(body)
    check("fireDanmaku 不生成箭矢",
          "new EntityTippedArrow" not in code and "EntityTippedArrow." not in code,
          "弹幕分支仍在用 EntityTippedArrow")
    check("fireDanmaku 只在主手御币时发射",
          "isGohei" in body, "缺少 isGohei 守卫")

    print("\n=== 2. 女仆妖精 ===")
    check("EntityFairy 不再 import EntityTippedArrow",
          "import net.minecraft.entity.projectile.EntityTippedArrow;" not in fairy_src,
          "仍保留箭矢 import —— 说明还有发射路径未替换")
    fairy_body = method_body(fairy_src, "public void attackEntityWithRangedAttack(")
    check("attackEntityWithRangedAttack 存在", bool(fairy_body))
    check("妖精远程攻击调用 spawnDanmaku", "spawnDanmaku(" in fairy_body,
          "未见 spawnDanmaku 调用")
    check("妖精远程攻击不含箭矢",
          "new EntityTippedArrow" not in strip_comments(fairy_body),
          "attackEntityWithRangedAttack 内仍在生成 EntityTippedArrow")
    spawn_body = method_body(fairy_src, "private void spawnDanmaku(")
    check("spawnDanmaku 生成 EntityDanmaku",
          "EntityDanmaku(" in spawn_body, "未见 EntityDanmaku 构造")
    check("妖精弹幕音效不是箭矢音效",
          "ENTITY_ARROW_SHOOT" not in fairy_src,
          "仍使用 ENTITY_ARROW_SHOOT")
    check("妖精保留了 90% 瞄准 / 三连扇形语义",
          "AIMED_SHOT_PROBABILITY" in fairy_body and "i * 15.0F" in fairy_body)

    print("\n=== 3. 弹幕实体与渲染 ===")
    check("EntityDanmaku 继承 EntityThrowable",
          "extends EntityThrowable" in danmaku_src)
    check("EntityDanmaku 无重力",
          re.search(r"getGravityVelocity\(\)\s*\{\s*return\s+0\.0F\s*;", danmaku_src) is not None,
          "缺少 getGravityVelocity()=0")
    check("EntityDanmaku 有颜色数据参数", "DataParameter<Integer> COLOR" in danmaku_src)
    check("EntityDanmaku 有 setDamage / setColor",
          "setDamage" in danmaku_src and "setColor" in danmaku_src)
    check("RenderDanmaku 继承 Render", re.search(r"extends\s+Render<", render_src) is not None)
    check("EntityDanmaku 已在 MaidEntities 注册",
          '"danmaku"' in entities_src, "MaidEntities 未注册 danmaku")
    check("RenderDanmaku 已在 ClientProxy 注册",
          "RenderDanmaku" in proxy_src, "ClientProxy 未绑定渲染器")

    print(f"\n结果: PASS={passed} FAIL={failed}")
    print(f"VERDICT: {'PASS' if failed == 0 else 'FAIL'}")
    sys.exit(0 if failed == 0 else 1)


if __name__ == "__main__":
    main()
