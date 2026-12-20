package com.github.tartaricacid.touhoulittlemaid.entity;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

/** Stable model IDs are written to both the placed entity and its dropped item. */
public enum ChairVariant {
    CUSHION("touhou_little_maid:cushion", 3, 1.0F, true),
    CLASS_CHAIR("touhou_little_maid:class_chair", 6, 1.0F, true),
    PLAY_STATION("touhou_little_maid:play_station", 1, 0.7F, true),
    TALL_STOOL("touhou_little_maid:tall_stool", 15, 1.0F, true),
    LOW_STOOL("touhou_little_maid:low_stool", 8, 1.0F, true),
    BARBECUE_BOOTH("touhou_little_maid:barbecue_booth", 16, 0.3F, true),
    LONG_STOOL("touhou_little_maid:long_stool", 7, 1.0F, true),
    BEACH_CHAIR("touhou_little_maid:beach_chair", 5, 1.0F, true),
    ANTI_COLLISION_BUCKET("touhou_little_maid:anti_collision_bucket", 14, 1.0F, true),
    PARK_BENCH("touhou_little_maid:park_bench", 7, 0.4F, true),
    RINNOSUKE_CHILDREN_TOYS("touhou_little_maid:rinnosuke_children_toys", 13, 1.0F, true),
    MOTO("touhou_little_maid:moto", 11, 0.7F, true),
    BOWL("touhou_little_maid:bowl", 2, 1.0F, true),
    NATIVE_DRUM("touhou_little_maid:native_drum", 14, 0.75F, true),
    PICNIC_CLOTH("next_update_model:picnic_cloth", 0, 0.2F, true),
    QINGLUKA("geckolib:qingluka", 0, 1.0F, true, 0.8F, false, "qingluka", "qingluka"),
    STAGE("next_update_model:stage", 0, 0.2F, false),
    JAPANESE_LOTTERY_MACHINE("next_update_model:japanese_lottery_machine", 0, 0.9F, false),
    FISHPOND("next_update_model:fishpond", 0, 0.2F, false),
    MINE("next_update_model:mine", 0, 0.2F, false),
    LOGGING_HUT("next_update_model:logging_hut", 0, 0.2F, false),
    KITCHEN("next_update_model:kitchen", 0, 0.25F, false),
    DINING_TABLE_DEFAULT("next_update_model:dining_table_default", 0, 0.25F, false),
    DINING_TABLE_SPRING("next_update_model:dining_table_spring", 0, 0.25F, false, 1.0F, false, "dining_table_default", "dining_table_spring"),
    DINING_TABLE_SUMMER("next_update_model:dining_table_summer", 0, 0.25F, false, 1.0F, false, "dining_table_default", "dining_table_summer"),
    DINING_TABLE_AUTUMN("next_update_model:dining_table_autumn", 0, 0.25F, false, 1.0F, false, "dining_table_default", "dining_table_autumn"),
    DINING_TABLE_WINTER("next_update_model:dining_table_winter", 0, 0.25F, false, 1.0F, false, "dining_table_default", "dining_table_winter"),
    CUMIN_LAMB_CHOP("next_update_model:cumin_lamb_chop", 0, 1.0F, false),
    HOT_SPRING("next_update_model:hot_spring", 0, 0.1F, false),
    ELITE_SLIME("next_update_model:elite_slime", 0, 0.5F, false),
    SLIME("next_update_model:slime", 0, 1.0F, true),
    FLIP_PHONE("next_update_model:flip_phone", 0, 1.0F, false),
    FOX_DEMON_STATUE("next_update_model:fox_demon_statue", 0, 0.9F, false),
    FOX_DEMON_STATUE_1("next_update_model:fox_demon_statue_1", 0, 0.9F, false, 1.0F, false, "fox_demon_statue", "fox_demon_statue_1"),
    BATHROOM("next_update_model:bathroom", 0, 0.5F, false, 1.25F, false, "bathroom", "bathroom"),
    BACKPACK("next_update_model:backpack", 0, 0.8F, false),
    CABINET("next_update_model:cabinet", 0, 0.5F, false),
    SINGLE_BED("next_update_model:single_bed", 0, 0.9F, false),
    DOUBLE_BED("next_update_model:double_bed", 0, 0.5F, false),
    SHRINE("next_update_model:shrine", 0, 0.2F, false),
    MODEL_3D_PRINTER("next_update_model:3d_printer", 0, 1.0F, false),
    DOORBELL_GROUND("next_update_model:doorbell_ground", 0, 1.75F, false),
    DOORBELL_WALL("next_update_model:doorbell_wall", 0, 1.75F, false, 1.0F, true, "doorbell_wall", "doorbell_wall"),
    EXCHANGE_MACHINE("next_update_model:exchange_machine", 0, 0.75F, false),
    CLASS_DESK("touhou_little_maid:class_desk", 15, 1.0F, false),
    KOTATSU("touhou_little_maid:kotatsu", 13, 0.4F, false),
    BARBECUE_BOOTH_2("touhou_little_maid:barbecue_booth_2", 2, 0.3F, false, 1.0F, false, "barbecue_booth_2", "barbecue_booth"),
    SQUARE_TABLE("touhou_little_maid:square_table", 15, 0.7F, false),
    MAHJONG_TABLE("touhou_little_maid:mahjong_table", 15, 0.9F, false),
    PARASOL("touhou_little_maid:parasol", 0, 0.6F, false),
    WATER_WHEEL("touhou_little_maid:water_wheel", 3, 0.4F, false),
    SAISEN_BAKO("touhou_little_maid:saisen_bako", 17, 0.7F, false),
    WELL("touhou_little_maid:well", 7, 0.9F, false),
    TORII("touhou_little_maid:torii", 7, 0.15F, false),
    TORII_2("touhou_little_maid:torii_2", 7, 0.15F, false, 1.0F, false, "torii_2", "torii"),
    TORII_3("touhou_little_maid:torii_3", 7, 0.12F, false, 1.0F, false, "torii_3", "torii"),
    EMA("touhou_little_maid:ema", 0, 0.6F, false),
    LUCKY_CAT_2M("touhou_little_maid:lucky_cat_2m", 0, 1.0F, false),
    YUMEMI_STRAWBERRY_MILK("touhou_little_maid:yumemi_strawberry_milk", 0, 1.0F, false),
    CRYSTALIZEDSUNS_MOMS_TOMBSTONE("touhou_little_maid:crystalizedsuns_moms_tombstone", 0, 1.0F, false),
    LEGENDARY_PIG_MAN("touhou_little_maid:legendary_pig_man", 3, 0.8F, false),
    HEAD_OF_ACADEMYCRAFT("touhou_little_maid:head_of_academycraft", 3, 0.8F, false),
    FOGG05("touhou_little_maid:fogg05", 3, 0.8F, false);

