package com.dryrate.tracking;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;

public class TobLootRoomTest
{
	private static final int STANDARD = 33086;

	private TobLootRoom room;

	@Before
	public void setUp()
	{
		room = new TobLootRoom();
		room.addRaider("Me");
		room.addRaider("alice");
		room.addRaider("ALICE");
		room.addRaider("Bob");
	}

	@Test
	public void waitsForOneChestPerRaider()
	{
		assertNull(room.onChest(TobLootRoom.CHEST_STANDARD_YOURS));
		assertNull(room.onChest(STANDARD));
		final TobLootRoom.Outcome outcome = room.onChest(STANDARD);
		assertNotNull(outcome);
		assertFalse(outcome.isTeamPurple());
		assertFalse(outcome.isYourPurple());
		// Settled once
		assertNull(room.onChest(TobLootRoom.CHEST_PURPLE_OTHERS));
	}

	@Test
	public void purpleChests()
	{
		room.onChest(TobLootRoom.CHEST_STANDARD_YOURS);
		room.onChest(TobLootRoom.CHEST_PURPLE_OTHERS);
		final TobLootRoom.Outcome others = room.onChest(STANDARD);
		assertTrue(others.isTeamPurple());
		assertFalse(others.isYourPurple());

		room.reset();
		room.addRaider("Me");
		final TobLootRoom.Outcome yours = room.onChest(TobLootRoom.CHEST_PURPLE_YOURS);
		assertTrue(yours.isTeamPurple());
		assertTrue(yours.isYourPurple());
	}

	@Test
	public void entryModeAndEmptyPartiesSettleNothing()
	{
		room.setEntryMode(true);
		room.onChest(TobLootRoom.CHEST_PURPLE_YOURS);
		room.onChest(STANDARD);
		assertNull(room.onChest(STANDARD));

		room.reset();
		assertNull(room.onChest(TobLootRoom.CHEST_PURPLE_YOURS));
		assertTrue(room.isRaider("x") == false);
	}
}
