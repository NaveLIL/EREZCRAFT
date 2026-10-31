package pro.erez.interstice.client;

import com.google.gson.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import pro.erez.interstice.ship.*;

/** Disposable full-pack acceptance. Real menu packets, moving-frame reach, cold identities. */
final class SkatUsabilityNative {
    private static ServerLevel world;private static ServerSubLevel ship;private static BlockPos origin;
    private static int step,ticks,index;private static CompletableFuture<?> pending;private static boolean cold;
    private static final JsonObject REPORT=new JsonObject();private static final Map<Integer,UUID> IDS=new HashMap<>();
    static JsonObject report(){var r=REPORT.deepCopy();r.addProperty("step",step);r.addProperty("ticks",ticks);return r;}
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
    private static ServerPlayer player(){return world.getServer().getPlayerList().getPlayers().getFirst();}
    private static void submit(Runnable action){pending=world.getServer().submit(action);}
    private static Vector3d at(double x,double y,double z){return ship.logicalPose().transformPosition(new Vector3d(origin.getX()+x,origin.getY()+y,origin.getZ()+z),new Vector3d());}
    private static void place(double x,double y,double z){var p=at(x,y,z);player().teleportTo(world,p.x,p.y,p.z,Set.of(),180,20);player().setDeltaMovement(Vec3.ZERO);}
    private static void shot(String name){var mc=Minecraft.getInstance();Screenshot.grab(mc.gameDirectory,"skat-sk05-"+name+".png",mc.getMainRenderTarget(),m->{});}
    private static void aim(double x,double y,double z){var mc=Minecraft.getInstance();var p=at(x,y,z).sub(mc.player.getX(),mc.player.getEyeY(),mc.player.getZ());var rotation=dev.ryanhcode.sable.api.entity.EntitySubLevelUtil.getCustomEntityOrientation(mc.player,1);if(rotation!=null)rotation.transformInverse(p);mc.player.setYRot((float)Math.toDegrees(Math.atan2(-p.x,p.z)));mc.player.setXRot((float)-Math.toDegrees(Math.atan2(p.y,Math.hypot(p.x,p.z))));}
    private static void click(double x,double y,double z){var mc=Minecraft.getInstance();var pos=origin.offset(BlockPos.containing(x,y,z));mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(new Vec3(origin.getX()+x,origin.getY()+y,origin.getZ()+z),Direction.UP,pos,false));}
    static void begin(ServerLevel w,ServerSubLevel body,BlockPos o,boolean reload){world=w;ship=body;origin=o;cold=reload;
        player().stopRiding();player().setGameMode(GameType.CREATIVE);player().getInventory().clearContent();player().removeEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);player().getAbilities().flying=false;player().onUpdateAbilities();
        for(var c:SkatData.CARGO)IDS.put(c.index(),((SkatCargoEntity)world.getBlockEntity(origin.offset(c.anchor()))).inventoryId());
        for(var c:SkatData.CELLS)if(!c.opening().isEmpty()){var pos=origin.offset(c.pos());var state=world.getBlockState(pos);if(state.hasProperty(SkatOpeningBlock.OPEN))world.setBlock(pos,state.setValue(SkatOpeningBlock.OPEN,false),3);}
        if(!cold){
            // Reproduce the published layout, then exercise the bounded legacy refit.
            for(int id:SkatUsabilityData.REFIT)world.setBlock(origin.offset(SkatData.cell(id).pos()),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),3);
            var foreign=origin.offset(SkatData.cell(SkatUsabilityData.REFIT.getLast()).pos());world.setBlock(foreign,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(),3);
            require(SkatRefit.apply((SkatHelmEntity)world.getBlockEntity(origin.offset(0,4,-6))),"Legacy refit did not settle");require(world.getBlockState(foreign).is(net.minecraft.world.level.block.Blocks.STONE),"Refit replaced player block");
            world.setBlock(foreign,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),3);require(SkatRefit.apply((SkatHelmEntity)world.getBlockEntity(origin.offset(0,4,-6))),"Vacant refit failed");REPORT.addProperty("legacy_refit_preserves_foreign_block",true);
        }
        for(var c:SkatData.CARGO)require(IDS.get(c.index()).equals(((SkatCargoEntity)world.getBlockEntity(origin.offset(c.anchor()))).inventoryId()),"Refit changed cargo identity");
        REPORT.addProperty("original_26_inventory_ids_preserved",true);REPORT.addProperty("cold_reload",cold);place(.5,1.68,-2.7);if(cold)step=27;
    }
    static boolean tick(){var mc=Minecraft.getInstance();if(pending!=null&&!pending.isDone())return false;if(pending!=null){pending.join();pending=null;}ticks++;
        if(step==27){aim(.5,3.25,-7);mc.options.keyUp.setDown(ticks<75);if(ticks<85)return false;submit(()->{var p=ship.logicalPose().transformPositionInverse(new Vector3d(player().getX(),player().getY(),player().getZ()),new Vector3d()).sub(origin.getX(),origin.getY(),origin.getZ());require(p.z< -5.4&&p.y>1.45&&p.y<1.9&&p.x>-.1&&p.x<1.1,"Workshop walk obstructed or fell through floor: "+p);REPORT.addProperty("real_workshop_aisle_walk",true);place(.5,1.68,-2.7);});step=0;ticks=0;}
        else if(step==0){aim(.5,2.4,-5);if(ticks==35)shot("workshop");if(ticks<50)return false;submit(()->place(.5,1.68,-4));step=1;ticks=0;}
        else if(step==1){if(ticks<20)return false;aim(-.5,2.5,-3.5);click(-.5,2.51,-3.5);step=2;ticks=0;}
        else if(step==2){if(ticks<20)return false;require(mc.screen instanceof SkatWorkshopScreens.Crafting,"Workbench screen missing");require(mc.player.containerMenu instanceof CraftingMenu,"Workbench menu missing");shot("workbench");submit(()->{var m=player().containerMenu;m.getSlot(1).set(new ItemStack(Items.OAK_PLANKS));m.getSlot(4).set(new ItemStack(Items.OAK_PLANKS));m.slotsChanged(m.getSlot(1).container);});step=3;ticks=0;}
        else if(step==3){if(ticks<20)return false;require(mc.player.containerMenu.getSlot(0).getItem().is(Items.STICK),"Craft recipe did not sync");mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,0,0,ClickType.QUICK_MOVE,mc.player);step=4;ticks=0;}
        else if(step==4){if(ticks<20)return false;submit(()->require(player().getInventory().countItem(Items.STICK)==4,"Actual crafting output packet lost result"));mc.player.closeContainer();REPORT.addProperty("vanilla_crafting_packet_result",true);step=5;ticks=0;}
        else if(step==5){if(ticks<15)return false;aim(1.5,2.6,-3.5);click(1.5,2.53,-3.5);step=6;ticks=0;}
        else if(step==6){if(ticks<20)return false;require(mc.screen instanceof SkatWorkshopScreens.Stone,"Stonecutter screen missing");submit(()->player().containerMenu.getSlot(0).set(new ItemStack(Items.STONE,1)));step=7;ticks=0;}
        else if(step==7){if(ticks<20)return false;var m=(StonecutterMenu)mc.player.containerMenu;require(!m.getRecipes().isEmpty(),"Stonecutter recipes missing");mc.gameMode.handleInventoryButtonClick(m.containerId,0);step=8;ticks=0;}
        else if(step==8){if(ticks<20)return false;require(!mc.player.containerMenu.getSlot(1).getItem().isEmpty(),"Stonecutting result did not sync");shot("stonecutter");mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,1,0,ClickType.QUICK_MOVE,mc.player);step=9;ticks=0;}
        else if(step==9){if(ticks<20)return false;submit(()->require(player().containerMenu.getSlot(0).getItem().isEmpty(),"Stonecutting did not consume input"));mc.player.closeContainer();REPORT.addProperty("vanilla_stonecutting_packet_result",true);submit(()->place(.5,1.68,-5.5));step=10;ticks=0;}
        else if(step==10){if(ticks<20)return false;aim(-.5,2.75,-5.5);click(-.5,2.9,-5.5);step=11;ticks=0;}
        else if(step==11){if(ticks<20)return false;require(mc.screen instanceof SkatWorkshopScreens.Grind,"Grindstone screen missing");submit(()->{for(int i=0;i<2;i++){var stack=new ItemStack(Items.IRON_SWORD);stack.setDamageValue(200);player().containerMenu.getSlot(i).set(stack);}});step=12;ticks=0;}
        else if(step==12){if(ticks<20)return false;var stack=mc.player.containerMenu.getSlot(2).getItem();require(stack.is(Items.IRON_SWORD)&&stack.getDamageValue()<200,"Repair result missing");shot("grindstone");mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,2,0,ClickType.QUICK_MOVE,mc.player);step=13;ticks=0;}
        else if(step==13){if(ticks<20)return false;submit(()->{require(player().getInventory().countItem(Items.IRON_SWORD)==1,"Repair output not received");player().getInventory().setItem(8,new ItemStack(Items.COAL,12));place(2.75,4.1,-.7);});mc.player.closeContainer();REPORT.addProperty("vanilla_repair_packet_result",true);step=14;ticks=0;}
        else if(step==14){mc.player.getInventory().selected=8;aim(2.78,4.88,-2.07);if(ticks<30)return false;if(cold){require(mc.hitResult instanceof BlockHitResult,"No physical fuel-panel ray");var h=(BlockHitResult)mc.hitResult;var t=SkatInteractions.target(mc.level,mc.level.getBlockState(h.getBlockPos()),h.getBlockPos(),h);REPORT.addProperty("fuel_actual_crosshair",String.valueOf(t));REPORT.addProperty("fuel_actual_hit",h.getBlockPos()+" / "+h.getLocation());require(t!=null&&t.kind().equals("fuel"),"Physical fuel-panel hover did not resolve");REPORT.addProperty("fuel_actual_hover_target",true);}shot("fuel-location");click(2.78,4.88,-2.07);step=15;ticks=0;}
        else if(step==15){if(ticks<20)return false;require(mc.screen instanceof SkatCargoScreen&&mc.player.containerMenu.getSlot(0).getItem().is(Items.DIAMOND)&&mc.player.containerMenu.getSlot(0).getItem().getCount()==1,"Fuel intake did not open the original shared bunker");require(mc.player.containerMenu.getSlot(89).getItem().is(Items.COAL)&&mc.player.containerMenu.getSlot(89).getItem().getCount()==12,"Intake click unexpectedly burned held coal");shot("fuel-bunker");mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,89,0,ClickType.QUICK_MOVE,mc.player);step=26;ticks=0;}
        else if(step==26){if(ticks<20)return false;submit(()->{var bunker=(SkatCargoEntity)world.getBlockEntity(origin.offset(SkatData.CARGO.getFirst().anchor()));require(bunker.getItem(1).is(Items.COAL)&&bunker.getItem(1).getCount()==12&&player().getInventory().countItem(Items.COAL)==0,"Coal quick-move did not reach shared bunker");bunker.removeItem(1,12);place(.5,4.1,7);});mc.player.closeContainer();mc.player.getInventory().selected=7;REPORT.addProperty("visible_intake_opens_original_bunker",true);REPORT.addProperty("coal_real_menu_transfer_12",true);step=16;ticks=0;}
        else if(step==16){if(ticks<20)return false;aim(2.3,4.42,8.02);click(2.3,4.42,8.02);step=17;ticks=0;}
        else if(step==17){if(ticks<20)return false;require(mc.screen instanceof SkatCargoScreen&&mc.player.containerMenu.getSlot(0).getItem().getCount()==25,"Visible deck crate front did not open index24");mc.player.closeContainer();REPORT.addProperty("deck_crate_front_face_works",true);index=0;step=18;ticks=0;}
        else if(step==18){if(ticks==1){int n=index;submit(()->place(.5,4.25,n<2?-.4:2.65));}if(ticks<20)return false;double x=index%2==0?-1.2:2.2,z=index<2?-.4:2.65;aim(x,4.24,z);click(x,4.22,z);step=19;ticks=0;}
        else if(step==19){if(ticks<20)return false;require(mc.screen instanceof SkatCargoPanelScreen,"Loading hatch panel missing "+index);if(index==0)shot("cargo-loading");var buttons=mc.screen.children().stream().filter(b->b instanceof net.minecraft.client.gui.components.Button).map(b->(net.minecraft.client.gui.components.Button)b).toList();require(buttons.size()==6,"Loading hatch crate count");buttons.get(5).onPress();step=20;ticks=0;}
        else if(step==20){if(ticks<20)return false;require(mc.screen instanceof SkatCargoScreen&&mc.player.containerMenu.getSlot(0).getItem().getCount()==SkatUsabilityData.cargoIndex(index,5)+1,"Loading hatch selected the wrong inventory "+index);mc.player.closeContainer();REPORT.addProperty("loading_port_"+index,true);if(++index<4){step=18;}else{submit(()->place(1.8,4.1,-.8));step=21;}ticks=0;}
        else if(step==21){if(ticks<20)return false;click(1.8,5.1,-2.12);step=22;ticks=0;}
        else if(step==22){if(ticks<20)return false;submit(()->{require(SkatOpeningBlock.isOpen(world,origin,"doors"),"Visible cabin control failed");place(-.79,4.25,10.4);});REPORT.addProperty("cabin_control_works",true);step=23;ticks=0;}
        else if(step==23){if(ticks<20)return false;click(-.79,4.15,9.67);step=24;ticks=0;}
        else if(step==24){if(ticks<20)return false;submit(()->{require(SkatOpeningBlock.isOpen(world,origin,"hatch"),"Visible hold control failed");place(.5,1.68,-2.8);});REPORT.addProperty("hold_control_works",true);step=25;ticks=0;}
        else if(step==25){aim(.5,2.6,-6);if(ticks<40)return false;mc.options.hideGui=true;shot("workshop-final");mc.options.hideGui=false;REPORT.addProperty("passed",true);return true;}
        return false;
    }
}
