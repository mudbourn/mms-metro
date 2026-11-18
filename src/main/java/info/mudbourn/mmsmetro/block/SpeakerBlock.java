package info.mudbourn.mmsmetro.block;

import info.mudbourn.mmsmetro.block.entity.SpeakerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// A station speaker: emits arrival sounds and, later, announcements. Placed
// near a station block; trains route their arrival audio to the nearest one.
public class SpeakerBlock extends BaseEntityBlock {

    public SpeakerBlock(Properties settings) {
        super(settings);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SpeakerBlockEntity(pos, state);
    }
}
