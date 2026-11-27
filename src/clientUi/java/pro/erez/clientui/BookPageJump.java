package pro.erez.clientui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = ClientUi.ID, value = Dist.CLIENT)
public final class BookPageJump extends Screen {
    public interface Book {
        Rect2i erez$pageNumberBounds();
        int erez$pageCount();
        int erez$currentPage();
        void erez$goToPage(int index);
    }

    public interface Editor {
        void erez$goToDraftPage(int index);
    }

    private final Screen parent;
    private final Book book;
    private EditBox pageNumber;
    private Button go;

    private BookPageJump(Screen parent, Book book) {
        super(Component.translatable("gui.erezcraft_ui.book.jump"));
        this.parent = parent;
        this.book = book;
    }

    @SubscribeEvent
    public static void clickPageNumber(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT || !(event.getScreen() instanceof Book book)) return;
        Rect2i bounds = book.erez$pageNumberBounds();
        if (bounds == null || book.erez$pageCount() < 2 || !bounds.contains((int) event.getMouseX(), (int) event.getMouseY())) return;
        event.setCanceled(true);
        Minecraft.getInstance().setScreen(new BookPageJump(event.getScreen(), book));
    }

    @Override
    protected void init() {
        int x = width / 2;
        int y = height / 2;
        String value = pageNumber == null ? Integer.toString(book.erez$currentPage() + 1) : pageNumber.getValue();
        pageNumber = new EditBox(font, x - 33, y - 13, 66, 18, getTitle());
        pageNumber.setMaxLength(Integer.toString(book.erez$pageCount()).length());
        pageNumber.setFilter(text -> text.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
        pageNumber.setValue(value);
        addRenderableWidget(pageNumber);
        go = addRenderableWidget(Button.builder(Component.translatable("gui.erezcraft_ui.book.go"), button -> jump())
            .bounds(x - 70, y + 25, 67, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
            .bounds(x + 3, y + 25, 67, 20).build());
        go.active = validPage();
        pageNumber.setResponder(ignored -> go.active = validPage());
        setInitialFocus(pageNumber);
        pageNumber.moveCursorToEnd(false);
        pageNumber.setHighlightPos(0);
    }

    private int requestedPage() {
        try {
            return Integer.parseInt(pageNumber.getValue());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private boolean validPage() {
        int page = requestedPage();
        return page >= 1 && page <= book.erez$pageCount();
    }

    private void jump() {
        if (!validPage()) return;
        book.erez$goToPage(requestedPage() - 1);
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && pageNumber.isFocused()) {
            jump();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return parent.isPauseScreen();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        parent.render(graphics, -1, -1, partialTick);
        graphics.fill(0, 0, width, height, 0x66000000);
        int x = width / 2;
        int y = height / 2;
        boolean dark = DarkTheme.active();
        graphics.fill(x - 78, y - 37, x + 78, y + 51, dark ? 0xFF65717D : 0xFF72563D);
        graphics.fill(x - 77, y - 36, x + 77, y + 50, dark ? 0xFF252A30 : 0xFFE6D4AD);
        graphics.drawCenteredString(font, getTitle(), x, y - 29, dark ? DarkTheme.PAGE_TEXT : 0xFF34271B);
        graphics.drawCenteredString(font, Component.translatable("gui.erezcraft_ui.book.range", book.erez$pageCount()),
            x, y + 12, dark ? 0xFFB4BFC9 : 0xFF54422E);
    }
}
