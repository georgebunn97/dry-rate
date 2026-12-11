package com.dryrate.tracking;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.dryrate.Raid;
import com.dryrate.RaidMode;
import com.dryrate.data.ModeKc;
import com.dryrate.UniqueItem;
import com.dryrate.data.PurpleDrop;
import com.dryrate.data.RaidRecord;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;

public class RaidTrackerTest
{
	private static final UniqueItem TBOW = Raid.COX.getUniques().get(0);
	private static final UniqueItem KODAI = Raid.COX.getUniques().get(1);
	private static final UniqueItem SCYTHE = Raid.TOB.uniqueById(net.runelite.api.gameval.ItemID.SCYTHE_OF_VITUR_UNCHARGED);
	private static final UniqueItem FANG = Raid.TOA.uniqueById(net.runelite.api.gameval.ItemID.OSMUMTENS_FANG);
	private static final UniqueItem RONDACHE = Raid.TFA.uniqueById(net.runelite.api.gameval.ItemID.RONDACHE);

	private MutableClock clock;
	private List<Raid> changes;
	private RaidTracker tracker;

	@Before
	public void setUp()
	{
		clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));
		changes = new ArrayList<>();
		tracker = new RaidTracker(clock, changes::add);
	}

	@Test
	public void completionsBuildBothStreaksAndRecordStartKc()
	{
		completeRaids(Raid.TOB, 100, 3);

		final RaidRecord record = tracker.getRecord(Raid.TOB);
		assertEquals(Integer.valueOf(100), record.getStartKc());
		assertEquals(Integer.valueOf(102), record.getLastKc());
		assertEquals(3, record.getCompletions());
		assertEquals(3, record.getPersonalStreak());
		assertEquals(3, record.getTeamStreak());
		assertEquals(3, record.getLongestPersonalStreak());
	}

	@Test
	public void eachModeKeepsItsOwnCounts()
	{
		tracker.onCompletion(Raid.TOB, 26, RaidMode.HARD, null);
		clock.advance(Duration.ofMinutes(30));
		tracker.onCompletion(Raid.TOB, 451, RaidMode.NORMAL, null);
		clock.advance(Duration.ofMinutes(30));
		tracker.onCompletion(Raid.TOB, 452, RaidMode.NORMAL, null);

		final RaidRecord record = tracker.getRecord(Raid.TOB);
		assertEquals(new ModeKc(26, 26), record.modeKc(RaidMode.HARD));
		assertEquals(new ModeKc(451, 452), record.modeKc(RaidMode.NORMAL));
		assertEquals(Arrays.asList("KC 451", "HM 26"), record.startKcLabels());
		// Streaks span every mode
		assertEquals(3, record.getPersonalStreak());
		assertEquals(3, record.getCompletions());
		// The counts saved before modes existed are still kept up to date
		assertEquals(Integer.valueOf(26), record.getStartKc());
		assertEquals(Integer.valueOf(452), record.getLastKc());
	}

	@Test
	public void purplesRememberTheirMode()
	{
		tracker.onCompletion(Raid.TOB, 451, RaidMode.NORMAL, null);
		clock.advance(Duration.ofMinutes(30));
		tracker.onCompletion(Raid.TOB, 27, RaidMode.HARD, null);
		tracker.onPurple(Raid.TOB, SCYTHE, "Me", true);

		final PurpleDrop drop = tracker.getRecord(Raid.TOB).getDrops().get(0);
		assertEquals(27, drop.getKc());
		assertEquals(RaidMode.HARD, drop.getMode());
	}

	@Test
	public void missingCountIsGuessedWithinItsOnlyMode()
	{
		tracker.onCompletion(Raid.TOB, 26, RaidMode.HARD, null);
		clock.advance(Duration.ofMinutes(30));
		tracker.onCompletion(Raid.TOB, null, null, null);
		tracker.onPurple(Raid.TOB, SCYTHE, "Me", true);

		final RaidRecord record = tracker.getRecord(Raid.TOB);
		assertEquals(new ModeKc(26, 27), record.modeKc(RaidMode.HARD));
		assertEquals(RaidMode.HARD, record.getDrops().get(0).getMode());
		assertEquals(27, record.getDrops().get(0).getKc());
	}

	@Test
	public void missingCountIsntGuessedWhenTheModeIsUnknown()
	{
		tracker.onCompletion(Raid.TOB, 26, RaidMode.HARD, null);
		clock.advance(Duration.ofMinutes(30));
		tracker.onCompletion(Raid.TOB, 451, RaidMode.NORMAL, null);
		clock.advance(Duration.ofMinutes(30));
		tracker.onCompletion(Raid.TOB, null, null, null);
		tracker.onPurple(Raid.TOB, SCYTHE, "Me", true);

		final RaidRecord record = tracker.getRecord(Raid.TOB);
		assertEquals(3, record.getCompletions());
		assertEquals(new ModeKc(26, 26), record.modeKc(RaidMode.HARD));
		assertEquals(new ModeKc(451, 451), record.modeKc(RaidMode.NORMAL));
		assertEquals(0, record.getDrops().get(0).getKc());
		assertNull(record.getDrops().get(0).getMode());
	}

	@Test
	public void recordsFromBeforeModesStartTrackingThemAtTheNextRaid()
	{
		final RaidRecord old = new RaidRecord();
		old.setStartKc(26);
		old.setLastKc(26);
		old.setCompletions(1);
		old.setPersonalStreak(1);
		old.setTeamStreak(1);
		final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
		records.put(Raid.TOB, old);
		tracker.load(records);
		assertEquals(Arrays.asList("KC 26"), old.startKcLabels());

		tracker.onCompletion(Raid.TOB, 451, RaidMode.NORMAL, null);

		final RaidRecord record = tracker.getRecord(Raid.TOB);
		assertEquals(Arrays.asList("KC 451"), record.startKcLabels());
		assertEquals(Integer.valueOf(26), record.getStartKc());
		assertEquals(2, record.getPersonalStreak());
		assertEquals(2, record.getCompletions());
	}

	@Test
	public void recordsFromBeforeModesStillGuessAMissingCount()
	{
		final RaidRecord old = new RaidRecord();
		old.setStartKc(400);
		old.setLastKc(410);
		final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
		records.put(Raid.TOB, old);
		tracker.load(records);

		tracker.onCompletion(Raid.TOB, null, null, null);
		assertEquals(Integer.valueOf(411), tracker.getRecord(Raid.TOB).getLastKc());
	}

	@Test
	public void teammatePurpleOnlyResetsTeamStreak()
	{
		completeRaids(Raid.COX, 1, 5);
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPurple(Raid.COX, KODAI, "Teammate", false));

		final RaidRecord record = tracker.getRecord(Raid.COX);
		assertEquals(5, record.getPersonalStreak());
		assertEquals(0, record.getTeamStreak());
		final PurpleDrop drop = record.getDrops().get(0);
		assertEquals(4, drop.getTeamDryBefore());
		assertEquals(5, drop.getKc());
		assertEquals(1, record.countOthers(KODAI.getItemId()));
	}

	@Test
	public void personalPurpleResetsBothAndChestDoesNotDoubleCount()
	{
		completeRaids(Raid.COX, 1, 10);
		tracker.onPurple(Raid.COX, TBOW, "Me", true);
		assertEquals(RaidTracker.Result.DUPLICATE, tracker.onPersonalChestPurple(Raid.COX, TBOW, "Me"));

		final RaidRecord record = tracker.getRecord(Raid.COX);
		assertEquals(0, record.getPersonalStreak());
		assertEquals(0, record.getTeamStreak());
		assertEquals(1, record.getDrops().size());
		assertEquals(9, record.getDrops().get(0).getPersonalDryBefore());
		assertEquals(10, record.getLongestPersonalStreak());
	}

	@Test
	public void purpleSeenBeforeTheRaidIsSettledIsAppliedToIt()
	{
		completeRaids(Raid.TOA, 50, 2);
		clock.advance(Duration.ofMinutes(20));

		assertEquals(RaidTracker.Result.PENDING,
			tracker.onPurple(Raid.TOA, Raid.TOA.getUniques().get(5), "Me", true));
		assertEquals(2, tracker.getRecord(Raid.TOA).getPersonalStreak());

		tracker.onCompletion(Raid.TOA, 52);
		final RaidRecord record = tracker.getRecord(Raid.TOA);
		assertEquals(0, record.getPersonalStreak());
		assertEquals(52, record.getDrops().get(0).getKc());
		assertEquals(2, record.getDrops().get(0).getPersonalDryBefore());
	}

	@Test
	public void lateSightingsAreNotCreditedToOldRaids()
	{
		completeRaids(Raid.COX, 1, 1);
		clock.advance(Duration.ofMinutes(30));

		// Reward chest opened long after the raid: ignored rather than guessed at
		assertEquals(RaidTracker.Result.IGNORED, tracker.onPersonalChestPurple(Raid.COX, TBOW, "Me"));
		assertTrue(tracker.getRecord(Raid.COX).getDrops().isEmpty());

		// A stale pending broadcast expires instead of landing on a much later raid
		tracker.onPurple(Raid.COX, KODAI, "Someone", false);
		clock.advance(Duration.ofMinutes(30));
		tracker.onCompletion(Raid.COX, 2);
		assertTrue(tracker.getRecord(Raid.COX).getDrops().isEmpty());
		assertEquals(2, tracker.getRecord(Raid.COX).getTeamStreak());
	}

	@Test
	public void teamPurplePlaceholderIsUpgradedWhenItemIsKnown()
	{
		completeRaids(Raid.TFA, 10, 4);
		assertEquals(RaidTracker.Result.APPLIED, tracker.onTeamPurpleSeen(Raid.TFA));
		assertEquals(RaidTracker.Result.DUPLICATE, tracker.onTeamPurpleSeen(Raid.TFA));

		RaidRecord record = tracker.getRecord(Raid.TFA);
		assertEquals(1, record.getDrops().size());
		assertFalse(record.getDrops().get(0).isKnownItem());
		assertEquals(0, record.getTeamStreak());
		assertEquals(4, record.getPersonalStreak());

		assertEquals(RaidTracker.Result.APPLIED, tracker.onPersonalChestPurple(Raid.TFA, RONDACHE, "Me"));
		record = tracker.getRecord(Raid.TFA);
		assertEquals(1, record.getDrops().size());
		assertTrue(record.getDrops().get(0).isMine());
		assertEquals(RONDACHE.getItemId(), record.getDrops().get(0).getItemId());
		assertEquals(0, record.getPersonalStreak());
		assertEquals(3, record.getDrops().get(0).getTeamDryBefore());
	}

	@Test
	public void multiplePurplesInOneRaidAreAllLogged()
	{
		completeRaids(Raid.COX, 1, 3);
		tracker.onPurple(Raid.COX, TBOW, "A", false);
		tracker.onPurple(Raid.COX, KODAI, "B", false);
		tracker.onPurple(Raid.COX, KODAI, "B", false);

		final RaidRecord record = tracker.getRecord(Raid.COX);
		assertEquals(2, record.getDrops().size());
		assertEquals(2, record.getDrops().get(1).getTeamDryBefore());
	}

	@Test
	public void resetClearsOnlyThatRaid()
	{
		completeRaids(Raid.COX, 1, 3);
		completeRaids(Raid.TOB, 1, 3);
		tracker.reset(Raid.COX);
		assertFalse(tracker.getRecord(Raid.COX).isTracking());
		assertEquals(3, tracker.getRecord(Raid.TOB).getCompletions());
	}

	@Test
	public void streaksStartAgainAfterAPurpleAndKeepTheirLongest()
	{
		completeRaids(Raid.TOB, 1, 6);
		clock.advance(Duration.ofMinutes(1));
		tracker.onPurple(Raid.TOB, SCYTHE, "Me", true);
		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.TOB, 7);
		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.TOB, 8);

		final RaidRecord record = tracker.getRecord(Raid.TOB);
		assertEquals(2, record.getPersonalStreak());
		assertEquals(2, record.getTeamStreak());
		assertEquals(6, record.getLongestPersonalStreak());
		assertEquals(6, record.getLongestTeamStreak());
		assertEquals(5, record.getDrops().get(0).getPersonalDryBefore());
		assertEquals(5, record.getDrops().get(0).getTeamDryBefore());
		assertEquals(6, record.getDrops().get(0).getKc());
		assertEquals(Integer.valueOf(1), record.getStartKc());
	}

	@Test
	public void purplesOnlyAffectTheirOwnRaid()
	{
		completeRaids(Raid.COX, 1, 3);
		completeRaids(Raid.TOB, 1, 3);
		tracker.onPurple(Raid.TOB, SCYTHE, "Me", true);

		assertEquals(3, tracker.getRecord(Raid.COX).getPersonalStreak());
		assertEquals(3, tracker.getRecord(Raid.COX).getTeamStreak());
		assertTrue(tracker.getRecord(Raid.COX).getDrops().isEmpty());
		assertEquals(0, tracker.getRecord(Raid.TOB).getPersonalStreak());
	}

	@Test
	public void pendingPurpleWaitsForItsOwnRaidsCompletion()
	{
		completeRaids(Raid.COX, 1, 2);
		clock.advance(Duration.ofMinutes(20));

		assertEquals(RaidTracker.Result.PENDING, tracker.onPurple(Raid.TOB, SCYTHE, "Someone", false));
		assertEquals(RaidTracker.Result.DUPLICATE, tracker.onPurple(Raid.TOB, SCYTHE, "someone", false));

		// A CoX completion doesn't pick up the ToB purple
		tracker.onCompletion(Raid.COX, 3);
		assertTrue(tracker.getRecord(Raid.COX).getDrops().isEmpty());

		clock.advance(Duration.ofSeconds(5));
		tracker.onCompletion(Raid.TOB, 50);
		final RaidRecord tob = tracker.getRecord(Raid.TOB);
		assertEquals(1, tob.getDrops().size());
		assertEquals("Someone", tob.getDrops().get(0).getReceiver());
		assertEquals(50, tob.getDrops().get(0).getKc());
		assertEquals(0, tob.getTeamStreak());
		assertEquals(1, tob.getPersonalStreak());
	}

	@Test
	public void windowStaysOpenForEightMinutes()
	{
		completeRaids(Raid.TOA, 1, 1);
		clock.advance(RaidTracker.WINDOW.minusSeconds(1));
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPersonalChestPurple(Raid.TOA, FANG, "Me"));

		completeRaids(Raid.TFA, 1, 1);
		clock.advance(RaidTracker.WINDOW.plusSeconds(1));
		assertEquals(RaidTracker.Result.IGNORED, tracker.onPersonalChestPurple(Raid.TFA, RONDACHE, "Me"));
	}

	@Test
	public void sameItemForDifferentPlayersCountsTwice()
	{
		completeRaids(Raid.TOA, 1, 1);
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPurple(Raid.TOA, FANG, "Alice", false));
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPurple(Raid.TOA, FANG, "Bob", false));
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPurple(Raid.TOA, FANG, "Me", true));
		assertEquals(RaidTracker.Result.DUPLICATE, tracker.onPersonalChestPurple(Raid.TOA, FANG, "Me"));

		final RaidRecord record = tracker.getRecord(Raid.TOA);
		assertEquals(3, record.getDrops().size());
		assertEquals(1, record.countMine());
		assertEquals(2, record.countOthers(FANG.getItemId()));
	}

	@Test
	public void changesAreReportedForSaving()
	{
		completeRaids(Raid.COX, 1, 1);
		tracker.onPurple(Raid.COX, TBOW, "A", false);
		tracker.onPurple(Raid.COX, TBOW, "A", false);
		assertEquals(Arrays.asList(Raid.COX, Raid.COX), changes);

		tracker.reset(Raid.COX);
		assertEquals(Raid.COX, changes.get(changes.size() - 1));
	}

	@Test
	public void loadingAnotherAccountForgetsTheRaidInProgress()
	{
		completeRaids(Raid.COX, 1, 1);
		tracker.load(new EnumMap<>(Raid.class));
		assertFalse(tracker.getRecord(Raid.COX).isTracking());
		assertEquals(RaidTracker.Result.IGNORED, tracker.onPersonalChestPurple(Raid.COX, TBOW, "Me"));
	}

	@Test
	public void carriedOverStreaksKeepCounting()
	{
		final RaidRecord imported = new RaidRecord();
		imported.setCompletions(38);
		imported.setPersonalStreak(38);
		imported.setTeamStreak(38);
		imported.setImported(true);
		final Map<Raid, RaidRecord> loaded = new EnumMap<>(Raid.class);
		loaded.put(Raid.TOB, imported);
		tracker.load(loaded);

		tracker.onCompletion(Raid.TOB, 900);
		final RaidRecord record = tracker.getRecord(Raid.TOB);
		assertEquals(Integer.valueOf(900), record.getStartKc());
		assertEquals(39, record.getPersonalStreak());
		assertEquals(39, record.getCompletions());
		assertEquals(39, record.getLongestPersonalStreak());
	}

	@Test
	public void personalPointsBuildUpAndResetOnYourPurple()
	{
		tracker.onCompletion(Raid.COX, 100, 30_000);
		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.COX, 101, 45_500);

		RaidRecord cox = tracker.getRecord(Raid.COX);
		assertEquals(Integer.valueOf(100), cox.getPointsSinceKc());
		assertEquals(75_500, cox.getPersonalPointsDry());
		assertEquals(75_500, cox.getTotalPersonalPoints());

		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.COX, 102, 40_000);
		tracker.onPurple(Raid.COX, TBOW, "Me", true);

		cox = tracker.getRecord(Raid.COX);
		assertEquals(0, cox.getPersonalPointsDry());
		assertEquals(115_500, cox.getTotalPersonalPoints());
		assertEquals(115_500, cox.getLongestPersonalPointsDry());
		// The raid the purple came from isn't counted as dry, like the raid count
		assertEquals(Long.valueOf(75_500), cox.getDrops().get(0).getPersonalPointsDryBefore());

		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.COX, 103, 20_000);
		assertEquals(20_000, tracker.getRecord(Raid.COX).getPersonalPointsDry());
		assertEquals(115_500, tracker.getRecord(Raid.COX).getLongestPersonalPointsDry());
	}

	@Test
	public void teammatePurplesDontResetYourPoints()
	{
		tracker.onCompletion(Raid.COX, 1, 50_000);
		tracker.onPurple(Raid.COX, KODAI, "Teammate", false);

		final RaidRecord cox = tracker.getRecord(Raid.COX);
		assertEquals(50_000, cox.getPersonalPointsDry());
		assertEquals(null, cox.getDrops().get(0).getPersonalPointsDryBefore());
	}

	@Test
	public void purpleSeenBeforeTheCompletionStillGetsPoints()
	{
		tracker.onCompletion(Raid.COX, 1, 60_000);
		clock.advance(Duration.ofMinutes(20));
		assertEquals(RaidTracker.Result.PENDING, tracker.onPurple(Raid.COX, KODAI, "Me", true));
		tracker.onCompletion(Raid.COX, 2, 35_000);

		final RaidRecord cox = tracker.getRecord(Raid.COX);
		assertEquals(0, cox.getPersonalPointsDry());
		assertEquals(Long.valueOf(60_000), cox.getDrops().get(0).getPersonalPointsDryBefore());
	}

	@Test
	public void pointsStartFromTheFirstCompletionWithPoints()
	{
		// An existing record from before points were tracked
		tracker.onCompletion(Raid.COX, 10);
		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.COX, 11);
		assertFalse(tracker.getRecord(Raid.COX).isTrackingPoints());

		clock.advance(Duration.ofMinutes(20));
		tracker.onPurple(Raid.COX, TBOW, "Me", true);
		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.COX, 12, 25_000);

		final RaidRecord cox = tracker.getRecord(Raid.COX);
		assertEquals(Integer.valueOf(10), cox.getStartKc());
		assertEquals(Integer.valueOf(12), cox.getPointsSinceKc());
		assertEquals(25_000, cox.getPersonalPointsDry());
		assertEquals(3, cox.getPersonalStreak());
	}

	@Test
	public void raidsWithoutPointsNeverTrackThem()
	{
		completeRaids(Raid.TOB, 1, 3);
		tracker.onPurple(Raid.TOB, SCYTHE, "Me", true);
		assertFalse(tracker.getRecord(Raid.TOB).isTrackingPoints());
		assertEquals(null, tracker.getRecord(Raid.TOB).getDrops().get(0).getPersonalPointsDryBefore());
	}

	@Test
	public void ownPurpleKnownBeforeItsItem()
	{
		completeRaids(Raid.TFA, 1, 5);
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPersonalPurpleSeen(Raid.TFA, "Me"));
		assertEquals(RaidTracker.Result.DUPLICATE, tracker.onPersonalPurpleSeen(Raid.TFA, "Me"));

		RaidRecord tfa = tracker.getRecord(Raid.TFA);
		assertEquals(0, tfa.getPersonalStreak());
		assertEquals(0, tfa.getTeamStreak());
		assertEquals(4, tfa.getDrops().get(0).getPersonalDryBefore());

		// A teammate's purple in the same raid is logged separately, not as ours
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPurple(Raid.TFA, RONDACHE, "Teammate", false));
		assertEquals(2, tracker.getRecord(Raid.TFA).getDrops().size());
		assertFalse(tracker.getRecord(Raid.TFA).getDrops().get(0).isKnownItem());

		// Our item fills in the placeholder and keeps its streaks
		final UniqueItem tome = Raid.TFA.uniqueById(net.runelite.api.gameval.ItemID.ZORYAS_TOME_UNCHARGED);
		assertEquals(RaidTracker.Result.APPLIED, tracker.onPersonalChestPurple(Raid.TFA, tome, "Me"));
		tfa = tracker.getRecord(Raid.TFA);
		assertEquals(2, tfa.getDrops().size());
		assertEquals(tome.getItemId(), tfa.getDrops().get(0).getItemId());
		assertTrue(tfa.getDrops().get(0).isMine());
		assertEquals(4, tfa.getDrops().get(0).getPersonalDryBefore());
		assertEquals(RaidTracker.Result.DUPLICATE, tracker.onPersonalChestPurple(Raid.TFA, tome, "Me"));
	}

	@Test
	public void ownPurpleAlreadyNamedIsNotCountedAgain()
	{
		completeRaids(Raid.TFA, 1, 3);
		tracker.onPurple(Raid.TFA, RONDACHE, "Me", true);
		assertEquals(RaidTracker.Result.DUPLICATE, tracker.onPersonalPurpleSeen(Raid.TFA, "Me"));
		assertEquals(1, tracker.getRecord(Raid.TFA).getDrops().size());
		assertEquals(2, tracker.getRecord(Raid.TFA).getDrops().get(0).getPersonalDryBefore());
	}

	@Test
	public void completionWithoutACountUsesTheNextOne()
	{
		tracker.onCompletion(Raid.TOB, null, null);
		RaidRecord tob = tracker.getRecord(Raid.TOB);
		assertEquals(1, tob.getCompletions());
		assertEquals(null, tob.getStartKc());
		assertFalse(tob.isTracking());
		assertTrue(tob.hasStreaks());

		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.TOB, 70, null);
		clock.advance(Duration.ofMinutes(20));
		tracker.onCompletion(Raid.TOB, null, null);
		tob = tracker.getRecord(Raid.TOB);
		assertEquals(Integer.valueOf(70), tob.getStartKc());
		assertEquals(Integer.valueOf(71), tob.getLastKc());
		assertEquals(3, tob.getPersonalStreak());

		// A purple in a raid without a known count is still logged
		tracker.onPersonalPurpleSeen(Raid.TOB, "Me");
		assertEquals(71, tracker.getRecord(Raid.TOB).getDrops().get(0).getKc());
	}

	private void completeRaids(Raid raid, int firstKc, int count)
	{
		for (int i = 0; i < count; i++)
		{
			if (i > 0)
			{
				clock.advance(Duration.ofMinutes(20));
			}
			tracker.onCompletion(raid, firstKc + i);
		}
	}

	private static final class MutableClock extends Clock
	{
		private Instant now;

		MutableClock(Instant now)
		{
			this.now = now;
		}

		void advance(Duration d)
		{
			now = now.plus(d);
		}

		@Override
		public ZoneId getZone()
		{
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone)
		{
			return this;
		}

		@Override
		public Instant instant()
		{
			return now;
		}
	}
}
