package pro.erez.clientui.mixin;
import net.minecraft.client.resources.language.I18n;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/** Localizes upstream UI constants without changing player-authored quest text. */
@Pseudo
@Mixin(targets={
 "earth.terrarium.heracles.client.ui.quests.AbstractQuestsScreen",
 "earth.terrarium.heracles.client.ui.quests.EditActionHandler",
 "earth.terrarium.heracles.client.ui.quests.QuestDetailsInitializer",
 "earth.terrarium.heracles.client.components.lists.AbstractEditListEntry",
 "earth.terrarium.heracles.client.components.quests.QuestWidget",
 "earth.terrarium.heracles.client.components.widgets.item.ItemScreen",
 "earth.terrarium.heracles.client.components.widgets.item.ItemButton",
 "earth.terrarium.heracles.client.components.lists.rewards.RewardsList",
 "earth.terrarium.heracles.client.ui.modals.GroupSettingsModal",
 "earth.terrarium.heracles.client.ui.modals.EditRewardsMapModal",
 "earth.terrarium.heracles.client.ui.modals.CreateObjectModal",
 "earth.terrarium.heracles.client.ui.modals.CreateQuestModal",
 "earth.terrarium.heracles.client.ui.modals.DeleteConfirmModal",
 "earth.terrarium.heracles.client.ui.modals.CreateGroupModal",
 "earth.terrarium.heracles.client.ui.quest.editng.EditRewardsQuestScreen",
 "earth.terrarium.heracles.client.ui.quest.editng.EditTasksQuestScreen",
 "earth.terrarium.heracles.client.components.quest.editor.overlays.LinkModal",
 "earth.terrarium.heracles.client.components.quest.editor.overlays.ObjectModal"
},remap=false)
public abstract class HeraclesUiTextMixin {
 @ModifyConstant(method={"*","<init>","<clinit>"},constant={
  @Constant(stringValue="Groups"),@Constant(stringValue="Edit"),@Constant(stringValue="Delete"),
  @Constant(stringValue="Are you sure you want to delete this?"),@Constant(stringValue="Copy ID"),
  @Constant(stringValue="Reset Progress"),@Constant(stringValue="Are you sure you want to delete this quest?"),
  @Constant(stringValue="Show all items"),@Constant(stringValue="Show inventory"),@Constant(stringValue="Search..."),
  @Constant(stringValue="Group Settings"),@Constant(stringValue="Group Name:"),@Constant(stringValue="Icon:"),
  @Constant(stringValue="Background URL:"),@Constant(stringValue="Background Opacity %:"),
  @Constant(stringValue="Delete Group"),@Constant(stringValue="Save"),@Constant(stringValue="Dependents"),
  @Constant(stringValue="Add Reward"),@Constant(stringValue="New Quest"),@Constant(stringValue="Nothing"),
  @Constant(stringValue="Create"),@Constant(stringValue="Display Link"),@Constant(stringValue="Add Task"),
  @Constant(stringValue="Reward Display"),@Constant(stringValue="Task Display")
 },require=0)
 private static String erezcraft$localizeConstant(String text) {
  String id=switch(text){
   case "Groups"->"groups";case "Edit"->"edit";case "Delete"->"delete";case "Are you sure you want to delete this?"->"confirm_delete";
   case "Copy ID"->"copy_id";case "Reset Progress"->"reset_progress";case "Are you sure you want to delete this quest?"->"confirm_delete_quest";
   case "Show all items"->"show_all";case "Show inventory"->"show_inventory";case "Search..."->"search";case "Group Settings"->"group_settings";
   case "Group Name:"->"group_name";case "Icon:"->"icon";case "Background URL:"->"background_url";case "Background Opacity %:"->"background_opacity";
   case "Delete Group"->"delete_group";case "Save"->"save";case "Dependents"->"dependents";case "Add Reward"->"add_reward";
   case "New Quest"->"new_quest";case "Nothing"->"nothing";case "Create"->"create";case "Display Link"->"display_link";
   case "Add Task"->"add_task";case "Reward Display"->"reward_display";case "Task Display"->"task_display";
   default->throw new IllegalArgumentException(text);
  };
  return I18n.get("gui.erezcraft_ui.heracles."+id);
 }
}
