package com.dryrate.tracking;

import com.dryrate.Raid;
import com.dryrate.RaidMode;
import com.dryrate.UniqueItem;
import com.dryrate.data.PurpleDrop;
import com.dryrate.data.RaidRecord;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import lombok.RequiredArgsConstructor;

/**
 * Turns raid completions and purple sightings into dry streaks.
 * <p>
 * Each completion (from the "Your completed ... count is" message) opens a short window. Purples seen within that
 * window, whether from a chat broadcast, the local reward chest or the TFA unique chest appearing, belong to that
 * raid. Purples seen before the completion message are held briefly and applied once it arrives, so the order in
 * which the game prints messages does not matter.
 * <p>
 * No raid can be completed in less than {@link #WINDOW}, so a sighting can never be attributed to the wrong raid.
 */
public class RaidTracker
{
	static final Duration WINDOW = Duration.ofMinutes(8);

	private final Clock clock;
	private final Consumer<Raid> onChange;
	private final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
	private final Map<Raid, Window> windows = new EnumMap<>(Raid.class);
	private final List<Signal> pending = new ArrayList<>();

	public RaidTracker(Clock clock, Consumer<Raid> onChange)
	{
		this.clock = clock;
		this.onChange = onChange;
	}

	/**
	 * What happened to a purple sighting.
	 */
	public enum Result
	{
		/**
		 * Counted against a completed raid.
		 */
		APPLIED,
		/**
		 * Already counted from another source.
		 */
		DUPLICATE,
		/**
		 * Held until the raid's completion message arrives.
		 */
		PENDING,
		/**
		 * Not attributable to a recent raid.
		 */
		IGNORED
	}

	@RequiredArgsConstructor
	private static final class Window
	{
		final Instant openedAt;
		@Nullable
		final Integer kc;
		@Nullable
		final RaidMode mode;
		@Nullable
		final Integer personalPoints;
		final List<PurpleDrop> drops = new ArrayList<>();
		boolean teamPurple;
		boolean personalPurple;
		int teamDryBefore;
	}

	@RequiredArgsConstructor
	private static final class Signal
	{
		final Instant at;
		final Raid raid;
		@Nullable
		final UniqueItem item;
		@Nullable
		final String receiver;
		final boolean mine;
	}

	// ------------------------------------------------------------------ state

	public RaidRecord getRecord(Raid raid)
	{
		return records.computeIfAbsent(raid, r -> new RaidRecord());
	}

	/**
	 * Replaces all records, e.g. after switching account. Clears any in-flight raid state.
	 */
	public void load(Map<Raid, RaidRecord> loaded)
	{
		records.clear();
		records.putAll(loaded);
		windows.clear();
		pending.clear();
	}

	public void reset(Raid raid)
	{
		records.put(raid, new RaidRecord());
		windows.remove(raid);
		pending.removeIf(s -> s.raid == raid);
		onChange.accept(raid);
	}

	// ------------------------------------------------------------------ events

	public void onCompletion(Raid raid, int kc)
	{
		onCompletion(raid, kc, RaidMode.NORMAL, null);
	}

	public void onCompletion(Raid raid, @Nullable Integer kc, @Nullable Integer personalPoints)
	{
		onCompletion(raid, kc, kc == null ? null : RaidMode.NORMAL, personalPoints);
	}

