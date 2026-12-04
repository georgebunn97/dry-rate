package com.dryrate;

import com.dryrate.data.RaidRecord;
import java.util.EnumMap;
import java.util.Map;
import net.runelite.client.util.Text;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class ChatCommandsTest
{
	@Test
	public void picksRaidFromCommandOrArgument()
	{
		assertEquals(Raid.TOB, ChatCommands.raidFor("!drytob", "!drytob"));
		assertEquals(Raid.TFA, ChatCommands.raidFor("!DRYTFA", "!DRYTFA"));
		assertEquals(Raid.COX, ChatCommands.raidFor("!dry", "!dry cox"));
		assertEquals(Raid.TOA, ChatCommands.raidFor("!dry", "!dry  ToA please"));
		assertNull(ChatCommands.raidFor("!dry", "!dry"));
		assertNull(ChatCommands.raidFor("!dry", "!dry everything"));
	}

	@Test
	public void singleRaid()
	{
		assertEquals("ToB dry streak - personal: 40, team: 5 (tracking since KC 412)",
			Text.removeTags(ChatCommands.single(Raid.TOB, record(412, 40, 5))));
		assertEquals("TFA dry streak - no completions tracked yet",
			Text.removeTags(ChatCommands.single(Raid.TFA, new RaidRecord())));
	}

	@Test
	public void singleRaidWithPoints()
	{
		final RaidRecord cox = record(100, 12, 3);
		cox.setPointsSinceKc(105);
		cox.setPersonalPointsDry(345_678);
		assertEquals("CoX dry streak - personal: 12, team: 3, personal points: 345,678 (tracking since KC 100, points since KC 105)",
			Text.removeTags(ChatCommands.single(Raid.COX, cox)));

		cox.setPointsSinceKc(100);
		assertEquals("CoX dry streak - personal: 12, team: 3, personal points: 345,678 (tracking since KC 100)",
			Text.removeTags(ChatCommands.single(Raid.COX, cox)));
	}

	@Test
	public void allRaids()
	{
		final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
		records.put(Raid.COX, record(100, 12, 3));
		records.put(Raid.TOA, new RaidRecord());
		records.put(Raid.TFA, record(5, 7, 7));

		assertEquals("Dry streaks (personal/team) - CoX: 12/3 | ToA: none yet | TFA: 7/7",
			Text.removeTags(ChatCommands.all(records)));
		assertEquals("Dry streaks - no raids are being tracked",
			Text.removeTags(ChatCommands.all(new EnumMap<>(Raid.class))));
	}

	private static RaidRecord record(int startKc, int personal, int team)
	{
		final RaidRecord record = new RaidRecord();
		record.setStartKc(startKc);
		record.setPersonalStreak(personal);
		record.setTeamStreak(team);
		return record;
	}
}
