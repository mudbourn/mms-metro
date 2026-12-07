package info.mudbourn.mmsmetro.client.render;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.object.cart.MinecartModel;
import net.minecraft.client.renderer.entity.state.MinecartRenderState;

// Wheeled cart model ported from Nekomas Fixed Minecraft (MIT, Green_Jab), with wheels spun from the car's arc length.
public class MetroCarModel extends MinecartModel {

    // Rolling radius in blocks that turns travelled distance into a calm wheel rotation.
    private static final float WHEEL_RADIUS = 0.5f;

    // Distance of one full wheel turn, used to keep the angle small and precise.
    private static final float WHEEL_TURN = (float) (2.0 * Math.PI) * WHEEL_RADIUS;

    private static final CubeDeformation NONE = new CubeDeformation(0.0f);
    private static final CubeDeformation POST = new CubeDeformation(0.1f);
    private static final CubeDeformation PANEL = new CubeDeformation(0.01f);

    private final ModelPart[] wheels;

    // Pixels cut from the top of a furnace car's walls, keeping their bottoms on the base.
    private static final float LOW_CUT = 3.0f;

    // Which share of the cubes an instance draws, so the trim can take the line colour alone.
    public enum Layer {
        ALL,
        BODY,
        TRIM
    }

    // Parts of the side ridges and underside that carry the line colour.
    private static final String[] TRIM_PARTS = {"front_tile", "cube_r1", "cube_r3", "cube_r4", "cube_r7"};

    // Parts under the top group that keep the texture's own colour.
    private static final String[] BODY_PARTS = {"cube_r2", "cube_r5", "cube_r6", "cube_r8"};

    public MetroCarModel(ModelPart root, Layer layer) {
        super(root);

        ModelPart group = root.getChild("group");
        ModelPart top = group.getChild("top");
        if (layer == Layer.BODY) {
            top.skipDraw = true;
            group.getChild("base").visible = false;
            group.getChild("foundation").visible = false;
            for (String name : TRIM_PARTS) {
                top.getChild(name).visible = false;
            }
        } else if (layer == Layer.TRIM) {
            group.getChild("chain").visible = false;
            group.getChild("wheels").visible = false;
            for (String name : BODY_PARTS) {
                top.getChild(name).visible = false;
            }
        }

        ModelPart wheelGroup = group.getChild("wheels");
        this.wheels = new ModelPart[] {
            wheelGroup.getChild("wheel1"),
            wheelGroup.getChild("wheel2"),
            wheelGroup.getChild("wheel3"),
            wheelGroup.getChild("wheel4")
        };
    }

