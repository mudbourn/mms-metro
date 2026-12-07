package info.mudbourn.mmsmetro.client.render;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;

// A hollow dark stack with a flared rim that sits on the furnace car as its chimney.
public class ChimneyModel extends EntityModel<MetroCarEntityRenderer.State> {

    public ChimneyModel(ModelPart root) {
        super(root);
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild(
            "stack",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-2.0f, -5.0f, -2.0f, 4.0f, 5.0f, 1.0f)
                .texOffs(0, 0).addBox(-2.0f, -5.0f, 1.0f, 4.0f, 5.0f, 1.0f)
                .texOffs(0, 0).addBox(-2.0f, -5.0f, -1.0f, 1.0f, 5.0f, 2.0f)
                .texOffs(0, 0).addBox(1.0f, -5.0f, -1.0f, 1.0f, 5.0f, 2.0f)
                .texOffs(0, 0).addBox(-1.0f, -2.0f, -1.0f, 2.0f, 1.0f, 2.0f),
            PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild(
            "rim",
            CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3.0f, -6.5f, -3.0f, 6.0f, 1.5f, 1.0f)
                .texOffs(0, 0).addBox(-3.0f, -6.5f, 2.0f, 6.0f, 1.5f, 1.0f)
                .texOffs(0, 0).addBox(-3.0f, -6.5f, -2.0f, 1.0f, 1.5f, 4.0f)
                .texOffs(0, 0).addBox(2.0f, -6.5f, -2.0f, 1.0f, 1.5f, 4.0f),
            PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 32);
    }
}
