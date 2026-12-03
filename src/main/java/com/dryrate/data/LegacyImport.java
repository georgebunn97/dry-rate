package com.dryrate.data;

import com.dryrate.Raid;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Data;

/**
 * Carries streaks over from version 2 of the plugin, which kept one dry streak per raid in a single
 * {@code dryrate.data} config entry shared by every account.
 */
public final class LegacyImport
{
	/**
	 * One raid's entry in the version 2 data.
	 */
	@Data
	public static class LegacyData
	{
		private int currentDryStreak;
		private int totalCompletions;
		private int totalUniques;
		private List<Integer> previousDryStreaks;
	}

	private LegacyImport()
	{
	}

	/**
	 * Adds the old streaks to the current records. Completions tracked since the update are kept: the old streak is
	 * added on top unless a purple has been seen since, in which case only the completion count and longest streak
	 * are carried over.
	 *
	 * @param legacy  version 2 data, keyed by raid name ("COX", "TOB", "TOA")
	 * @param records current records, updated in place; missing raids are added
	 * @return the raids that changed
	 */
	public static Set<Raid> apply(Map<String, LegacyData> legacy, Map<Raid, RaidRecord> records)
	{
		final Set<Raid> changed = EnumSet.noneOf(Raid.class);
		for (Map.Entry<String, LegacyData> entry : legacy.entrySet())
		{
			final Raid raid = raidFor(entry.getKey());
			final LegacyData old = entry.getValue();
			if (raid == null || old == null || (old.getTotalCompletions() <= 0 && old.getCurrentDryStreak() <= 0))
			{
				continue;
			}

			final RaidRecord record = records.computeIfAbsent(raid, r -> new RaidRecord());
			final int streak = Math.max(0, old.getCurrentDryStreak());

			record.setCompletions(record.getCompletions() + Math.max(0, old.getTotalCompletions()));
			if (record.countMine() == 0)
			{
				record.setPersonalStreak(record.getPersonalStreak() + streak);
			}
			if (record.getDrops().isEmpty())
			{
				record.setTeamStreak(record.getTeamStreak() + streak);
			}

			int longestOld = streak;
			if (old.getPreviousDryStreaks() != null)
			{
				for (Integer previous : old.getPreviousDryStreaks())
				{
					if (previous != null)
					{
						longestOld = Math.max(longestOld, previous);
					}
				}
			}
			record.setLongestPersonalStreak(Math.max(Math.max(record.getLongestPersonalStreak(), record.getPersonalStreak()), longestOld));
			record.setLongestTeamStreak(Math.max(record.getLongestTeamStreak(), record.getTeamStreak()));
			record.setImported(true);
			changed.add(raid);
		}
		return changed;
	}

	private static Raid raidFor(String name)
	{
		try
		{
			return Raid.valueOf(name);
		}
		catch (IllegalArgumentException | NullPointerException e)
		{
			return null;
		}
	}
}