    // Builds the car mesh, with the walls cut down by LOW_CUT pixels for a low furnace car.
    public static LayerDefinition createBodyLayer(boolean low) {
        float cut = low ? LOW_CUT : 0.0f;
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition group = mesh.getRoot().addOrReplaceChild(
            "group",
            CubeListBuilder.create(),
            PartPose.offset(0.0f, -4.0f, 0.0f));

        group.addOrReplaceChild(
            "base",
            CubeListBuilder.create().texOffs(19, 17).addBox(-11.0f, -1.0f, -9.0f, 22.0f, 1.0f, 18.0f, NONE),
            PartPose.offset(0.0f, 6.0556f, 0.0f));

        PartDefinition top = group.addOrReplaceChild(
            "top",
            CubeListBuilder.create()
                .texOffs(9, 4).addBox(-10.4544f, -4.1927f + cut, 7.4385f, 22.0f, 2.0f, 2.0f, NONE)
                .texOffs(82, 10).addBox(9.5456f, -4.1927f + cut, -6.5615f, 2.0f, 2.0f, 14.0f, NONE)
                .texOffs(9, 0).addBox(-10.4544f, -4.1927f + cut, -8.5615f, 22.0f, 2.0f, 2.0f, NONE),
            PartPose.offset(-0.5456f, 0.2482f, -0.4385f));
        top.addOrReplaceChild(
            "cube_r1",
            CubeListBuilder.create()
                .texOffs(0, 5).addBox(-1.0f, -3.5f + cut, -1.0f, 2.0f, 8.0f - cut, 1.0f, POST)
                .texOffs(0, 5).addBox(-19.5f, -3.5f + cut, -1.0f, 2.0f, 8.0f - cut, 1.0f, POST),
            PartPose.offsetAndRotation(9.7956f, 0.3073f, -6.5615f, 0.0873f, 0.0f, 0.0f));
        top.addOrReplaceChild(
            "cube_r2",
            CubeListBuilder.create().texOffs(7, 3).addBox(-0.5f, -3.5f + cut, -7.0f, 1.0f, 7.0f - cut, 14.0f, NONE),
            PartPose.offsetAndRotation(9.7456f, 1.3073f, 0.4385f, 0.0f, 0.0f, 0.0873f));
        top.addOrReplaceChild(
            "cube_r3",
            CubeListBuilder.create()
                .texOffs(0, 5).addBox(-1.0f, -3.5f + cut, 0.0f, 2.0f, 8.0f - cut, 1.0f, POST)
                .texOffs(0, 5).addBox(-19.5f, -3.5f + cut, 0.0f, 2.0f, 8.0f - cut, 1.0f, POST),
            PartPose.offsetAndRotation(9.7956f, 0.3073f, 7.4385f, -0.0873f, 0.0f, 0.0f));
        top.addOrReplaceChild(
            "cube_r4",
            CubeListBuilder.create()
                .texOffs(0, 5).addBox(0.0f, -3.5f + cut, 0.0f, 1.0f, 8.0f - cut, 1.0f, POST)
                .texOffs(0, 5).addBox(-19.5f, -3.5f + cut, 0.0f, 1.0f, 8.0f - cut, 1.0f, POST),
            PartPose.offsetAndRotation(9.7956f, 0.3073f, 6.2385f, -0.0873f, 0.0f, 0.0f));
        top.addOrReplaceChild(
            "cube_r5",
            CubeListBuilder.create().texOffs(27, 8).addBox(-10.0f, -3.5f + cut, -0.5f, 20.0f, 7.0f - cut, 1.0f, PANEL),
            PartPose.offsetAndRotation(0.5456f, 1.2573f, 7.4885f, -0.1309f, 0.0f, 0.0f));
        top.addOrReplaceChild(
            "cube_r6",
            CubeListBuilder.create().texOffs(7, 3).mirror().addBox(-0.5f, -3.5f + cut, -7.0f, 1.0f, 7.0f - cut, 14.0f, NONE).mirror(false),
            PartPose.offsetAndRotation(-8.6794f, 1.3073f, 0.4385f, 0.0f, 0.0f, -0.0873f));
        top.addOrReplaceChild(
            "cube_r7",
            CubeListBuilder.create()
                .texOffs(0, 5).addBox(0.0f, -3.5f + cut, -1.0f, 1.0f, 8.0f - cut, 1.0f, POST)
                .texOffs(0, 5).addBox(-19.5f, -3.5f + cut, -1.0f, 1.0f, 8.0f - cut, 1.0f, POST),
            PartPose.offsetAndRotation(9.7956f, 0.3073f, -5.3615f, 0.0873f, 0.0f, 0.0f));
        top.addOrReplaceChild(
            "cube_r8",
            CubeListBuilder.create().texOffs(6, 8).addBox(-10.0f, -3.5f + cut, -0.5f, 20.0f, 7.0f - cut, 1.0f, PANEL),
            PartPose.offsetAndRotation(0.5456f, 1.2573f, -6.6115f, 0.1309f, 0.0f, 0.0f));
        top.addOrReplaceChild(
            "front_tile",
            CubeListBuilder.create().texOffs(82, 10).addBox(-1.0f, -1.0f, -7.0f, 2.0f, 2.0f, 14.0f, NONE),
            PartPose.offset(-9.4544f, -3.1927f + cut, 0.4385f));

        PartDefinition chain = group.addOrReplaceChild(
            "chain",
            CubeListBuilder.create(),
            PartPose.offset(-2.4375f, 4.7569f, 0.5f));
        chain.addOrReplaceChild(
            "chain_w_hook",
            CubeListBuilder.create()
                .texOffs(10, 18).mirror().addBox(-3.875f, -0.5f, 0.5f, 4.0f, 1.0f, 1.0f, NONE).mirror(false)
                .texOffs(12, 18).addBox(-3.875f, -0.5f, -0.5f, 1.0f, 1.0f, 1.0f, NONE)
                .texOffs(10, 18).mirror().addBox(-3.875f, -0.5f, -1.5f, 4.0f, 1.0f, 1.0f, NONE).mirror(false)
                .texOffs(12, 18).addBox(-1.875f, -0.5f, -0.5f, 2.0f, 1.0f, 1.0f, NONE),
            PartPose.offset(-6.6875f, -0.2569f, 0.0f));
        PartDefinition separateChain = chain.addOrReplaceChild(
            "separate_chain",
            CubeListBuilder.create(),
            PartPose.offset(13.6042f, 0.7431f, 0.0f));
        separateChain.addOrReplaceChild(
            "cube_r9",
            CubeListBuilder.create()
                .texOffs(11, 18).mirror().addBox(-0.75f, -0.5f, -1.5f, 2.0f, 1.0f, 1.0f, NONE).mirror(false)
                .texOffs(12, 18).addBox(-0.75f, -0.5f, -0.5f, 1.0f, 1.0f, 1.0f, NONE)
                .texOffs(11, 18).mirror().addBox(-0.75f, -0.5f, 0.5f, 2.0f, 1.0f, 1.0f, NONE).mirror(false),
            PartPose.offsetAndRotation(1.0833f, 0.0f, 0.0f, 0.0f, 3.1416f, 0.0f));
        chain.addOrReplaceChild(
            "hook",
            CubeListBuilder.create()
                .texOffs(0, 15).addBox(-0.5f, 0.5f, -0.5f, 1.0f, 3.0f, 1.0f, NONE)
                .texOffs(0, 15).addBox(-0.5f, 0.0f, -1.0f, 1.0f, 0.5f, 2.0f, NONE)
                .texOffs(0, 15).addBox(-0.5f, -1.5f, -1.0f, 1.0f, 0.5f, 2.0f, NONE)
                .texOffs(1, 15).mirror().addBox(-0.5f, -1.0f, -1.0f, 1.0f, 1.0f, 0.5f, NONE).mirror(false)
                .texOffs(1, 15).mirror().addBox(-0.5f, -1.0f, 0.5f, 1.0f, 1.0f, 0.5f, NONE).mirror(false),
            PartPose.offsetAndRotation(-9.0625f, -1.2014f, 0.0f, 0.0f, -1.5708f, 0.0f));

        PartDefinition wheels = group.addOrReplaceChild(
            "wheels",
            CubeListBuilder.create(),
            PartPose.offset(6.5f, 8.5556f, 5.1667f));
        wheels.addOrReplaceChild("wheel1", outerWheel(), PartPose.offset(0.0f, 0.0f, -1.0f));
        wheels.addOrReplaceChild("wheel2", outerWheel(), PartPose.offset(-13.0f, 0.0f, -1.0f));
        wheels.addOrReplaceChild(
            "wheel3",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-1.5f, -1.5f, 0.8333f, 3.0f, 3.0f, 1.0f, NONE)
                .texOffs(0, 0).addBox(-0.5f, -0.5f, -0.1667f, 1.0f, 1.0f, 3.0f, NONE),
            PartPose.offset(-13.0f, 0.0f, -10.0f));
        wheels.addOrReplaceChild("wheel4", innerWheel(), PartPose.offset(0.0f, 0.0f, -10.0f));

