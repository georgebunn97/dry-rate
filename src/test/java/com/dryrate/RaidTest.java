package com.dryrate;

import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class RaidTest
{
	@Test
	public void everyPurpleIsFoundByItsChatName()
	{
		for (Raid raid : Raid.values())
		{
			assertFalse(raid + " has purples", raid.getUniques().isEmpty());
			for (UniqueItem item : raid.getUniques())
			{
				for (String name : new String[]{item.getName(), item.getName() + " (uncharged)",
					item.getName().toUpperCase(), item.getName().replace(' ', ' ')})
				{
					final RaidUnique found = Raid.findUniqueByName(name);
					assertNotNull(name, found);
					assertSame(name, raid, found.getRaid());
					assertEquals(name, item, found.getItem());
				}
			}
		}
	}

	@Test
	public void everyPurpleIsFoundByItemId()
	{
		final Set<Integer> ids = new HashSet<>();
		for (Raid raid : Raid.values())
		{
			for (UniqueItem item : raid.getUniques())
			{
				assertTrue("item id used twice: " + item, ids.add(item.getItemId()));
				assertEquals(item, raid.uniqueById(item.getItemId()));
			}
			assertNull(raid.uniqueById(995));
		}
	}

	@Test
	public void iconIsOneOfTheRaidsPurples()
	{
		for (Raid raid : Raid.values())
		{
			assertNotNull(raid.toString(), raid.uniqueById(raid.getIconItemId()));
		}
	}

	@Test
	public void rewardChestsMapBackToTheirRaid()
	{
		final Set<Integer> interfaces = new HashSet<>();
		final Set<Integer> inventories = new HashSet<>();
		for (Raid raid : Raid.values())
		{
			assertTrue(interfaces.add(raid.getRewardInterfaceId()));
			assertTrue(inventories.add(raid.getRewardInventoryId()));
			assertSame(raid, Raid.forRewardInterface(raid.getRewardInterfaceId()));
			assertSame(raid, Raid.forRewardInventory(raid.getRewardInventoryId()));
		}
		assertNull(Raid.forRewardInterface(-12345));
		assertNull(Raid.forRewardInventory(-12345));
	}

	@Test
	public void completionNames()
	{
		assertSame(Raid.COX, Raid.fromCompletionName("Chambers of Xeric"));
		assertSame(Raid.COX, Raid.fromCompletionName("Chambers of Xeric Challenge Mode"));
		assertSame(Raid.TOB, Raid.fromCompletionName("Theatre of Blood"));
		assertSame(Raid.TOB, Raid.fromCompletionName("Theatre of Blood: Hard Mode"));
		assertSame(Raid.TOA, Raid.fromCompletionName("Tombs of Amascut: Expert Mode"));
		assertSame(Raid.TOA, Raid.fromCompletionName("Tombs of Amascut: Entry Mode"));
		assertSame(Raid.TFA, Raid.fromCompletionName("Fractured Archive"));
		assertSame(Raid.TFA, Raid.fromCompletionName("The Fractured Archive"));
		assertSame(Raid.TOB, Raid.fromCompletionName("  THEATRE OF BLOOD  "));

		assertNull(Raid.fromCompletionName("Theatre of Blood: Entry Mode"));
		assertNull(Raid.fromCompletionName("Chambers of Xeric practice"));
		assertNull(Raid.fromCompletionName("Zulrah"));
		assertNull(Raid.fromCompletionName(""));
	}

	@Test
	public void unknownItemsAreNotPurples()
	{
		assertNull(Raid.findUniqueByName("Twisted bow shard"));
		assertNull(Raid.findUniqueByName("Olmlet"));
		assertNull(Raid.findUniqueByName("Coins"));
		assertNull(Raid.findUniqueByName(""));
	}
}
