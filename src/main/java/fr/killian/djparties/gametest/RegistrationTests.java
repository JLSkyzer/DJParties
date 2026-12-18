package fr.killian.djparties.gametest;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.block.TurntableBlock;
import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.registry.ModBlocks;
import fr.killian.djparties.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DJParties.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegistrationTests {
    private static final String TEMPLATE = "test/plancher";

    @GameTest(template = TEMPLATE)
    public static void computerCanBePlaced(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, ModBlocks.COMPUTER.get());
        helper.assertBlockPresent(ModBlocks.COMPUTER.get(), pos);
        helper.succeed();
    }

    /** Un vrai clic droit avec l'objet : deux moities, la seconde a la droite du DJ ; casser l'une retire l'autre. */
    @GameTest(template = TEMPLATE)
    public static void turntableIsTwoBlocksAndBreaksTogether(GameTestHelper helper) {
        Player player = helper.makeMockPlayer();
        ItemStack stack = new ItemStack(ModItems.TURNTABLE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setYRot(0); // regarde le sud : la platine fait face au nord (vers le joueur)
        BlockPos floor = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
        InteractionResult result = stack.useOn(new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, stack, hit));
        if (!result.consumesAction()) {
            helper.fail("la platine n'a pas ete posee : " + result);
            return;
        }
        BlockPos main = new BlockPos(3, 2, 3);
        BlockState mainState = helper.getBlockState(main);
        if (!mainState.is(ModBlocks.TURNTABLE.get()) || mainState.getValue(TurntableBlock.PART) != TurntableBlock.Part.MAIN
                || mainState.getValue(HorizontalDirectionalBlock.FACING) != Direction.NORTH) {
            helper.fail("moitie principale incorrecte : " + mainState);
            return;
        }
        // Face au nord, la droite du DJ (qui regarde le sud) est l'ouest : x - 1.
        BlockPos ext = new BlockPos(2, 2, 3);
        helper.assertBlockState(ext, s -> s.is(ModBlocks.TURNTABLE.get()) && s.getValue(TurntableBlock.PART) == TurntableBlock.Part.EXT,
                () -> "moitie exterieure absente");
        helper.getLevel().setBlock(helper.absolutePos(ext), Blocks.AIR.defaultBlockState(), 3);
        helper.assertBlockPresent(Blocks.AIR, main);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void turntableNeedsRoomForItsSecondHalf(GameTestHelper helper) {
        Player player = helper.makeMockPlayer();
        ItemStack stack = new ItemStack(ModItems.TURNTABLE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setYRot(0);
        helper.setBlock(new BlockPos(2, 2, 3), Blocks.STONE);
        BlockPos floor = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
        stack.useOn(new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, stack, hit));
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 2, 3));
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void usbStickIdIsAssignedOnceAndStable(GameTestHelper helper) {
        ItemStack stack = new ItemStack(ModItems.USB_STICK.get());
        if (UsbStickItem.getId(stack).isPresent()) {
            helper.fail("une cle vierge ne doit pas avoir d'identifiant");
            return;
        }
        var first = UsbStickItem.getOrCreateId(stack);
        var second = UsbStickItem.getOrCreateId(stack);
        if (!first.equals(second) || UsbStickItem.getId(stack).filter(first::equals).isEmpty()) {
            helper.fail("l'identifiant doit rester le meme");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void recipesAreLoaded(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        for (String name : new String[]{"usb_stick", "computer", "turntable"}) {
            var id = new net.minecraft.resources.ResourceLocation(DJParties.MOD_ID, name);
            if (recipes.byKey(id).isEmpty()) {
                helper.fail("recette absente ou invalide : " + id);
                return;
            }
        }
        helper.succeed();
    }
}
