package fr.killian.djparties.block;

import fr.killian.djparties.regie.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

public final class SpeakerBlock extends HorizontalDirectionalBlock {
    public enum Kind {
        SPEAKER(64), SUBWOOFER(64), MONITOR(24), LINE_ARRAY(96);
        public final int range; Kind(int range) { this.range=range; }
    }
    public static final IntegerProperty VOLUME = IntegerProperty.create("volume",0,4);
    public static final IntegerProperty RANGE = IntegerProperty.create("range",0,3);
    private final Kind kind;
    public SpeakerBlock(Kind kind) {
        super(Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2f,6f).sound(SoundType.METAL));
        this.kind=kind;
        registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(VOLUME,4).setValue(RANGE,1));
    }
    public Kind kind() {return kind;}
    public int radius(BlockState s) {return Math.max(8, kind.range*(s.getValue(RANGE)+1)/2);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING,VOLUME,RANGE); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite()); }
    @Override public BlockState rotate(BlockState s,net.minecraft.world.level.block.Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override public BlockState mirror(BlockState s,net.minecraft.world.level.block.Mirror m){return s.rotate(m.getRotation(s.getValue(FACING)));}
    @Override public InteractionResult use(BlockState s,Level level,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit) {
        if (!p.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (p instanceof ServerPlayer player) {
            String dim=level.dimension().location().toString();
            for (Network n:RegieData.get(player.server).networks.values()) {
                if(n.findAt(dim,pos)!=null && !RegieService.canControl(player,n)) {
                    player.displayClientMessage(Component.translatable("djparties.regie.not_allowed",n.ownerName),true);
                    return InteractionResult.CONSUME;
                }
            }
            if(p.isShiftKeyDown()) s=s.cycle(RANGE); else s=s.cycle(VOLUME);
            level.setBlock(pos,s,3);
            player.displayClientMessage(Component.translatable("djparties.speaker.status",s.getValue(VOLUME)*25,radius(s)),true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
