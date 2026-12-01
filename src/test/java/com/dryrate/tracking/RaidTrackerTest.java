package com.dryrate.tracking;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.dryrate.Raid;
import com.dryrate.UniqueItem;
import com.dryrate.data.PurpleDrop;
import com.dryrate.data.RaidRecord;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;

public class RaidTrackerTest
{
	private static final UniqueItem TBOW = Raid.COX.getUniques().get(0);
	private static final UniqueItem KODAI = Raid.COX.getUniques().get(1);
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
	public void purpleBeforeCompletionMessageIsAppliedToThatRaid()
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
	public void tfaUniqueChestPlaceholderIsUpgradedWhenItemIsKnown()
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
