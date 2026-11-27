package pro.erez.ntmcourse.client;

import earth.terrarium.heracles.api.quests.Quest;
import earth.terrarium.heracles.client.handlers.ClientQuests;
import earth.terrarium.heracles.common.network.NetworkHandler;
import earth.terrarium.heracles.common.network.packets.quests.OpenQuestPacket;
import earth.terrarium.hermes.api.links.LinkHandler;
import java.util.Optional;

public enum CourseLinks implements LinkHandler {
    INSTANCE;

    private static final String PREFIX = "erezquest:";

    @Override
    public int priority() {
        return 1;
    }

    @Override
    public boolean canHandle(String link) {
        return link.startsWith(PREFIX);
    }

    public Optional<Quest> destination(String link) {
        if (!canHandle(link)) return Optional.empty();
        return ClientQuests.getQuest(link.substring(PREFIX.length()))
            .filter(quest -> quest.display().groups().keySet().stream().anyMatch(group -> group.startsWith("NTM ")));
    }

    @Override
    public void handle(String link) {
        destination(link).ifPresent(quest -> {
            String group = quest.display().groups().keySet().stream().filter(name -> name.startsWith("NTM ")).findFirst().orElseThrow();
            NetworkHandler.CHANNEL.sendToServer(new OpenQuestPacket(group, link.substring(PREFIX.length())));
        });
    }
}
