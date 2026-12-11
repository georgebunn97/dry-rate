package com.dryrate.tracking;

import com.dryrate.Raid;
import com.dryrate.RaidMode;
import com.dryrate.RaidUnique;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import lombok.Value;
import net.runelite.client.util.Text;

/**
 * Parses the raid chat messages the tracker relies on. Has no client dependencies so it can be unit tested.
 */
public final class ChatParser
{
	/**
	 * "Your completed Theatre of Blood: Hard Mode count is: 412."
	 */
	private static final Pattern COMPLETION = Pattern.compile("^Your completed (.+?) count is: ?([\\d,]+)");
	/**
	 * Theatre of Blood and Tombs of Amascut: "Player found something special: Scythe of vitur (uncharged)"
	 */
	private static final Pattern FOUND_SPECIAL = Pattern.compile("^(.+?) found something special: (.+?)[.!]?$");
	/**
	 * The header Chambers of Xeric prints on its own line before one "Player - Item" line per purple.
	 */
	private static final String SPECIAL_LOOT_HEADER = "Special loot:";
	/**
	 * Single line form used by The Fractured Archive (and CoX on some clients): "Special loot: Player - Rondache"
	 */
	private static final Pattern SPECIAL_LOOT_INLINE = Pattern.compile("^Special loot:\\s*(.+?)\\s+[-:]\\s*(?:1\\s*x\\s*)?(.+?)[.!]?$");
	/**
	 * Item-first variant: "Special loot: Zorya's tome (uncharged) (Player)"
	 */
	private static final Pattern SPECIAL_LOOT_ITEM_FIRST = Pattern.compile("^Special loot:\\s*(.+?)\\s*\\(([^()]+)\\)[.!]?$");
	/**
	 * A purple line printed after the {@link #SPECIAL_LOOT_HEADER}: "Player - Twisted bow"
	 */
	private static final Pattern SPECIAL_LOOT_LINE = Pattern.compile("^(.+?) - (.+?)[.!]?$");

	private ChatParser()
	{
	}

	@Value
	public static class Completion
	{
		Raid raid;
		RaidMode mode;
		int kc;
	}

	@Value
	public static class PurpleBroadcast
	{
		String receiver;
		RaidUnique unique;
	}

	static String clean(String message)
	{
		return Text.removeTags(message).replace(' ', ' ').trim();
	}

	@Nullable
	public static Completion parseCompletion(String message)
	{
		final Matcher m = COMPLETION.matcher(clean(message));
		if (!m.find())
		{
			return null;
		}

		final Raid raid = Raid.fromCompletionName(m.group(1));
		if (raid == null)
		{
			return null;
		}

		try
		{
			return new Completion(raid, RaidMode.fromCompletionName(m.group(1)), Integer.parseInt(m.group(2).replace(",", "")));
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	/**
	 * Whether this is the "Special loot:" header that precedes CoX purple lines.
	 */
	public static boolean isSpecialLootHeader(String message)
	{
		return clean(message).equalsIgnoreCase(SPECIAL_LOOT_HEADER);
	}

	/**
	 * @param afterSpecialLootHeader whether a "Special loot:" header was printed in the last couple of ticks. A bare
	 *                               "Player - Item" line is only trusted directly after that header.
	 */
	@Nullable
	public static PurpleBroadcast parsePurple(String message, boolean afterSpecialLootHeader)
	{
		final String cleaned = clean(message);

		Matcher m = FOUND_SPECIAL.matcher(cleaned);
		if (m.find())
		{
			return toBroadcast(m.group(1), m.group(2));
		}

		m = SPECIAL_LOOT_INLINE.matcher(cleaned);
		if (m.find())
		{
			final PurpleBroadcast broadcast = toBroadcast(m.group(1), m.group(2));
			if (broadcast != null)
			{
				return broadcast;
			}
		}

		m = SPECIAL_LOOT_ITEM_FIRST.matcher(cleaned);
		if (m.find())
		{
			final PurpleBroadcast broadcast = toBroadcast(m.group(2), m.group(1));
			if (broadcast != null)
			{
				return broadcast;
			}
		}

		if (afterSpecialLootHeader)
		{
			m = SPECIAL_LOOT_LINE.matcher(cleaned);
			if (m.find())
			{
				return toBroadcast(m.group(1), m.group(2));
			}
		}

		return null;
	}

	@Nullable
	private static PurpleBroadcast toBroadcast(String receiver, String itemName)
	{
		final RaidUnique unique = Raid.findUniqueByName(itemName);
		if (unique == null)
		{
			// Pets, dust, kits and anything else that isn't a purple from a unique table
			return null;
		}

		final String name = receiver.trim();
		if (name.isEmpty() || name.regionMatches(true, 0, SPECIAL_LOOT_HEADER, 0, SPECIAL_LOOT_HEADER.length()))
		{
			return null;
		}
		return new PurpleBroadcast(name, unique);
	}
}