	/**
	 * @param kc             the raid's completion count, or null if the game didn't say; the next count after the
	 *                       last known one in the same mode is used instead
	 * @param mode           the mode the count belongs to, or null if unknown; when only one mode has been tracked,
	 *                       that one is assumed
	 * @param personalPoints the local player's points from this raid, or null for raids without points
	 */
	public void onCompletion(Raid raid, @Nullable Integer kc, @Nullable RaidMode mode, @Nullable Integer personalPoints)
	{
		final Instant now = clock.instant();
		final RaidRecord record = getRecord(raid);
		if (mode == null)
		{
			mode = record.onlyMode();
		}
		if (kc == null)
		{
			kc = nextKc(record, mode);
		}

		if (personalPoints != null)
		{
			final long points = Math.max(0, personalPoints);
			if (!record.isTrackingPoints())
			{
				record.setPointsSinceKc(kc);
				record.setPointsSinceMode(kc == null ? null : mode);
			}
			record.setPersonalPointsDry(record.getPersonalPointsDry() + points);
			record.setTotalPersonalPoints(record.getTotalPersonalPoints() + points);
			record.setLongestPersonalPointsDry(Math.max(record.getLongestPersonalPointsDry(), record.getPersonalPointsDry()));
		}

		// The counts saved before modes were tracked are kept up to date too, so nothing reading them changes
		if (!record.isTracking() && kc != null)
		{
			record.setStartKc(kc);
		}
		if (record.getTrackingSince() == 0)
		{
			record.setTrackingSince(now.toEpochMilli());
		}
		if (kc != null)
		{
			record.setLastKc(kc);
			if (mode != null)
			{
				record.recordModeKc(mode, kc);
			}
		}
		record.setCompletions(record.getCompletions() + 1);
		record.setPersonalStreak(record.getPersonalStreak() + 1);
		record.setTeamStreak(record.getTeamStreak() + 1);
		record.setLongestPersonalStreak(Math.max(record.getLongestPersonalStreak(), record.getPersonalStreak()));
		record.setLongestTeamStreak(Math.max(record.getLongestTeamStreak(), record.getTeamStreak()));

		windows.put(raid, new Window(now, kc, kc == null ? null : mode, personalPoints));

		pending.removeIf(s -> isExpired(s.at, now));
		final Iterator<Signal> it = pending.iterator();
		while (it.hasNext())
		{
			final Signal signal = it.next();
			if (signal.raid == raid)
			{
				it.remove();
				apply(signal);
			}
		}

		onChange.accept(raid);
	}

	/**
	 * A purple identified by item, from a chat broadcast or the local player's reward chest.
	 *
	 * @param receiver who it went to, if known
	 * @param mine     whether it went to the local player
	 */
	public Result onPurple(Raid raid, UniqueItem item, @Nullable String receiver, boolean mine)
	{
		return handle(new Signal(clock.instant(), raid, item, receiver, mine), true);
	}

	/**
	 * The local player's reward chest contained a purple. Never held as pending, because the chest can be opened
	 * long after the raid ends.
	 */
	public Result onPersonalChestPurple(Raid raid, UniqueItem item, @Nullable String localName)
	{
		return handle(new Signal(clock.instant(), raid, item, localName, true), false);
	}

	/**
	 * The team received a purple, but we don't know who or what yet (e.g. the TFA unique chest appeared).
	 */
	public Result onTeamPurpleSeen(Raid raid)
	{
		return handle(new Signal(clock.instant(), raid, null, null, false), true);
	}

	/**
	 * The local player received a purple, but we don't know which one yet (e.g. The Fractured Archive's vault shows
	 * the unique chest is theirs). The item is filled in when the reward chest or a broadcast names it.
	 */
	public Result onPersonalPurpleSeen(Raid raid, @Nullable String localName)
	{
		return handle(new Signal(clock.instant(), raid, null, localName, true), true);
	}

	// ------------------------------------------------------------------ internals

	/**
	 * The count a raid whose message wasn't seen most likely had: one after the last in its mode. Records from before
	 * modes were tracked only have one count to go on.
	 */
	@Nullable
	private static Integer nextKc(RaidRecord record, @Nullable RaidMode mode)
	{
		if (mode != null && record.modeKc(mode) != null)
		{
			return record.modeKc(mode).getLastKc() + 1;
		}
		if (record.getModeKcs().isEmpty() && record.getLastKc() != null)
		{
			return record.getLastKc() + 1;
		}
		return null;
	}

	private Result handle(Signal signal, boolean allowPending)
	{
		final Window window = activeWindow(signal.raid, signal.at);
		if (window != null)
		{
			final Result result = apply(signal);
			if (result == Result.APPLIED)
			{
				onChange.accept(signal.raid);
			}
			return result;
		}

		if (!allowPending)
		{
			return Result.IGNORED;
		}

		for (Signal p : pending)
		{
			if (p.raid == signal.raid && sameSighting(p, signal))
			{
				return Result.DUPLICATE;
			}
		}
		pending.add(signal);
		return Result.PENDING;
	}

	@Nullable
	private Window activeWindow(Raid raid, Instant now)
	{
		final Window window = windows.get(raid);
		if (window == null)
		{
			return null;
		}
		if (isExpired(window.openedAt, now))
		{
			windows.remove(raid);
			return null;
		}
		return window;
	}

	private static boolean isExpired(Instant at, Instant now)
	{
		return Duration.between(at, now).compareTo(WINDOW) > 0;
	}

	private static boolean sameSighting(Signal a, Signal b)
	{
		if (a.item == null || b.item == null)
		{
			return a.item == b.item && a.mine == b.mine;
		}
		return a.item.getItemId() == b.item.getItemId() && sameReceiver(a.mine, a.receiver, b.mine, b.receiver);
	}

