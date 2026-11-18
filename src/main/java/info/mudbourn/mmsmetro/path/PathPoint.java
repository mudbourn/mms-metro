package info.mudbourn.mmsmetro.path;

import net.minecraft.world.phys.Vec3;

// A sampled point on a resolved path: where a car sits and how it is oriented.
public record PathPoint(Vec3 pos, float yaw, float pitch) {
}
