package com.dryrate.data;

import com.dryrate.Raid;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LegacyImportTest
{
	/**
	 * Shape of the dryrate.data entry written by version 2.
	 */
	private static final String V2_JSON = "{\"TOB\":{\"currentDryStreak\":23,\"totalCompletions\":80,\"totalUniques\":2,"
		+ "\"previousDryStreaks\":[30,27],\"lastDropTime\":1700000000000},"
		+ "\"TOA\":{\"currentDryStreak\":0,\"totalCompletions\":0,\"totalUniques\":0,\"previousDryStreaks\":[],\"lastDropTime\":0},"
		+ "\"COX\":{\"currentDryStreak\":5,\"totalCompletions\":5,\"totalUniques\":0,\"previousDryStreaks\":[],\"lastDropTime\":0}}";

	private static Map<String, LegacyImport.LegacyData> parse()
	{
		return new Gson().fromJson(V2_JSON, new TypeToken<Map<String, LegacyImport.LegacyData>>()
		{
		}.getType());
	}

	@Test
	public void importsIntoEmptyRecords()
	{
		final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
		assertEquals(EnumSet.of(Raid.TOB, Raid.COX), LegacyImport.apply(parse(), records));

		final RaidRecord tob = records.get(Raid.TOB);
		assertEquals(23, tob.getPersonalStreak());
		assertEquals(23, tob.getTeamStreak());
		assertEquals(80, tob.getCompletions());
		assertEquals(30, tob.getLongestPersonalStreak());
		assertTrue(tob.isImported());
		assertTrue(tob.hasStreaks());
		assertFalse(tob.isTracking());
		assertFalse(records.containsKey(Raid.TOA));
	}

	@Test
	public void addsToStreaksTrackedSinceUpdate()
	{
		final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
		final RaidRecord tob = new RaidRecord();
		tob.setStartKc(500);
		tob.setCompletions(4);
		tob.setPersonalStreak(4);
		tob.setTeamStreak(4);
		records.put(Raid.TOB, tob);

		LegacyImport.apply(parse(), records);
		assertEquals(27, tob.getPersonalStreak());
		assertEquals(27, tob.getTeamStreak());
		assertEquals(84, tob.getCompletions());
		assertEquals(500, (int) tob.getStartKc());
	}

	@Test
	public void keepsStreaksResetByPurplesSinceUpdate()
	{
		final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
		final RaidRecord tob = new RaidRecord();
		tob.setStartKc(500);
		tob.setCompletions(10);
		tob.setPersonalStreak(6);
		tob.setTeamStreak(2);
		final PurpleDrop teammate = new PurpleDrop();
		teammate.setMine(false);
		tob.getDrops().add(teammate);
		records.put(Raid.TOB, tob);

		LegacyImport.apply(parse(), records);
		assertEquals(29, tob.getPersonalStreak());
		assertEquals(2, tob.getTeamStreak());
		assertEquals(Collections.singletonList(teammate), tob.getDrops());
	}
}
