package com.dryrate;

import com.dryrate.data.ModeKc;
import com.dryrate.data.RaidRecord;
import com.google.common.collect.ImmutableMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;

/**
 * The !dry chat commands: which command means which raid, and the text that replaces the command in chat.
 */
final class ChatCommands
{
	static final String DRY = "!dry";

	/**
	 * Per-raid commands, e.g. !drytob. "!dry tob" is accepted too.
	 */
	static final Map<String, Raid> RAID_COMMANDS = ImmutableMap.of(
		"!drycox", Raid.COX,
		"!drytob", Raid.TOB,
		"!drytoa", Raid.TOA,
		"!drytfa", Raid.TFA);

	private ChatCommands()
	{
	}

	/**
	 * The raid a command asks about, or null for every raid.
	 *
	 * @param command the command word, e.g. "!drytob"
	 * @param message the whole message, e.g. "!dry tob"
	 */
	@Nullable
	static Raid raidFor(String command, String message)
	{
		final Raid raid = RAID_COMMANDS.get(command.toLowerCase(Locale.ROOT));
		if (raid != null)
		{
			return raid;
		}

		final String[] words = message.trim().split("\\s+", 3);
		return words.length >= 2 ? RAID_COMMANDS.get(DRY + words[1].toLowerCase(Locale.ROOT)) : null;
	}

	/**
	 * e.g. "ToB dry streak - personal: 40, team: 5 (tracking since KC 412, HM 26)"
	 *
	 * @param showStartKc whether to say which KC tracking started from
	 */
	static String single(Raid raid, RaidRecord record, boolean showStartKc)
	{
		final ChatMessageBuilder builder = new ChatMessageBuilder()
			.append(ChatColorType.HIGHLIGHT)
			.append(raid.getShortName())
			.append(ChatColorType.NORMAL)
			.append(" dry streak - ");

		if (!record.hasStreaks())
		{
			return builder.append("no completions tracked yet").build();
		}

		builder.append("personal: ")
			.append(ChatColorType.HIGHLIGHT)
			.append(String.valueOf(record.getPersonalStreak()))
			.append(ChatColorType.NORMAL)
			.append(", team: ")
			.append(ChatColorType.HIGHLIGHT)
			.append(String.valueOf(record.getTeamStreak()))
			.append(ChatColorType.NORMAL);
		if (record.isTrackingPoints())
		{
			builder.append(", personal points: ")
				.append(ChatColorType.HIGHLIGHT)
				.append(Format.number(record.getPersonalPointsDry()))
				.append(ChatColorType.NORMAL);
		}
		final List<String> starts = record.startKcLabels();
		if (showStartKc && !starts.isEmpty())
		{
			builder.append(" (tracking since " + String.join(", ", starts));
			if (record.isTrackingPoints() && !pointsStartedWithTracking(record))
			{
				builder.append(", points since "
					+ RaidMode.kc(record.getPointsSinceMode(), Format.number(record.getPointsSinceKc())));
			}
			builder.append(")");
		}
		return builder.build();
	}

	/**
	 * Whether points have been tracked from the same raid as everything else, so their start needn't be repeated.
	 */
	private static boolean pointsStartedWithTracking(RaidRecord record)
	{
		final RaidMode mode = record.getPointsSinceMode();
		if (mode == null)
		{
			return record.getPointsSinceKc().equals(record.getStartKc());
		}
		final ModeKc counts = record.modeKc(mode);
		return counts != null && record.getPointsSinceKc().equals(counts.getStartKc());
	}

	/**
	 * e.g. "Dry streaks (personal/team) - CoX: 12/3 | ToB: 40/5 | ToA: none yet | TFA: 7/7"
	 */
	static String all(Map<Raid, RaidRecord> records)
	{
		final ChatMessageBuilder builder = new ChatMessageBuilder()
			.append(ChatColorType.NORMAL);

		if (records.isEmpty())
		{
			return builder.append("Dry streaks - no raids are being tracked").build();
		}

		builder.append("Dry streaks (personal/team) - ");
		boolean first = true;
		for (Map.Entry<Raid, RaidRecord> entry : records.entrySet())
		{
			if (!first)
			{
				builder.append(ChatColorType.NORMAL).append(" | ");
			}
			first = false;

			final RaidRecord record = entry.getValue();
			builder.append(ChatColorType.NORMAL)
				.append(entry.getKey().getShortName() + ": ")
				.append(ChatColorType.HIGHLIGHT)
				.append(record.hasStreaks()
					? record.getPersonalStreak() + "/" + record.getTeamStreak()
					: "none yet");
		}
		return builder.build();
	}
}
