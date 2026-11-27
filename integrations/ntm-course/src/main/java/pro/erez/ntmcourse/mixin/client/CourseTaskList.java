package pro.erez.ntmcourse.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import earth.terrarium.heracles.api.client.DisplayWidget;
import earth.terrarium.heracles.api.client.theme.QuestScreenTheme;
import earth.terrarium.heracles.api.tasks.QuestTask;
import earth.terrarium.heracles.api.tasks.client.QuestTaskWidgets;
import earth.terrarium.heracles.client.components.lists.HeadingListEntry;
import earth.terrarium.heracles.client.components.lists.ListEntry;
import earth.terrarium.heracles.client.handlers.ClientQuests;
import earth.terrarium.heracles.common.handlers.progress.TaskProgress;
import earth.terrarium.heracles.common.utils.ModUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.Tag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import pro.erez.ntmcourse.client.CourseDependencyRow;
import pro.erez.ntmcourse.client.CourseTaskRow;

@Mixin(targets = "earth.terrarium.heracles.client.components.lists.tasks.TasksList", remap = false)
abstract class CourseTaskList {
    @ModifyExpressionValue(method = "update(Ljava/lang/String;)V", at = @At(value = "FIELD",
        target = "Learth/terrarium/heracles/client/components/lists/tasks/TasksList;DEPENDENCIES:Learth/terrarium/heracles/client/components/lists/ListEntry;"))
    private ListEntry<QuestTask<?, ?, ?>> erez$readableRequirementHeading(ListEntry<QuestTask<?, ?, ?>> original,
                                                                         @Local(ordinal = 0) ClientQuests.QuestEntry owner) {
        if (!(original instanceof HeadingListEntry<?> heading) || heading.title().getStyle().getColor() != null
            || (QuestScreenTheme.getTaskRewardStatusHeading() & 0xFFFFFF) != 0x1E1E1E
            || owner.value().display().groups().keySet().stream().noneMatch(name -> name.startsWith("NTM "))) return original;
        var minecraft = Minecraft.getInstance();
        var texture = heading.textureLeft().withPath(path -> "textures/gui/sprites/" + path + ".png");
        var resource = minecraft.getResourceManager().getResource(texture);
        if (resource.isEmpty()) return original;
        var pack = resource.get().sourcePackId();
        if (!pack.equals("mod/heracles") && !pack.equals("mod_resources")) return original;
        var sprite = minecraft.getGuiSprites().getSprite(heading.textureLeft());
        if (sprite.contents().width() != 64 || sprite.contents().height() != 13
            || sprite.getPixelRGBA(0, 32, 6) != 0xFFFF5555) return original; // ABGR for Heracles' #5555FF.
        var title = heading.title().copy().withStyle(style -> style.withColor(0xFFFFFF));
        return new HeadingListEntry<>(title, heading.textureLeft(), heading.textureRight());
    }

    @Redirect(method = "update(Ljava/lang/String;)V", at = @At(value = "INVOKE",
        target = "Learth/terrarium/heracles/api/tasks/client/QuestTaskWidgets;create(Ljava/lang/String;Learth/terrarium/heracles/api/tasks/QuestTask;Learth/terrarium/heracles/common/handlers/progress/TaskProgress;Learth/terrarium/heracles/common/utils/ModUtils$QuestStatus;)Learth/terrarium/heracles/api/client/DisplayWidget;"))
    private <T extends Tag> DisplayWidget erez$fitTask(String id, QuestTask<?, T, ?> task, TaskProgress<T> progress, ModUtils.QuestStatus status) {
        var quest = ClientQuests.get(id).orElse(null);
        if (progress == null || quest == null || quest.value() == null
            || quest.value().display().groups().keySet().stream().noneMatch(name -> name.startsWith("NTM "))) {
            return QuestTaskWidgets.create(id, task, progress, status);
        }
        return CourseTaskRow.create(id, task, progress, status);
    }

    @ModifyArg(method = "update(Ljava/lang/String;)V", index = 0,
        slice = @Slice(from = @At(value = "NEW", target = "earth/terrarium/heracles/client/components/lists/tasks/entries/DependencyTaskEntry")),
        at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z"))
    private Object erez$fitPrerequisite(Object original, @Local(ordinal = 0) ClientQuests.QuestEntry owner,
                                        @Local(ordinal = 1) ClientQuests.QuestEntry prerequisite) {
        if (owner.value().display().groups().keySet().stream().noneMatch(name -> name.startsWith("NTM "))
            || prerequisite.value().display().groups().keySet().stream().noneMatch(name -> name.startsWith("NTM "))) return original;
        return new CourseDependencyRow(prerequisite);
    }
}