    public static final String MODEL_TAG = "ChairModelId";
    public final String id;
    public final String translationKey;
    public final double seatHeight;
    public final float itemScale;
    public final ResourceLocation geometry;
    public final ResourceLocation texture;

    public final boolean tameableCanRide;
    public final boolean noGravity;
    public final float entityScale;

    ChairVariant(String id, int seatPixels, float itemScale, boolean tameableCanRide) {
        this(id, seatPixels, itemScale, tameableCanRide, 1.0F, false, null, null);
    }

    ChairVariant(String id, int seatPixels, float itemScale, boolean tameableCanRide,
                 float entityScale, boolean noGravity, String geometryName, String textureName) {
        this.id = id;
        // ChairModelInfo.decorate subtracts the model origin before converting to blocks.
        this.seatHeight = (seatPixels - 3) / 16.0;
        this.itemScale = itemScale;
        this.tameableCanRide = tameableCanRide;
        this.entityScale = entityScale;
        this.noGravity = noGravity;
        ResourceLocation model = new ResourceLocation(id);
        String name = model.getPath();
        this.translationKey = "model." + model.getNamespace() + "." + name + ".name";
        this.geometry = new ResourceLocation("touhou_little_maid",
                "models/chair/" + (geometryName == null ? name : geometryName) + ".json");
        this.texture = new ResourceLocation("touhou_little_maid",
                "textures/chair/" + (textureName == null ? name : textureName) + ".png");
    }

    public static ChairVariant fromId(String id) {
        for (ChairVariant variant : values()) {
            if (variant.id.equals(id)) return variant;
        }
        return CUSHION;
    }

    public static ChairVariant fromStack(ItemStack stack) {
        return stack.hasTagCompound() ? fromId(stack.getTagCompound().getString(MODEL_TAG)) : CUSHION;
    }

    public void apply(ItemStack stack) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound().setString(MODEL_TAG, id);
    }
}
