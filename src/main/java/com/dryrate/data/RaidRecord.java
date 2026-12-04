package com.dryrate.data;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * Everything tracked for one raid on one account.
 */
@Data
public class RaidRecord
{
	/**
	 * Version of the saved format. Bump it, and convert older saves when loading, whenever a stored field is renamed,
	 * removed or changes type. Saves made before this field existed are version 1.
	 */
	public static final int FORMAT_VERSION = 1;

	private int formatVersion = FORMAT_VERSION;
	/**
	 * Completion count of the first raid tracked, or null when nothing has been tracked yet.
	 */
	private Integer startKc;
	/**
	 * Epoch millis of the first tracked completion.
	 */
	private long trackingSince;
	/**
	 * Completion count reported by the most recent tracked raid.
	 */
	private Integer lastKc;
	private int completions;
	private int personalStreak;
	private int teamStreak;
	private int longestPersonalStreak;
	private int longestTeamStreak;
	private List<PurpleDrop> drops = new ArrayList<>();
	/**
	 * Whether streaks from version 2 of the plugin were carried into this record.
	 */
	private boolean imported;
	/**
	 * Completion count of the first raid whose points were tracked, or null if points have never been tracked
	 * (raids without points, or records from before points tracking was added).
	 */
	private Integer pointsSinceKc;
	/**
	 * Personal points earned since a purple in your name.
	 */
	private long personalPointsDry;
	private long longestPersonalPointsDry;
	/**
	 * All personal points earned in tracked completions.
	 */
	private long totalPersonalPoints;

	public boolean isTrackingPoints()
	{
		return pointsSinceKc != null;
	}

	public boolean isTracking()
	{
		return startKc != null;
	}

	/**
	 * Whether there are streaks to show, either from tracked completions or carried over from version 2.
	 */
	public boolean hasStreaks()
	{
		return isTracking() || completions > 0;
	}

	public List<PurpleDrop> getDrops()
	{
		if (drops == null)
		{
			drops = new ArrayList<>();
		}
		return drops;
	}

	public long countMine()
	{
		return getDrops().stream().filter(PurpleDrop::isMine).count();
	}

	public long countMine(int itemId)
	{
		return getDrops().stream().filter(d -> d.isMine() && d.getItemId() == itemId).count();
	}

	public long countOthers(int itemId)
	{
		return getDrops().stream().filter(d -> !d.isMine() && d.getItemId() == itemId).count();
	}

	public long countUnknownOthers()
	{
		return getDrops().stream().filter(d -> !d.isMine() && !d.isKnownItem()).count();
	}
}