        // Axle beam with its middle two pixels cut out, so the wheels sit one pixel further in on each side.
        group.addOrReplaceChild(
            "foundation",
            CubeListBuilder.create()
                .texOffs(58, 0).addBox(-10.0f, -1.0f, -2.0f, 20.0f, 3.0f, 2.0f, NONE)
                .texOffs(58, 0).addBox(-10.0f, -1.0f, 0.0f, 20.0f, 3.0f, 2.0f, NONE),
            PartPose.offset(0.0f, 7.0556f, 0.0f));

        return LayerDefinition.create(mesh, 128, 64);
    }

    // Wheel on the +Z side, its axle pointing inward toward -Z.
    private static CubeListBuilder outerWheel() {
        return CubeListBuilder.create()
            .texOffs(0, 0).addBox(-0.5f, -0.5f, -2.1667f, 1.0f, 1.0f, 3.0f, NONE)
            .texOffs(0, 0).addBox(-1.5f, -1.5f, -1.1667f, 3.0f, 3.0f, 1.0f, NONE);
    }

    // Wheel on the -Z side, its axle pointing inward toward +Z.
    private static CubeListBuilder innerWheel() {
        return CubeListBuilder.create()
            .texOffs(0, 0).addBox(-1.5f, -1.5f, 0.8333f, 3.0f, 3.0f, 1.0f, NONE)
            .texOffs(0, 0).addBox(-0.5f, -0.5f, -0.1667f, 1.0f, 1.0f, 3.0f, NONE);
    }

    @Override
    public void setupAnim(MinecartRenderState state) {
        super.setupAnim(state);

        if (state instanceof MetroCarEntityRenderer.State car) {
            float angle = (car.arcLength % WHEEL_TURN) / WHEEL_RADIUS;
            for (ModelPart wheel : this.wheels) {
                wheel.zRot = angle;
            }
        }
    }
}
