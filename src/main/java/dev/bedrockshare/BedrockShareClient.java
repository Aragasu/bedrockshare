package dev.bedrockshare;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point. Everything interesting happens in {@link Poller} (key handling) and
 * {@link ShareSession} (host lifecycle), both driven from the client tick.
 */
public class BedrockShareClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("bedrockshare");

    @Override
    public void onInitializeClient() {
        Runtime.getRuntime().addShutdownHook(new Thread(ShareSession::shutdown, "bedrockshare-stop"));
        LOGGER.info("BedrockShare ready - press F9 in a singleplayer world to share it with Bedrock friends");
    }
}
