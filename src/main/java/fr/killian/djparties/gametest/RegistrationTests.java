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

    // ------------------------------------------------------------------ logique serveur de la platine

    private static fr.killian.djparties.block.entity.TurntableBlockEntity placeTurntable(GameTestHelper helper, BlockPos rel) {
        BlockPos abs = helper.absolutePos(rel);
        var state = ModBlocks.TURNTABLE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
        helper.getLevel().setBlock(abs, state, 3);
        helper.getLevel().setBlock(abs.west(), state.setValue(TurntableBlock.PART, TurntableBlock.Part.EXT), 3);
        return (fr.killian.djparties.block.entity.TurntableBlockEntity) helper.getLevel().getBlockEntity(abs);
    }

    /** Une cle avec deux vrais fichiers dans le stockage du monde de test. */
    private static ItemStack usbWithTracks(String[] ids) throws Exception {
        ItemStack usb = new ItemStack(ModItems.USB_STICK.get());
        var lib = fr.killian.djparties.storage.DJStorage.usb(UsbStickItem.getOrCreateId(usb));
        for (int i = 0; i < ids.length; i++) {
            String id = fr.killian.djparties.storage.UsbLibrary.newTrackId();
            java.nio.file.Files.createDirectories(lib.stagingPath(id).getParent());
            java.nio.file.Files.write(lib.stagingPath(id), new byte[]{'O', 'g', 'g', 'S'});
            lib.commit(id, "Piste " + i, 90_000, 126.0, new byte[900]);
            ids[i] = id;
        }
        return usb;
    }

    @GameTest(template = TEMPLATE)
    public static void turntableAcceptsOnlyClaimedDjsAndClampsEverything(GameTestHelper helper) throws Exception {
        var turntable = placeTurntable(helper, new BlockPos(3, 2, 3));
        String[] ids = new String[2];
        turntable.insert(usbWithTracks(ids));
        java.util.UUID dj = java.util.UUID.randomUUID();
        java.util.UUID other = java.util.UUID.randomUUID();
        if (!turntable.claim(dj) || !turntable.claim(other) || turntable.operatorCount()!=2) {
            helper.fail("deux DJ doivent pouvoir ouvrir la platine");
            return;
        }
        var wish = new fr.killian.djparties.dj.MixState();
        wish.radius = 9999;
        wish.crossfader = 5f;
        wish.a.trackId = ids[0];
        wish.a.durationMs = 999_999_999L;   // mensonge : le serveur connait la duree reelle (90 s)
        wish.a.bpm = 9999;
        wish.a.playing = true;
        wish.a.positionMs = 5_000_000L;
        wish.a.tempo = 9f;
        wish.b.trackId = fr.killian.djparties.storage.UsbLibrary.newTrackId(); // piste qui n'existe pas sur la cle
        wish.b.playing = true;
        turntable.applyState(java.util.UUID.randomUUID(), wish.copy()); // non-operateur refuse
        if (turntable.state().a.hasTrack()) {
            helper.fail("un non-DJ a modifie la platine");
            return;
        }
        turntable.applyState(dj, wish);
        var s = turntable.state();
        boolean ok = s.radius == fr.killian.djparties.dj.MixState.RADIUS_MAX && s.crossfader == 1f
                && s.a.trackId.equals(ids[0]) && s.a.durationMs == 90_000 && s.a.bpm == 126.0
                && s.a.positionMs == 90_000 && s.a.tempo == fr.killian.djparties.dj.DeckState.TEMPO_MAX
                && !s.b.hasTrack() && !s.b.playing;
        if (!ok) {
            helper.fail("etat mal borne : radius=" + s.radius + " xf=" + s.crossfader + " a=" + s.a.durationMs + "/" + s.a.bpm + "/" + s.a.positionMs
                    + "/" + s.a.tempo + " b=" + s.b.trackId);
            return;
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void turntableAdvancesPlayingTracksAndStopsAtTheEnd(GameTestHelper helper) throws Exception {
        var turntable = placeTurntable(helper, new BlockPos(3, 2, 3));
        String[] ids = new String[1];
        turntable.insert(usbWithTracks(ids));
        java.util.UUID dj = java.util.UUID.randomUUID();
        turntable.claim(dj);
        var wish = new fr.killian.djparties.dj.MixState();
        wish.a.trackId = ids[0];
        wish.a.playing = true;
        wish.a.positionMs = 89_000;
        wish.a.tempo = 1f;
        turntable.applyState(dj, wish);
        helper.runAfterDelay(40, () -> {      // 2 s : la piste (90 s) est finie
            var a = turntable.state().a;
            if (a.playing || a.positionMs != 90_000) {
                helper.fail("la lecture aurait du s'arreter a la fin : playing=" + a.playing + " pos=" + a.positionMs);
            } else {
                helper.succeed();
            }
        });
    }

    @GameTest(template = TEMPLATE)
    public static void ejectingTheUsbClearsTheDecksAndReleasesTheDj(GameTestHelper helper) throws Exception {
        var turntable = placeTurntable(helper, new BlockPos(3, 2, 3));
        String[] ids = new String[1];
        turntable.insert(usbWithTracks(ids));
        java.util.UUID dj = java.util.UUID.randomUUID();
        turntable.claim(dj);
        var wish = new fr.killian.djparties.dj.MixState();
        wish.a.trackId = ids[0];
        wish.a.playing = true;
        turntable.applyState(dj, wish);
        ItemStack usb = turntable.eject();
        if (usb.isEmpty() || turntable.hasUsb() || turntable.state().a.hasTrack() || turntable.state().a.playing || turntable.dj() != null) {
            helper.fail("ejection incomplete");
            return;
        }
        helper.succeed();
    }

    @GameTest(template=TEMPLATE)
    public static void competingDjsMergeDifferentControls(GameTestHelper helper)throws Exception{
        var t=placeTurntable(helper,new BlockPos(3,2,3));String[] ids=new String[2];t.insert(usbWithTracks(ids));
        var a=java.util.UUID.randomUUID();var b=java.util.UUID.randomUUID();var outsider=java.util.UUID.randomUUID();
        if(!t.claim(a)||!t.claim(b))helper.fail("two claims failed");
        var first=t.state().copy();first.a.trackId=ids[0];first.b.trackId=ids[1];t.applyState(a,first);
        helper.runAfterDelay(3,()->{
            var base=t.state().copy();var x=base.copy();var y=base.copy();x.a.low=-.8f;x.master=.6f;y.b.gain=.4f;y.a.high=.5f;
            var px=fr.killian.djparties.dj.MixPatch.between(base,x);var py=fr.killian.djparties.dj.MixPatch.between(base,y);
            if(!t.applyPatch(a,2,px)||!t.applyPatch(b,1,py)||t.applyPatch(outsider,1,py))helper.fail("claim, sequence or per-operator rate limit incorrect");
            var s=t.state();if(s.a.low!=-.8f||s.a.high!=.5f||s.b.gain!=.4f||s.master!=.6f)helper.fail("concurrent gesture overwritten");
            if(t.applyPatch(b,1,py))helper.fail("duplicate command accepted");
            t.release(a);if(t.isOperator(a)||!t.isOperator(b)||t.operatorCount()!=1||t.applyPatch(a,3,px))helper.fail("release closed wrong operators");
            helper.succeed();
        });
    }

    @GameTest(template=TEMPLATE)
    public static void autoDjProServerDrivesRealControlsAndReturnsManual(GameTestHelper helper)throws Exception{
        var t=placeTurntable(helper,new BlockPos(3,2,3));String[] ids=new String[2];t.insert(usbWithTracks(ids));
        var dj=java.util.UUID.randomUUID();if(!t.claim(dj))helper.fail("DJ claim failed");
        t.setAutoPlay(true,8,"",dj,true);
        var s=t.state();if(!s.autoPlay||!s.autoPro||!s.a.playing||s.b.playing||s.queuedTracks!=1)helper.fail("Pro start did not prepare second deck");
        var desired=s.copy();desired.master=.5f;if(t.applyState(dj,desired))helper.fail("manual mutation while Pro owns transport");
        // Accelerate only the fixture clock; the production server ticker operates the transition.
        s.a.positionMs=83_000;
        helper.runAfterDelay(12,()->{
            if(!s.b.playing||s.crossfader<=-1||s.b.low>=0||s.b.filter<=0||s.autoStatus.isBlank())helper.fail("Pro real transport/EQ/filter not applied");
            t.setAutoPlay(false,8,"",dj,true);
            if(s.autoPlay||s.autoPro||s.a.loop||s.b.loop||s.a.fxAmount!=0||s.b.fxAmount!=0)helper.fail("Stop left autonomous controls active");
            var manual=s.copy();manual.master=.54f;if(!t.applyState(dj,manual)||s.master!=.54f)helper.fail("manual control not restored");
            helper.succeed();
        });
    }

    private static void breakWithUsb(GameTestHelper helper,boolean extension,boolean creative,boolean tool){
        BlockPos main=new BlockPos(3,2,3),ext=main.west();var t=placeTurntable(helper,main);
        ItemStack stick=new ItemStack(ModItems.USB_STICK.get());java.util.UUID usb=UsbStickItem.getOrCreateId(stick);t.insert(stick);
        var player=net.minecraftforge.common.util.FakePlayerFactory.get(helper.getLevel(),new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"DJBreak"));
        player.gameMode.changeGameModeForPlayer(creative?net.minecraft.world.level.GameType.CREATIVE:net.minecraft.world.level.GameType.SURVIVAL);
        player.moveTo(Vec3.atCenterOf(helper.absolutePos(main)).add(0,0,2));
        player.setItemInHand(InteractionHand.MAIN_HAND,tool?new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE):ItemStack.EMPTY);
        player.gameMode.destroyBlock(helper.absolutePos(extension?ext:main));
        helper.assertBlockPresent(Blocks.AIR,main);helper.assertBlockPresent(Blocks.AIR,ext);
        var bounds=new net.minecraft.world.phys.AABB(helper.absolutePos(main)).minmax(new net.minecraft.world.phys.AABB(helper.absolutePos(ext))).inflate(1.0);
        var drops=helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,bounds);
        int tables=0,keys=0;for(var item:drops){var stack=item.getItem();if(stack.is(ModItems.TURNTABLE.get()))tables+=stack.getCount();if(stack.is(ModItems.USB_STICK.get())&&UsbStickItem.getId(stack).filter(usb::equals).isPresent())keys+=stack.getCount();}
        int expected=!creative&&tool?1:0;if(tables!=expected||keys!=1){helper.fail("drop: table="+tables+" expected="+expected+" USB="+keys);return;}
        helper.succeed();
    }
    @GameTest(template=TEMPLATE) public static void breakMainWithUsbOnce(GameTestHelper h){breakWithUsb(h,false,false,true);}
    @GameTest(template=TEMPLATE) public static void breakExtensionWithUsbOnce(GameTestHelper h){breakWithUsb(h,true,false,true);}
    @GameTest(template=TEMPLATE) public static void breakExtensionCreativeNoTable(GameTestHelper h){breakWithUsb(h,true,true,true);}
    @GameTest(template=TEMPLATE) public static void breakExtensionWithoutToolNoTable(GameTestHelper h){breakWithUsb(h,true,false,false);}

    // ------------------------------------------------------------------ regie (modeles : blocs sans logique pour l'instant)

    /** Un vrai clic droit avec l'objet : les deux moities de la console, la seconde a droite de l'operateur ; casser l'une retire l'autre. */
    @GameTest(template = TEMPLATE)
    public static void regieConsoleIsTwoBlocksAndBreaksTogether(GameTestHelper helper) {
        Player player = helper.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.REGIE_CONSOLE.get()));
        BlockPos floor = new BlockPos(3, 1, 3);
        BlockPos abs = helper.absolutePos(floor);
        player.moveTo(Vec3.atBottomCenterOf(abs.relative(Direction.NORTH, 2)));
        player.setYRot(0);   // regarde vers le sud : la console est tournee vers lui, face au nord
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        InteractionResult r = player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        BlockPos main = floor.above();
        BlockPos ext = main.west();
        BlockState m = helper.getBlockState(main), e = helper.getBlockState(ext);
        if (!r.consumesAction() || !m.is(ModBlocks.REGIE_CONSOLE.get()) || !e.is(ModBlocks.REGIE_CONSOLE.get())) {
            helper.fail("deux moities attendues : " + r + " / " + m + " / " + e);
            return;
        }
        if (m.getValue(fr.killian.djparties.block.RegieConsoleBlock.PART) != fr.killian.djparties.block.RegieConsoleBlock.Part.MAIN
                || e.getValue(fr.killian.djparties.block.RegieConsoleBlock.PART) != fr.killian.djparties.block.RegieConsoleBlock.Part.EXT
                || m.getValue(HorizontalDirectionalBlock.FACING) != Direction.NORTH) {
            helper.fail("moities ou orientation fausses : " + m + " / " + e);
            return;
        }
        helper.getLevel().setBlock(helper.absolutePos(ext), Blocks.AIR.defaultBlockState(), 3);
        helper.runAfterDelay(2, () -> {
            helper.assertBlockPresent(Blocks.AIR, main);
            helper.succeed();
        });
    }

    /** Chaque bloc de la regie a un objet, une table de butin et une orientation qui suit le joueur. */
    @GameTest(template = TEMPLATE)
    public static void regieMachinesFaceThePlayer(GameTestHelper helper) {
        var blocks = java.util.List.of(ModBlocks.REGIE_RACK, ModBlocks.SMOKE_MACHINE, ModBlocks.SPARK_MACHINE, ModBlocks.WATER_CANNON,
                ModBlocks.FLAME_THROWER, ModBlocks.CONFETTI_CANNON);
        var items = java.util.List.of(ModItems.REGIE_RACK, ModItems.SMOKE_MACHINE, ModItems.SPARK_MACHINE, ModItems.WATER_CANNON,
                ModItems.FLAME_THROWER, ModItems.CONFETTI_CANNON);
        for (int i = 0; i < blocks.size(); i++) {
            Player player = helper.makeMockPlayer();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(items.get(i).get()));
            BlockPos floor = new BlockPos(1 + i, 1, 3);
            BlockPos abs = helper.absolutePos(floor);
            player.moveTo(Vec3.atBottomCenterOf(abs.relative(Direction.NORTH, 2)));
            player.setYRot(0);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
            player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            BlockState st = helper.getBlockState(floor.above());
            if (!st.is(blocks.get(i).get()) || st.getValue(HorizontalDirectionalBlock.FACING) != Direction.NORTH) {
                helper.fail("pose ou orientation fausse pour " + blocks.get(i).getId() + " : " + st);
                return;
            }
            if (helper.getLevel().getServer().getLootData().getLootTable(new net.minecraft.resources.ResourceLocation(DJParties.MOD_ID, "blocks/" + blocks.get(i).getId().getPath()))
                    == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                helper.fail("pas de table de butin pour " + blocks.get(i).getId());
                return;
            }
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ lumieres (Simply Light) : marchent seules, sans regie

    @GameTest(template = TEMPLATE)
    public static void lampsReactToRedstoneWithoutAnyStageEquipment(GameTestHelper helper) {
        var normal = fr.killian.djparties.light.SLBlocks.ILLUMINANTBLOCK.get();       // eteint, s'allume avec la redstone
        var inverted = fr.killian.djparties.light.SLBlocks.ILLUMINANTBLOCK_ON.get();  // allume, s'eteint avec la redstone
        BlockPos a = new BlockPos(1, 2, 1), b = new BlockPos(5, 2, 1);
        helper.setBlock(a, normal);
        helper.setBlock(b, inverted);
        var on = fr.killian.djparties.light.blocks.LampBlock.ON;
        if (helper.getBlockState(a).getValue(on) || !helper.getBlockState(b).getValue(on)) {
            helper.fail("etats de depart faux");
            return;
        }
        helper.setBlock(a.east(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(b.east(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(3, () -> {
            if (!helper.getBlockState(a).getValue(on) || helper.getBlockState(b).getValue(on)) {
                helper.fail("la redstone n'a pas commute les lampes");
                return;
            }
            if (helper.getBlockState(a).getLightEmission(helper.getLevel(), helper.absolutePos(a)) != 15) {
                helper.fail("lampe allumee sans lumiere 15");
                return;
            }
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void everyLampHasAnItemALootTableAndARecipeAccount(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        for (var reg : fr.killian.djparties.light.SLBlocks.TAB_ORDER) {
            String name = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(reg.getBlock()).getPath();
            if (reg.getItem() == null) {
                helper.fail("pas d'objet pour " + name);
                return;
            }
            if (server.getLootData().getLootTable(new net.minecraft.resources.ResourceLocation(DJParties.MOD_ID, "blocks/" + name))
                    == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                helper.fail("pas de table de butin pour " + name);
                return;
            }
        }
        if (fr.killian.djparties.light.SLBlocks.TAB_ORDER.size() != 40) {
            helper.fail("40 lumieres attendues, " + fr.killian.djparties.light.SLBlocks.TAB_ORDER.size());
            return;
        }
        long recipes = server.getRecipeManager().getRecipes().stream().filter(r -> r.getId().getNamespace().equals(DJParties.MOD_ID)).count();
        if (recipes != 97) {
            helper.fail("97 recettes attendues (21 du mod + 76 de lumieres), chargees : " + recipes);
            return;
        }
        helper.succeed();
    }
}
