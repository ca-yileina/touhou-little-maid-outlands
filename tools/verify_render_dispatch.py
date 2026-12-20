#!/usr/bin/env python3
"""用真实 GeoRenderMaid 与可抛异常的绘制替身，离线检验分派、回退和重载。"""
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
PKG = 'com.github.tartaricacid.touhoulittlemaid'
CLIENT = PKG + '.client'
SRC = ROOT / 'src/main/java' / CLIENT.replace('.', '/')
GEO = 'software.bernie.geckolib3'
MC = 'net.minecraft'
JDK = Path(os.environ['JAVA_HOME']) / 'bin' if os.environ.get('JAVA_HOME') else Path()

# 仅模拟所依赖的游戏接口。每次绘制先登记调用，再按测试要求抛异常。
stubs = {
    MC + '.util.ResourceLocation': 'class ResourceLocation {}',
    MC + '.client.Minecraft': 'class Minecraft {public Object player=new Object(); public static Minecraft getMinecraft(){return new Minecraft();}}',
    MC + '.client.renderer.entity.RenderManager': 'class RenderManager {}',
    MC + '.client.renderer.GlStateManager': '''class GlStateManager {
        public static int depth;
        public static void pushMatrix(){depth++;} public static void popMatrix(){depth--;}
        public static void translate(double x,double y,double z){} public static void scale(float x,float y,float z){}
    }''',
    GEO + '.resource.GeckoLibCache': 'class GeckoLibCache { public static Object getInstance(){return null;} }',
    CLIENT + '.MaidGeoBatch': 'class MaidGeoBatch { void draw(GeoModel m,float r,float g,float b,float a){} void draw(GeoModel m,Object maid,float p,float r,float g,float b,float a){} }',
    GEO + '.geo.render.built.GeoModel': 'class GeoModel {}',
    PKG + '.entity.EntityMaid': '''record EntityMaid(String getModelId) {
        public static int ticksExisted; public boolean hasCustomName(){return false;}
        public boolean isInvisible(){return getModelId.startsWith("b:hidden");}
        public boolean isInvisibleToPlayer(Object viewer){return getModelId.equals("b:hidden");}
        public String getName(){return "";} public boolean isSitting(){return false;} public String getEmote(){return Probe.emote;}
    }''',
    PKG + '.TouhouLittleMaid': '''class TouhouLittleMaid {
        public static final TouhouLittleMaid LOGGER = new TouhouLittleMaid();
        public void info(String msg, Object... args){Probe.logs.add(msg.replace("{}", "%s").formatted(args));}
        public void warn(String msg, Object... args){info(msg,args);}
    }''',
    GEO + '.renderers.geo.GeoEntityRenderer': '''class GeoEntityRenderer<T> {
        protected RenderManager renderManager;
        protected boolean renderOutlines;
        public GeoEntityRenderer(RenderManager mgr, Object model){renderManager=mgr;}
        protected void addLayer(Object layer){} protected void applyRotations(T m,float a,float b,float c){}
        public ResourceLocation getTextureLocation(T m){return null;}
        public GeoEntityRenderer<T> getGeoModelProvider(){return this;}
        public ResourceLocation getModelLocation(T m){return null;} public GeoModel getModel(ResourceLocation loc){Probe.geoLookups++;return null;}
        public void render(GeoModel geo,T m,float p,float r,float g,float b,float a){}
        public void doRender(T m,double x,double y,double z,float yaw,float ticks){Probe.draw('S');}
    }''',
    CLIENT + '.Probe': (ROOT / 'tools/render/Probe.java').read_text(encoding='utf-8'),
}
imports = f'''import {CLIENT}.Probe;
import {PKG}.entity.EntityMaid;
import {MC}.util.ResourceLocation;
import {MC}.client.renderer.GlStateManager;
import {MC}.client.renderer.entity.RenderManager;
import {GEO}.geo.render.built.GeoModel;
'''
with tempfile.TemporaryDirectory() as tmp:
    files = [SRC / 'GeoRenderMaid.java', SRC / 'RenderOptions.java']
    for name, source in stubs.items():
        package, _, simple = name.rpartition('.')
        path = Path(tmp) / (simple + '.java')
        path.write_text(f'package {package};\n{imports}public {source}', encoding='utf-8')
        files.append(path)
    subprocess.run([JDK / 'javac', '-proc:none', '--release', '25', '-encoding', 'UTF-8',
                    '-classpath', tmp, '-d', tmp, *files], check=True)
    env = {k: v for k, v in os.environ.items() if k not in
           ('TLM_NATIVE_MODELS', 'TLM_NATIVE_RENDER', 'TLM_LEGACY_BEDROCK')}
    for mode, flags in [('default', {}), ('legacy', {'TLM_LEGACY_BEDROCK': '1'}),
                        ('force', {'TLM_NATIVE_RENDER': '1', 'TLM_LEGACY_BEDROCK': '1'})]:
        subprocess.run([JDK / 'java', '-ea', '-classpath', tmp, '-Dtlm.nativeModels=b:list,g:test',
                        CLIENT + '.Probe', mode], env=env | flags, check=True)
print('PASS 渲染分派、数字开关、模型强制列表、异常回退、日志去重及资源重载')
