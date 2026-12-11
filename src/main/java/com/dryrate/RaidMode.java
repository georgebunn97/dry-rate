package com.dryrate;

import java.util.Locale;
import javax.annotation.Nullable;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * A raid's difficulty mode. Each mode has its own completion count in game, so counts are kept per mode.
 * <p>
 * The constant names are saved with users' data: never rename or remove them.
 */
@Getter
@RequiredArgsConstructor
public enum RaidMode
{
	NORMAL(null),
	ENTRY("Entry"),
	HARD("HM"),
	CHALLENGE("CM"),
	EXPERT("Expert");

	/**
	 * Short label shown before a count, e.g. "HM" in "HM KC 26", or null for the normal mode, which has none.
	 */
	@Nullable
	private final String tag;

	/**
	 * The mode named in a "Your completed X count is: N" message, e.g. "Theatre of Blood: Hard Mode".
	 */
	public static RaidMode fromCompletionName(String name)
	{
		final String lower = name.toLowerCase(Locale.ROOT);
		if (lower.contains("hard mode"))
		{
			return HARD;
		}
		if (lower.contains("challenge mode"))
		{
			return CHALLENGE;
		}
		if (lower.contains("expert mode"))
		{
			return EXPERT;
		}
		if (lower.contains("entry mode"))
		{
			return ENTRY;
		}
		return NORMAL;
	}

	/**
	 * e.g. "KC 451" or "HM KC 26". A null mode (counts from before modes were saved) has no tag.
	 */
	public static String kc(@Nullable RaidMode mode, String count)
	{
		return (mode == null || mode.tag == null ? "" : mode.tag + " ") + "KC " + count;
	}
}
