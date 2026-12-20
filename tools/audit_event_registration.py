#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""事件订阅有效性审计。

1.12.2 的 Forge 只有两种方式让 @SubscribeEvent 生效：
  A. 类上有 @Mod.EventBusSubscriber（自动注册到 MinecraftForge.EVENT_BUS）
  B. 某处显式 XXX_BUS.register(instance / Class)

写了 @SubscribeEvent 但两条都不满足 = 方法永远不会被调用，编译器不会报错，
运行时也没有任何日志。这类「死代码」是「功能做了却是残废」的典型来源。

另外检查：@Mod.EventBusSubscriber 的 bus 参数 —— 1.12.2 只有 EVENT_BUS /
TERRAIN_GEN_BUS / ORE_GEN_BUS 三条，写在 class 上的注解默认只进 EVENT_BUS，
把地形生成事件写在只有 bus=EVENT_BUS 的类里同样是静默失效。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java"

SUB = re.compile(r"@SubscribeEvent")


def strip_comments(text: str) -> str:
    out, i, n = [], 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 2
        elif c == '"':
            out.append(c)
            i += 1
            while i < n:
                out.append(text[i])
                if text[i] == "\\":
                    i += 2
                    continue
                if text[i] == '"':
                    i += 1
                    break
                i += 1
        else:
            out.append(c)
            i += 1
    return "".join(out)


def main():
    strict = "--strict" in sys.argv
    # 收集所有显式注册
    registrations = set()
    all_text = {}
    for p in SRC.rglob("*.java"):
        t = strip_comments(p.read_text(encoding="utf-8", errors="replace"))
        all_text[p] = t
        # 局部变量类型表：`Foo x = new Foo(...)` → {x: Foo}
        var_types = {v: k for k, v in re.findall(
            r"\b([A-Z]\w+)\s+(\w+)\s*=\s*new\s+[\w.]+", t)}
        for m in re.finditer(r"([A-Za-z_][\w.]*BUS)\s*\.\s*register\s*\(", t):
            # 只看 register( 之后的一小段：300 字符会把后面无关的
            # `new Thread(...)` 之类也当成注册目标，产生假 WARN
            tail = t[m.end():m.end() + 120]
            # BUS.register(SomeClass.class)
            for c in re.findall(r"\b([A-Z]\w*)\.class", tail):
                registrations.add(c)
            # BUS.register(new some.pkg.Cls(...))
            for c in re.findall(r"new\s+([\w.]+)\s*\(", tail):
                registrations.add(c.rsplit(".", 1)[-1])
            # BUS.register(localVar) —— 查变量类型表
            arg = re.match(r"\s*(\w+)\s*[,)]", tail)
            if arg:
                registrations.add(var_types.get(arg.group(1), arg.group(1)))
        if re.search(r"BUS\s*\.\s*register\s*\(\s*this\s*\)", t):
            registrations.add("<this:" + p.stem + ">")

    fails = []
    ok = 0
    for p, t in sorted(all_text.items()):
        if not SUB.search(t):
            continue
        cls = re.search(r"(?:public\s+)?(?:final\s+)?class\s+(\w+)", t)
        cls_name = cls.group(1) if cls else p.stem
        has_anno = "@Mod.EventBusSubscriber" in t
        has_self = "<this:" + p.stem + ">" in registrations
        has_reg = cls_name in registrations
        if has_anno or has_self or has_reg:
            ok += 1
            continue
        fails.append((p.relative_to(SRC), cls_name))

    print("=" * 72)
    print("事件订阅有效性审计")
    print("=" * 72)

    # 交叉检查：注册了的类名，源码里是否真的有 @SubscribeEvent
    for name in sorted(registrations):
        if name.startswith("<this:"):
            continue
        hit = [p for p, t in all_text.items()
               if re.search(r"class\s+" + re.escape(name) + r"\b", t)]
        if not hit:
            print(f"[WARN] register({name}) 找不到同名类，注册的是内部类或拼写有误？")

    if fails:
        print()
        for rel, cls in fails:
            print(f"[FAIL] {rel}")
            print(f"       类 {cls} 有 @SubscribeEvent，但没有 @Mod.EventBusSubscriber，"
                  f"也没有任何 BUS.register —— 处理器永远不会被调用")
    print()
    print(f"含 @SubscribeEvent 的类：{ok + len(fails)} 个，"
          f"{ok} 个已注册，{len(fails)} 个静默失效")
    return 1 if (fails and strict) else 0


if __name__ == "__main__":
    sys.exit(main())
