package com.dryrate;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;

@ConfigGroup(DryRateConfig.GROUP)
public interface DryRateConfig extends Config
{
	String GROUP = "dryrate";

	@ConfigSection(
		name = "Raids",
		description = "Which raids to track and show in the side panel",
		position = 0
	)
	String raidsSection = "raids";

	@ConfigSection(
		name = "Chat messages",
		description = "Messages added to your chatbox",
		position = 1
	)
	String chatSection = "chat";

	@ConfigItem(
		keyName = "trackCox",
		name = "Chambers of Xeric",
		description = "Track Chambers of Xeric, including Challenge Mode",
		section = raidsSection,
		position = 0
	)
	default boolean trackCox()
	{
		return true;
	}

	@ConfigItem(
		keyName = "trackTob",
		name = "Theatre of Blood",
		description = "Track Theatre of Blood normal and Hard Mode. Entry Mode is never counted as it cannot award purples",
		section = raidsSection,
		position = 1
	)
	default boolean trackTob()
	{
		return true;
	}

	@ConfigItem(
		keyName = "trackToa",
		name = "Tombs of Amascut",
		description = "Track Tombs of Amascut at every raid level",
		section = raidsSection,
		position = 2
	)
	default boolean trackToa()
	{
		return true;
	}

	@ConfigItem(
		keyName = "trackTfa",
		name = "The Fractured Archive",
		description = "Track The Fractured Archive",
		section = raidsSection,
		position = 3
	)
	default boolean trackTfa()
	{
		return true;
	}

	@ConfigItem(
		keyName = "completionMessage",
		name = "Dry streak after each raid",
		description = "Show your personal and team dry streak in chat when you complete a raid",
		section = chatSection,
		position = 0
	)
	default boolean completionMessage()
	{
		return true;
	}

	@ConfigItem(
		keyName = "purpleMessage",
		name = "Purple summary",
		description = "Show how long you were dry in chat when you or your team gets a purple",
		section = chatSection,
		position = 1
	)
	default boolean purpleMessage()
	{
		return true;
	}

	@ConfigItem(
		keyName = "chatCommands",
		name = "!dry commands",
		description = "Type !dry in any chat to show your dry streaks for every raid, or !drycox, !drytob, !drytoa or !drytfa"
			+ " for one raid. Only you see the streaks; other players see the command you typed",
		section = chatSection,
		position = 2
	)
	default boolean chatCommands()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showStartKc",
		name = "Show tracking start KC",
		description = "Show the KC tracking started from in the side panel and in the !dry commands",
		section = chatSection,
		position = 3
	)
	default boolean showStartKc()
	{
		return true;
	}
}
