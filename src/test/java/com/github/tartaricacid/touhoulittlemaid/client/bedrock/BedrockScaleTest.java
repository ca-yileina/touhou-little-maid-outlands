package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import org.junit.jupiter.api.Test;

import javax.vecmath.Vector3f;

import static org.junit.jupiter.api.Assertions.*;

class BedrockScaleTest {
    private static BedrockNativeModel rig() {
        return BedrockNativeModel.parse("""
                {"geometry.test":{"bones":[
                  {"name":"parent","pivot":[0,24,0]},
                  {"name":"hand","parent":"parent","pivot":[16,24,0]}
                ]}}
                """, "test:scale");
    }

    @Test
    void scaleUsesLocalAxesAndMovesChildAttachmentsWithoutScalingOwnPivot() {
        var model = rig();
        var parent = model.byName.get("parent");
        parent.scaleX(2);
        parent.scaleY(3);
        parent.scaleZ(4);
        parent.ox = 8;
        parent.rz = (float) (Math.PI / 2);
        var hand = model.attachMatrix("hand");
        assertEquals(0.5, hand.m03, 1e-6);
        assertEquals(2, hand.m13, 1e-6);
        assertEquals(4, hand.m22, 1e-6);
        assertEquals(hand, model.posedAttachment("hand"));
        assertEquals(0.5, model.posedAttachment("parent").m03, 1e-6);
    }

    @Test
    void nonUniformParentAndRotatedChildKeepNormalOrthogonalToSurface() {
        var model = rig();
        model.byName.get("parent").scaleX(3);
        var hand = model.byName.get("hand");
        hand.rz = 0.7F;
        var pose = model.attachMatrix("hand");
        var tangent = new Vector3f(pose.m00, pose.m10, pose.m20);
        var normal = new Vector3f(hand.normal.m01, hand.normal.m11, hand.normal.m21);
        assertEquals(0, tangent.dot(normal), 1e-5);
        assertTrue(hand.scaled);
    }

    @Test
    void negativeScaleReversesWindingOncePerMirroredHierarchy() {
        var model = rig();
        var parent = model.byName.get("parent");
        var hand = model.byName.get("hand");
        parent.scaleX(-2);
        model.updatePose();
        assertTrue(parent.mirrored);
        assertTrue(hand.mirrored);
        assertEquals(-0.5, parent.normal.m00);
        hand.scaleY(-1);
        model.updatePose();
        assertFalse(hand.mirrored);
        assertTrue(hand.drawn);
    }

    @Test
    void zeroScalePreservesPlanesButHidesCollapsedLinesWithoutNaNs() {
        var model = rig();
        var parent = model.byName.get("parent");
        var hand = model.byName.get("hand");
        parent.scaleX(0);
        model.updatePose();
        assertTrue(hand.drawn);
        assertTrue(hand.singular);
        assertEquals(1, hand.normal.m00);
        assertEquals(0, hand.normal.m11);
        parent.scaleY(0);
        model.updatePose();
        assertFalse(parent.drawn);
        assertFalse(hand.drawn);
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
            assertTrue(Float.isFinite(hand.normal.getElement(i, j)));
        }
        parent.resetAnimationScale();
        model.updatePose();
        assertTrue(hand.drawn);
        assertFalse(hand.singular);
        assertFalse(hand.scaled);
        assertEquals(1, model.posedAttachment("hand").m03);
    }

    @Test
    void contactShadowUsesInverseScaleAndSkipsSingularHead() {
        var model = BedrockNativeModel.parse("""
                {"geometry.test":{"bones":[
                  {"name":"head","pivot":[0,18,0],"cubes":[
                    {"origin":[-4,18,-4],"size":[8,8,8],"uv":[0,0]}]},
                  {"name":"body","pivot":[0,10.5,0],"cubes":[
                    {"origin":[-3,8.999,-3],"size":[6,9,6],"uv":[0,16]}]}
                ]}}
                """, "test:contact-scale");
        var head = model.byName.get("head");
        var body = model.byName.get("body");
        var face = body.quads.getFirst();
        float rest = face.contactLight(body, 2);
        head.scaleX(0.5F);
        model.updatePose();
        assertTrue(face.contactLight(body, 2) > rest);
        head.scaleY(0);
        model.updatePose();
        assertEquals(1, face.contactLight(body, 2));
    }
}
