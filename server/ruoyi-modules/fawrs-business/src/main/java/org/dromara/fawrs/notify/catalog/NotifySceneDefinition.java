package org.dromara.fawrs.notify.catalog;

import java.util.List;

public record NotifySceneDefinition(
    String scene,
    String name,
    String description,
    String ownerScope,
    String recipientStrategy,
    String dataScope,
    List<String> defaultChannels,
    List<String> allowedChannels,
    String frequency,
    int phase,
    boolean paidChannel,
    boolean configurable
) {

    public NotifySceneDefinition {
        defaultChannels = List.copyOf(defaultChannels);
        allowedChannels = List.copyOf(allowedChannels);
    }

    public List<String> receiverChannels() {
        return allowedChannels.stream()
            .filter(channel -> !"WECOM_BOT".equals(channel))
            .toList();
    }
}
