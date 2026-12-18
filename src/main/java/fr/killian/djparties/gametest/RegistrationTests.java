package fr.killian.djparties.gametest;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.registry.ModBlocks;
import fr.killian.djparties.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(DJParties.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegistrationTests {
    private static final String TEMPLATE = "test/plancher";

    @GameTest(template = TEMPLATE)
    public static void blocksCanBePlaced(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        BlockState turntable = ModBlocks.TURNTABLE.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST);
        helper.setBlock(pos, turntable);
        helper.assertBlockState(pos, s -> s.is(ModBlocks.TURNTABLE.get())
                && s.getValue(HorizontalDirectionalBlock.FACING) == Direction.EAST, () -> "platine mal posee");
        helper.setBlock(pos, ModBlocks.COMPUTER.get());
        helper.assertBlockPresent(ModBlocks.COMPUTER.get(), pos);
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
