package pro.erez.ntmcourse.client;

import net.minecraft.commands.Commands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import pro.erez.ntmcourse.NtmCourse;

@EventBusSubscriber(modid = NtmCourse.ID, value = Dist.CLIENT)
public final class GuideClient {
    private GuideClient() {}

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ntmguide").executes(context -> {
            Minecraft game = Minecraft.getInstance();
            game.setScreen(new GuideScreen(game.screen));
            return 1;
        }));
    }

    @SubscribeEvent
    public static void fromQuestBook(ScreenEvent.Init.Post event) {
        var screen = event.getScreen();
        String name = screen.getClass().getName();
        if (!name.equals("earth.terrarium.heracles.client.ui.quests.QuestsScreen")
            && !name.equals("earth.terrarium.heracles.client.ui.quest.DescriptionQuestScreen")) return;
        event.addListener(Button.builder(NtmCourse.label("guide.title"), button ->
            Minecraft.getInstance().setScreen(new GuideScreen(screen)))
            .bounds(6, screen.height - 25, 111, 20).build());
    }
}
