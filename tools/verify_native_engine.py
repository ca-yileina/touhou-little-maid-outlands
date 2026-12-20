#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
原生 Bedrock 引擎离线渲染验证 —— 逐行复刻 BedrockNativeModel.java 的算法。

不依赖 MC/JDK，直接读 Elaina geo + 贴图，用软件光栅化把 quad 渲染成 PNG。
目的：在不启动游戏的前提下，验证「上游红袍能否被我们的引擎正确还原」。
若本脚本渲染出纯红袍裙 ≈ /tmp/upstream.png，则证明 Java 引擎算法正确。

用法：
  python3 tools/verify_native_engine.py
      —— 自包含算法门禁（build206）：用合成 geo 校验骨骼树 / box UV 展开 /
         per-face UV / mirror 序 / 常量表，不依赖任何外部文件，退出码 0/1。
  python3 tools/verify_native_engine.py <geo.json> <texture.png> <out.png>
      —— 交互式离线渲染，产出 PNG 供人工查看（不作为门禁）。

build206：此前本脚本无参时会 IndexError 假失败，混在 verify_*.py 统一门禁里
每次都报 FAIL。现在无参走真正的算法自检，把新引擎的核心常量与展开公式纳入
自动化回归；需要外部贴图/geo 的交互渲染保留为带参模式。
"""
from __future__ import annotations
import json, math, sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

# 与 BedrockNativeModel.java 完全一致的常量
# build234：south 面绕序修正为 (4,5,6,7)（原 (4,5,7,6) 是自交蝴蝶结，面积=0）
VERTEX_ORDER = [(5,4,0,1),(2,3,7,6),(1,0,3,2),(4,5,6,7),(0,4,7,3),(5,1,2,6)]
FACE_ORDER = ("down","up","north","south","west","east")
PERFACE_JSON_KEY = ("up","down","north","south","east","west")
UV_ORDER_NO_MIRROR = [(1,2,6,7),(2,3,7,6),(1,2,7,8),(4,5,7,8),(0,1,7,8),(2,4,7,8)]
UV_ORDER_MIRRORED = [(2,1,6,7),(3,2,7,6),(2,1,7,8),(5,4,7,8),(4,2,7,8),(1,0,7,8)]
FACE_LIGHT = [0.62,1.0,0.82,0.86,0.78,0.78]

def convert_rotation(d): return math.radians(d)
def num(o,k,d=0.0):
    try: return float(o.get(k,d))
    except: return d
def vec(o,k,d):
    v=o.get(k)
    if not isinstance(v,list): return list(d)
    return [float(x) for x in v]

class Node:
    def __init__(self):
        self.name=""; self.p=[0,0,0]; self.r=[0,0,0]; self.init=[0,0,0]
        self.mirror=False; self.quads=[]; self.children=[]

class Quad:
    def __init__(self):
        self.v=[]; self.uv=[]; self.light=1.0; self.face=""

class Model:
    def __init__(self):
        self.root=Node(); self.by_name={}; self.tw=64; self.th=64

def cube_vertices(lo,hi):
    x0,y0,z0=lo; x1,y1,z1=hi
    return [(x0,y0,z0),(x1,y0,z0),(x1,y1,z0),(x0,y1,z0),
            (x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1)]

def face_uv(u,v,du,dv,rot,tw,th):
    u1,v1=u/tw,v/th; u2,v2=(u+du)/tw,(v+dv)/th
    return {
        0:[(u2,v1),(u1,v1),(u1,v2),(u2,v2)],
        90:[(u1,v1),(u1,v2),(u2,v2),(u2,v1)],
        180:[(u1,v2),(u2,v2),(u2,v1),(u1,v1)],
        270:[(u2,v2),(u2,v1),(u1,v1),(u1,v2)],
    }[rot]

def parse(doc):
    m=Model()
    if "minecraft:geometry" in doc:
        geo=doc["minecraft:geometry"][0]; desc=geo["description"]
        m.tw=int(num(desc,"texture_width",64)); m.th=int(num(desc,"texture_height",64))
        bones=geo["bones"]
    else:
        legacy=None
        for k,v in doc.items():
            if k.startswith("geometry.") and isinstance(v,dict): legacy=v; break
        if legacy is None: raise ValueError("no geometry")
        if "description" in legacy:
            d=legacy["description"]
            m.tw=int(num(d,"texture_width",num(legacy,"texturewidth",64)))
            m.th=int(num(d,"texture_height",num(legacy,"textureheight",64)))
        else:
            m.tw=int(num(legacy,"texturewidth",64)); m.th=int(num(legacy,"textureheight",64))
        bones=legacy["bones"]

    index={b.get("name",""):b for b in bones if isinstance(b,dict)}
    for b in bones:
        if not isinstance(b,dict): continue
        n=Node(); n.name=b.get("name",""); m.by_name[n.name]=n
    for b in bones:
        if not isinstance(b,dict): continue
        n=m.by_name[b.get("name","")]
        parent=b.get("parent")
        p=m.by_name.get(parent) if parent else None
        (p.children if p else m.root.children).append(n)
    for b in bones:
        if not isinstance(b,dict): continue
        fill_bone(m,b,index)
    return m

def fill_bone(m,bone,index):
    n=m.by_name[bone.get("name","")]
    n.mirror=bool(bone.get("mirror",False))
    pivot=vec(bone,"pivot",[0,0,0])
    parent=bone.get("parent")
    for i in range(3):
        if parent and parent in index:
            pp=vec(index[parent],"pivot",[0,0,0])
            v=(pp[i]-pivot[i]) if i==1 else (pivot[i]-pp[i])
        else:
            v=(24.0-pivot[i]) if i==1 else pivot[i]
        n.p[i]=v
    rot=bone.get("rotation")
    if isinstance(rot,list):
        n.r=[convert_rotation(float(x)) for x in rot]; n.init=list(n.r)
    for cube in bone.get("cubes") or []:
        cm=bool(cube.get("mirror",n.mirror))
        bake_cube(m,n,cube,pivot,cm)

def bake_cube(m,bone,cube,bone_pivot,mirror):
    origin=vec(cube,"origin",[0,0,0]); size=vec(cube,"size",[1,1,1])
    inflate=num(cube,"inflate",0.0); cube_rot=cube.get("rotation")
    target=bone; eff_pivot=bone_pivot
    if isinstance(cube_rot,list):
        cn=Node(); cp=vec(cube,"pivot",[0,0,0])
        for i in range(3):
            v=(bone_pivot[i]-cp[i]) if i==1 else (cp[i]-bone_pivot[i])
            cn.p[i]=v
        cn.r=[convert_rotation(float(x)) for x in cube_rot]; cn.init=list(cn.r)
        bone.children.append(cn); target=cn; eff_pivot=cp
    ox=origin[0]-eff_pivot[0]
    oy=eff_pivot[1]-origin[1]-size[1]
    oz=origin[2]-eff_pivot[2]
    lo=[ox-inflate,oy-inflate,oz-inflate]
    hi=[ox+size[0]+inflate,oy+size[1]+inflate,oz+size[2]+inflate]
    vv=cube_vertices(lo,hi)
    uv=cube.get("uv")
    if isinstance(uv,dict):
        for i in range(6):
            face=FACE_ORDER[i]; key=PERFACE_JSON_KEY[i]
            f=uv.get(key) or uv.get(face)
            if not isinstance(f,dict): continue
            a=f.get("uv"); s=f.get("uv_size")
            if not isinstance(a,list) or not isinstance(s,list): continue
            u,v=float(a[0]),float(a[1]); du,dv=float(s[0]),float(s[1])
            if abs(du)<1e-9 and abs(dv)<1e-9: continue
            rot=int(f.get("uv_rotation",0))
            uvs=face_uv(u,v,du,dv,rot,m.tw,m.th)
            add_quad(target,vv,i,uvs,face)
    elif isinstance(uv,list) and len(uv)>=2:
        u,v=float(uv[0]),float(uv[1])
        dx,dy,dz=math.floor(size[0]),math.floor(size[1]),math.floor(size[2])
        ua=[u,u+dz,u+dz+dx,u+dz+dx+dx,u+dz+dx+dz,u+dz+dx+dz+dx,v,v+dz,v+dz+dy]
        order=UV_ORDER_MIRRORED if mirror else UV_ORDER_NO_MIRROR
        for i in range(6):
            a,b,c,d=order[i]
            uvs=[(ua[b]/m.tw,ua[c]/m.th),(ua[a]/m.tw,ua[c]/m.th),
                 (ua[a]/m.tw,ua[d]/m.th),(ua[b]/m.tw,ua[d]/m.th)]
            add_quad(target,vv,i,uvs,FACE_ORDER[i])

def add_quad(node,vv,i,uvs,face):
    q=Quad(); vo=VERTEX_ORDER[i]
    for k in range(4):
        q.v.append(vv[vo[k]]); q.uv.append(uvs[k])
    q.light=FACE_LIGHT[i]; q.face=face
    node.quads.append(q)

# ---- 变换矩阵（列向量，与 GlStateManager.translate/rotate 一致） ----
def I(): return np.eye(4)
def T(x,y,z):
    m=I(); m[0,3],m[1,3],m[2,3]=x,y,z; return m
def Rx(a):
    a=math.radians(a); c,s=math.cos(a),math.sin(a); m=I()
    m[1,1],m[1,2],m[2,1],m[2,2]=c,-s,s,c; return m
def Ry(a):
    a=math.radians(a); c,s=math.cos(a),math.sin(a); m=I()
    m[0,0],m[0,2],m[2,0],m[2,2]=c,s,-s,c; return m
def Rz(a):
    a=math.radians(a); c,s=math.cos(a),math.sin(a); m=I()
    m[0,0],m[0,1],m[1,0],m[1,1]=c,-s,s,c; return m
def node_matrix(n):
    # translate(pivot/16) 然后 rotate ZYX（度）
    m=T(n.p[0]/16,n.p[1]/16,n.p[2]/16)
    if n.r[0] or n.r[1] or n.r[2]:
        rz=Rz(math.degrees(n.r[2])); ry=Ry(math.degrees(n.r[1])); rx=Rx(math.degrees(n.r[0]))
        m=m@rz@ry@rx
    return m

def collect(node,parent_m,out):
    m=parent_m@node_matrix(node)
    for q in node.quads:
        verts=[]
        for v in q.v:
            r=m@np.array([v[0]/16,v[1]/16,v[2]/16,1.0])
            verts.append((r[0],r[1],r[2]))
        out.append((verts,q))
    for c in node.children:
        collect(c,m,out)

def self_check():
    """自包含算法门禁：合成 geo 校验 BedrockNativeModel.java 的复刻不变量。

    不依赖任何外部 geo/贴图/Pillow 图像内容，可在统一门禁里无参直接跑。
    校验点：常量表自洽、骨骼父子链、box UV 展开公式、mirror 序、
    per-face UV 与 uv_rotation、顶点序合法性。
    """
    checks=[]
    def ck(name,cond): checks.append((name,bool(cond)))

    # 1) 常量表自洽（与 Java 侧 UV_ORDER / VERTEX_ORDER / FACE_LIGHT 对应）
    ck("VERTEX_ORDER 6 面 x 4 顶点", len(VERTEX_ORDER)==6 and all(len(x)==4 for x in VERTEX_ORDER))
    ck("FACE_ORDER 6 面", len(FACE_ORDER)==6 and len(set(FACE_ORDER))==6)
    ck("UV_ORDER 双表各 6 面", len(UV_ORDER_NO_MIRROR)==6 and len(UV_ORDER_MIRRORED)==6)
    ck("FACE_LIGHT 6 面", len(FACE_LIGHT)==6)
    ck("顶点索引落在 0..7", all(all(0<=i<8 for i in f) for f in VERTEX_ORDER))
    ck("UV 索引落在 0..8", all(all(0<=i<9 for i in f) for f in UV_ORDER_NO_MIRROR+UV_ORDER_MIRRORED))
    ck("FACE_LIGHT 值域 (0,1]", all(0.0<x<=1.0 for x in FACE_LIGHT))

    # 2) 合成 legacy geo：父骨骼 + 子骨骼，各带 1 个 box UV cube
    doc={"format_version":"1.10.0","geometry.selftest":{
        "texturewidth":64,"textureheight":64,
        "bones":[
            {"name":"body","pivot":[0,12,0],
             "cubes":[{"origin":[-4,8,-2],"size":[8,4,4],"uv":[0,0]}]},
            {"name":"head","parent":"body","pivot":[0,16,0],
             "cubes":[{"origin":[-2,16,-1],"size":[4,2,2],"uv":[16,0]}]},
        ]}}
    m=parse(doc)
    ck("legacy 贴图尺寸解析 64x64", (m.tw,m.th)==(64,64))
    ck("骨骼索引 2 个", len(m.by_name)==2)
    ck("根下只有 body", len(m.root.children)==1 and m.root.children[0].name=="body")
    ck("父子链 body->head", len(m.by_name["body"].children)==1
       and m.by_name["body"].children[0].name=="head")
    ck("box UV cube -> 6 面 quad", len(m.by_name["body"].quads)==6)
    ck("子骨骼 cube -> 6 面 quad", len(m.by_name["head"].quads)==6)
    ck("6 面名不重不漏", {q.face for q in m.by_name["body"].quads}==set(FACE_ORDER))
    ck("每面亮度绑定 FACE_LIGHT", sorted(round(q.light,3) for q in m.by_name["body"].quads)
       ==sorted(round(x,3) for x in FACE_LIGHT))

    # 3) box UV 展开公式：size=[8,4,4], uv=[0,0] -> north 面
    #    ua=[0, 4, 12, 20, 16, 24, 0, 4, 8]，order[2]=(1,2,7,8)
    north=next(q for q in m.by_name["body"].quads if q.face=="north")
    want=[(12/64,4/64),(4/64,4/64),(4/64,8/64),(12/64,8/64)]
    ck("north box UV 展开精确值", all(abs(a[0]-b[0])<1e-9 and abs(a[1]-b[1])<1e-9
                                    for a,b in zip(north.uv,want)))
    ck("quad 顶点 4 个且为 3 维", all(len(q.v)==4 and all(len(v)==3 for v in q.v)
                                   for q in m.by_name["body"].quads))

    # 4) mirror 走另一张 UV_ORDER 表
    import copy
    doc2=copy.deepcopy(doc); doc2["geometry.selftest"]["bones"][0]["mirror"]=True
    m2=parse(doc2)
    north2=next(q for q in m2.by_name["body"].quads if q.face=="north")
    ck("mirror 切换 UV 序", north2.uv!=north.uv)

    # 5) per-face UV + uv_rotation
    doc3={"minecraft:geometry":[{"description":{"texture_width":64,"texture_height":64},
        "bones":[{"name":"pf","pivot":[0,0,0],"cubes":[
            {"origin":[0,0,0],"size":[2,2,2],
             "uv":{"north":{"uv":[8,8],"uv_size":[2,2],"uv_rotation":90}}}]}]}]}
    m3=parse(doc3)
    pf=m3.by_name["pf"].quads
    ck("per-face 只生成声明的面", len(pf)==1 and pf[0].face=="north")
    # rot=90 -> [(u1,v1),(u1,v2),(u2,v2),(u2,v1)]
    want3=[(8/64,8/64),(8/64,10/64),(10/64,10/64),(10/64,8/64)]
    ck("per-face uv_rotation=90", len(pf)==1 and all(
        abs(a[0]-b[0])<1e-9 and abs(a[1]-b[1])<1e-9 for a,b in zip(pf[0].uv,want3)))

    failed=[n for n,ok in checks if not ok]
    for n,ok in checks:
        print(("  PASS " if ok else "  FAIL ")+n)
    print(f"RESULT: {len(checks)-len(failed)} PASS / {len(failed)} FAIL")
    return 1 if failed else 0


def main():
    if len(sys.argv)<4:
        return self_check()
    geo_path=Path(sys.argv[1]); tex_path=Path(sys.argv[2]); out_path=Path(sys.argv[3])
    doc=json.loads(geo_path.read_text("utf-8"))
    model=parse(doc)
    quads=[]
    for c in model.root.children: collect(c,I(),quads)
    # 统计颜色（quad UV 中心采样贴图）
    tex=Image.open(tex_path).convert("RGBA")
    arr=np.asarray(tex)
    from collections import Counter
    cc=Counter()
    for verts,q in quads:
        u=sum(x for x,y in q.uv)/4; v=sum(y for x,y in q.uv)/4
        px=int(u*model.tw)%tex.width; py=int(v*model.th)%tex.height
        r,g,b,a=arr[py,px]
        if a>32: cc[(r//32*32,g//32*32,b//32*32)]+=1
    print(f"quads={len(quads)} tex={tex.size} model tex={model.tw}x{model.th}")
    print("采样颜色分布 top10:",cc.most_common(10))

    # 简易正交投影渲染（正视 -Z），Y 翻转到屏幕
    S=64; W=H=512
    img=Image.new("RGBA",(W,H),(30,30,30,255))
    dr=ImageDraw.Draw(img)
    xs=[p[0] for vv,q in quads for p in vv]; ys=[p[1] for vv,q in quads for p in vv]
    zs=[p[2] for vv,q in quads for p in vv]
    cx=(min(xs)+max(xs))/2; cy=(min(ys)+max(ys))/2; cz=max(zs)
    sc=S
    def proj(p):
        return (W/2+(p[0]-cx)*sc, H/2-(p[1]-cy)*sc)
    # 按 z 排序（远的先画，正视图 z 大者近）
    quads_sorted=sorted(quads,key=lambda t: sum(p[2] for p in t[0])/4)
    for verts,q in quads_sorted:
        u=sum(x for x,y in q.uv)/4; v=sum(y for x,y in q.uv)/4
        px=min(int(u*model.tw),tex.width-1); py=min(int(v*model.th),tex.height-1)
        r,g,b,a=arr[py,px]
        if a<32: continue
        c=tuple(int(min(255,x*q.light)) for x in (r,g,b))
        pts=[proj(p) for p in verts]
        dr.polygon(pts,fill=c+(255,))
    img.save(out_path)
    print(f"输出 {out_path}")
    return 0

if __name__=="__main__":
    raise SystemExit(main())
