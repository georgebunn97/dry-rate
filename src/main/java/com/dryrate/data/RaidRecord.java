package com.dryrate.data;

import com.dryrate.Format;
import com.dryrate.RaidMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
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
	 * Completion count of the first raid tracked in any mode, or null when nothing has been tracked yet. Before
	 * {@link #modeKcs} existed this was all there was, so it may be a count from any of the raid's modes.
	 */
	private Integer startKc;
	/**
	 * Epoch millis of the first tracked completion.
	 */
	private long trackingSince;
	/**
	 * Completion count reported by the most recent tracked raid, in any mode.
	 */
	private Integer lastKc;
	/**
	 * Start and last completion count of each mode, keyed by {@link RaidMode} name, as each mode has its own count.
	 * Empty for saves from before modes were tracked.
	 */
	private Map<String, ModeKc> modeKcs = new LinkedHashMap<>();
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
	 * Mode of {@link #pointsSinceKc}, or null when it isn't known (records from before modes were tracked).
	 */
	private RaidMode pointsSinceMode;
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

	public Map<String, ModeKc> getModeKcs()
	{
		if (modeKcs == null)
		{
			modeKcs = new LinkedHashMap<>();
		}
		return modeKcs;
	}

	/**
	 * The counts seen in a mode, or null if it hasn't been tracked.
	 */
	@Nullable
	public ModeKc modeKc(RaidMode mode)
	{
		return getModeKcs().get(mode.name());
	}

	/**
	 * Records a completion count in a mode.
	 */
	public void recordModeKc(RaidMode mode, int kc)
	{
		final ModeKc counts = getModeKcs().computeIfAbsent(mode.name(), m -> new ModeKc(kc, kc));
		counts.setLastKc(kc);
	}

	/**
	 * The one mode tracked so far, or null if none or several have been.
	 */
	@Nullable
	public RaidMode onlyMode()
	{
		final List<RaidMode> modes = trackedModes();
		return modes.size() == 1 ? modes.get(0) : null;
	}

	/**
	 * The modes tracked so far, normal mode first.
	 */
	public List<RaidMode> trackedModes()
	{
		final List<RaidMode> modes = new ArrayList<>();
		for (RaidMode mode : RaidMode.values())
		{
			if (modeKc(mode) != null && modeKc(mode).getStartKc() != null)
			{
				modes.add(mode);
			}
		}
		return modes;
	}

	/**
	 * Where tracking started in each mode, e.g. ["KC 451", "HM 26"]; or the single count saved before modes were
	 * tracked; or empty when no count has been seen.
	 */
	public List<String> startKcLabels()
	{
		final List<String> labels = new ArrayList<>();
		for (RaidMode mode : trackedModes())
		{
			final String count = Format.number(modeKc(mode).getStartKc());
			labels.add(labels.isEmpty() ? RaidMode.kc(mode, count) : (mode.getTag() == null ? "KC" : mode.getTag()) + " " + count);
		}
		if (labels.isEmpty() && startKc != null)
		{
			labels.add(RaidMode.kc(null, Format.number(startKc)));
		}
		return labels;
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
