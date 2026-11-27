package pro.erez.ntmcourse.client;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import pro.erez.ntmcourse.NtmCourse;

@JeiPlugin
public final class GuideJei implements IModPlugin {
    private static IJeiRuntime runtime;

    @Override
    public ResourceLocation getPluginUid() {
        return NtmCourse.id("recipes");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime value) {
        runtime = value;
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
    }

    static boolean available() {
        return runtime != null;
    }

    static void show(ItemStack stack) {
        if (runtime != null && !stack.isEmpty()) {
            runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack));
        }
    }
}