	private static boolean sameReceiver(boolean aMine, @Nullable String a, boolean bMine, @Nullable String b)
	{
		if (aMine || bMine)
		{
			return aMine == bMine;
		}
		return a != null && a.equalsIgnoreCase(b);
	}

	private Result apply(Signal signal)
	{
		final Window window = windows.get(signal.raid);
		final RaidRecord record = getRecord(signal.raid);

		if (signal.item == null)
		{
			if (signal.mine)
			{
				// Ours, item not known yet; a purple already recorded in our name covers it
				if (window.personalPurple)
				{
					return Result.DUPLICATE;
				}
				final PurpleDrop placeholder = newDrop(window, PurpleDrop.UNKNOWN_ITEM, signal.receiver, true);
				markTeamPurple(window, record, placeholder);
				markPersonalPurple(window, record, placeholder);
				record.getDrops().add(placeholder);
				window.drops.add(placeholder);
				return Result.APPLIED;
			}

			// Only tells us the team got something; any purple already recorded covers it
			if (window.teamPurple)
			{
				return Result.DUPLICATE;
			}
			final PurpleDrop placeholder = newDrop(window, PurpleDrop.UNKNOWN_ITEM, null, false);
			markTeamPurple(window, record, placeholder);
			record.getDrops().add(placeholder);
			window.drops.add(placeholder);
			return Result.APPLIED;
		}

		for (PurpleDrop existing : window.drops)
		{
			if (existing.isKnownItem() && existing.getItemId() == signal.item.getItemId()
				&& sameReceiver(existing.isMine(), existing.getReceiver(), signal.mine, signal.receiver))
			{
				if (existing.getReceiver() == null && signal.receiver != null)
				{
					existing.setReceiver(signal.receiver);
				}
				return Result.DUPLICATE;
			}
		}

		// Upgrade a placeholder now we know what it was. One known to be ours only takes our own purple; one that
		// only says the team got something takes anyone's
		PurpleDrop drop = null;
		boolean upgradedOwnPlaceholder = false;
		for (PurpleDrop existing : window.drops)
		{
			if (!existing.isKnownItem() && (!existing.isMine() || signal.mine))
			{
				upgradedOwnPlaceholder = existing.isMine();
				drop = existing;
				drop.setItemId(signal.item.getItemId());
				drop.setReceiver(signal.receiver);
				drop.setMine(signal.mine);
				break;
			}
		}

		if (drop == null)
		{
			drop = newDrop(window, signal.item.getItemId(), signal.receiver, signal.mine);
			record.getDrops().add(drop);
			window.drops.add(drop);
		}

		markTeamPurple(window, record, drop);

		// A placeholder that was already ours has had its streaks settled
		if (signal.mine && !upgradedOwnPlaceholder)
		{
			markPersonalPurple(window, record, drop);
		}

		return Result.APPLIED;
	}

	private void markPersonalPurple(Window window, RaidRecord record, PurpleDrop drop)
	{
		if (!window.personalPurple)
		{
			window.personalPurple = true;
			drop.setPersonalDryBefore(Math.max(0, record.getPersonalStreak() - 1));
			record.setPersonalStreak(0);
			if (record.isTrackingPoints() && window.personalPoints != null)
			{
				// Like the raid count, the points of the raid the purple came from aren't counted as dry
				drop.setPersonalPointsDryBefore(Math.max(0, record.getPersonalPointsDry() - Math.max(0, window.personalPoints)));
			}
			record.setPersonalPointsDry(0);
		}
		else
		{
			drop.setPersonalDryBefore(0);
			if (drop.getPersonalPointsDryBefore() == null && record.isTrackingPoints() && window.personalPoints != null)
			{
				drop.setPersonalPointsDryBefore(0L);
			}
		}
	}

	private void markTeamPurple(Window window, RaidRecord record, PurpleDrop drop)
	{
		if (!window.teamPurple)
		{
			window.teamPurple = true;
			window.teamDryBefore = Math.max(0, record.getTeamStreak() - 1);
			record.setTeamStreak(0);
		}
		drop.setTeamDryBefore(window.teamDryBefore);
	}

	private PurpleDrop newDrop(Window window, int itemId, @Nullable String receiver, boolean mine)
	{
		final PurpleDrop drop = new PurpleDrop();
		drop.setItemId(itemId);
		drop.setReceiver(receiver);
		drop.setMine(mine);
		drop.setKc(window.kc == null ? 0 : window.kc);
		drop.setMode(window.mode);
		drop.setTimestamp(clock.millis());
		return drop;
	}
}
