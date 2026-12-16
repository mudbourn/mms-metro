package info.mudbourn.mmsmetro.client.render;

import info.mudbourn.mmsmetro.picture.PictureSize;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

public class StationMapRenderState extends BlockEntityRenderState {

    public Direction facing = Direction.NORTH;
    public PictureSize size = PictureSize.SQUARE;
    public boolean showsMap = true;

    @Nullable
    public StationMapLayout.Station station;

    @Nullable
    public PictureStore.Picture picture;
}
