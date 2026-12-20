"""用上游源码运算几何，Minecraft 接口仅提供数据容器。用法见同目录 README.md。"""
from pathlib import Path
import os, subprocess, sys, tempfile

here = Path(__file__).resolve().parent
project = here.parents[1]
base = Path("com/github/tartaricacid")
up = Path(os.getenv("TLM_UPSTREAM", project.parent/"参考-上游26.1.2"))/base/"simplebedrockmodel/client/bedrock"
native = project/"src/main/java"/base/"touhoulittlemaid/client/bedrock"
cache = Path(os.getenv("GRADLE_USER_HOME", Path.home()/".gradle"))/"caches/modules-2/files-2.1"

def jar(group, name, version):
    return str(next((cache/group/name/version).glob(f"*/{name}-{version}.jar")))

deps = [jar("org.joml","joml","1.10.9"), jar("java3d","vecmath","1.5.2"),
        jar("org.apache.commons","commons-lang3","3.18.0"), jar("com.google.code.gson","gson","2.14.0")]
sources = [here/"Compare.java", native/"AnimBone.java", native/"BedrockNativeModel.java",
           up/"LegacyModelReader.java", up/"NewModelReader.java", up/"BedrockModelUtil.java",
           *up.glob("model/Bedrock*.java"), *(p for p in up.glob("pojo/*.java") if p.stem!="BedrockVersion")]
# 仅适配 26.1.2 游戏 API，不拷贝或改写上游计算代码。
stubs = {
    "org.jspecify.annotations.Nullable":"@interface Nullable {}",
    "javax.annotation.Nullable":"@interface Nullable {}",
    "net.minecraft.core.Direction":"enum Direction { DOWN, UP, NORTH, SOUTH, WEST, EAST }",
    "net.minecraft.world.phys.AABB":"class AABB { public AABB(float... v) {} }",
    "net.minecraft.util.Mth":"class Mth { public static int floor(float x){return (int)Math.floor(x);} }",
    "net.minecraft.util.LightCoordsUtil":"class LightCoordsUtil { public static int pack(int a,int b){return 0;} }",
    "net.minecraft.util.Util":"class Util { public static <T> T make(T t, java.util.function.Consumer<T> c){c.accept(t); return t;} }",
    "com.google.common.collect.Lists":"class Lists { public static <T> java.util.List<T> newArrayList(){return new java.util.ArrayList<>();} }",
    "it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap":"class Object2ObjectArrayMap<K,V> extends java.util.LinkedHashMap<K,V> {}",
    "net.minecraft.client.model.geom.PartPose":"""record PartPose(float xRot,float yRot,float zRot) {
        public static PartPose offsetAndRotation(float x,float y,float z,float a,float b,float c){return new PartPose(a,b,c);}
    }""",
    "net.minecraft.client.model.geom.ModelPart":"""class ModelPart {
        public float x,y,z,xRot,yRot,zRot,xScale=1,yScale=1,zScale=1;
        public boolean visible=true,skipDraw;
        public PartPose initialPose;
        public java.util.List<Cube> cubes;
        public java.util.Map<String,ModelPart> children;
        public ModelPart(java.util.List<Cube> c,java.util.Map<String,ModelPart> m){cubes=c; children=m;}
        public static class Cube {public Cube(Object... args){}}
        public void setPos(float a,float b,float c){x=a;y=b;z=c;}
        public void setInitialPose(PartPose p){initialPose=p;}
        public void resetPose(){}
        public void translateAndRotate(PoseStack p){}
        public void render(PoseStack p,VertexConsumer v,int l,int o,int c){}
        public void compile(PoseStack.Pose p,VertexConsumer v,int l,int o,int c){}
    }""",
    "com.mojang.blaze3d.vertex.PoseStack":"""class PoseStack {
        public record Pose(org.joml.Matrix4f pose,org.joml.Matrix3f normal){}
        private final java.util.Deque<Pose> stack=new java.util.ArrayDeque<>();
        public PoseStack(){stack.push(new Pose(new org.joml.Matrix4f(),new org.joml.Matrix3f()));}
        public Pose last(){return stack.element();}
        public void pushPose(){stack.push(new Pose(new org.joml.Matrix4f(last().pose),new org.joml.Matrix3f(last().normal)));}
        public void popPose(){stack.pop();}
        public void translate(float x,float y,float z){last().pose.translate(x,y,z);}
        public void mulPose(org.joml.Quaternionf q){last().pose.rotate(q);last().normal.rotate(q);}
        public void scale(float x,float y,float z){throw new UnsupportedOperationException();}
    }""",
    "com.mojang.blaze3d.vertex.VertexConsumer":"""abstract class VertexConsumer {
        public abstract VertexConsumer addVertex(float x,float y,float z);
        public abstract VertexConsumer setUv(float u,float v);
        public VertexConsumer setColor(int c){return this;}
        public VertexConsumer setOverlay(int c){return this;}
        public VertexConsumer setLight(int c){return this;}
        public VertexConsumer setNormal(float x,float y,float z){return this;}
    }"""
}
with tempfile.TemporaryDirectory() as tmp:
    for key, body in stubs.items():
        package, name = key.rsplit(".",1)
        file = Path(tmp)/package/(name+".java")
        file.parent.mkdir(exist_ok=True)
        file.write_text(f"package {package}; import com.mojang.blaze3d.vertex.*; public {body}")
        sources.append(file)
    cp = os.pathsep.join([tmp,*deps])
    subprocess.run(["javac","-encoding","UTF-8","-d",tmp,"-cp",cp,*sources],check=True)
    subprocess.run(["java","-ea","-cp",cp,"com.github.tartaricacid.touhoulittlemaid.client.bedrock.Compare",*sys.argv[1:]],check=True)
