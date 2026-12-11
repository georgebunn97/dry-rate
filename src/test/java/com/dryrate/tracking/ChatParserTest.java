package com.dryrate.tracking;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.dryrate.Raid;
import com.dryrate.RaidMode;
import org.junit.Test;

public class ChatParserTest
{
	@Test
	public void parsesCompletionsForEveryRaid()
	{
		assertCompletion("Your completed Chambers of Xeric count is: <col=ff0000>138</col>.", Raid.COX, 138);
		assertCompletion("Your completed Chambers of Xeric Challenge Mode count is: 57.", Raid.COX, 57);
		assertCompletion("Your completed Theatre of Blood count is: <col=ff0000>1,951</col>.", Raid.TOB, 1951);
		assertCompletion("Your completed Theatre of Blood: Hard Mode count is: 2.", Raid.TOB, 2);
		assertCompletion("Your completed Tombs of Amascut count is: 101.", Raid.TOA, 101);
		assertCompletion("Your completed Tombs of Amascut: Expert Mode count is: 3.", Raid.TOA, 3);
		assertCompletion("Your completed Tombs of Amascut: Entry Mode count is: 7.", Raid.TOA, 7);
		assertCompletion("Your completed Fractured Archive count is: <col=ff0000>12</col>.", Raid.TFA, 12);
	}

	@Test
	public void readsEachCompletionsMode()
	{
		assertMode("Your completed Chambers of Xeric count is: 138.", RaidMode.NORMAL);
		assertMode("Your completed Chambers of Xeric Challenge Mode count is: 57.", RaidMode.CHALLENGE);
		assertMode("Your completed Theatre of Blood count is: 1,951.", RaidMode.NORMAL);
		assertMode("Your completed Theatre of Blood: Hard Mode count is: 2.", RaidMode.HARD);
		assertMode("Your completed Tombs of Amascut count is: 101.", RaidMode.NORMAL);
		assertMode("Your completed Tombs of Amascut: Expert Mode count is: 3.", RaidMode.EXPERT);
		assertMode("Your completed Tombs of Amascut: Entry Mode count is: 7.", RaidMode.ENTRY);
		assertMode("Your completed Fractured Archive count is: 12.", RaidMode.NORMAL);
	}

	@Test
	public void ignoresModesWithoutPurples()
	{
		assertNull(ChatParser.parseCompletion("Your completed Theatre of Blood: Entry Mode count is: 1."));
		assertNull(ChatParser.parseCompletion("Your Zulrah kill count is: 500."));
	}

	@Test
	public void parsesFoundSomethingSpecial()
	{
		final ChatParser.PurpleBroadcast tob = ChatParser.parsePurple("Canvasba found something special: Scythe of vitur (uncharged)", false);
		assertNotNull(tob);
		assertEquals("Canvasba", tob.getReceiver());
		assertEquals(Raid.TOB, tob.getUnique().getRaid());
		assertEquals("Scythe of vitur", tob.getUnique().getItem().getName());

		final ChatParser.PurpleBroadcast toa = ChatParser.parsePurple("<col=ef20ff>Some Player found something special: Lightbearer</col>", false);
		assertNotNull(toa);
		assertEquals("Some Player", toa.getReceiver());
		assertEquals(Raid.TOA, toa.getUnique().getRaid());

		final ChatParser.PurpleBroadcast tfa = ChatParser.parsePurple("Me found something special: Zorya's tome (uncharged)", false);
		assertNotNull(tfa);
		assertEquals(Raid.TFA, tfa.getUnique().getRaid());
	}

	@Test
	public void parsesCoxSpecialLootAfterHeader()
	{
		assertTrue(ChatParser.isSpecialLootHeader("<col=ef20ff>Special loot:</col>"));

		final ChatParser.PurpleBroadcast cox = ChatParser.parsePurple("K1NG\u00A0DK - Kodai insignia", true);
		assertNotNull(cox);
		assertEquals("K1NG DK", cox.getReceiver());
		assertEquals(Raid.COX, cox.getUnique().getRaid());

		assertNotNull(ChatParser.parsePurple("Someone - Arcane prayer scroll", true));
		// Without the header a bare "Player - Item" line could be anything, so it is not trusted
		assertNull(ChatParser.parsePurple("Someone - Twisted bow", false));
	}

	@Test
	public void parsesInlineSpecialLoot()
	{
		final ChatParser.PurpleBroadcast tfa = ChatParser.parsePurple("Special loot: Alice - Rondache", false);
		assertNotNull(tfa);
		assertEquals("Alice", tfa.getReceiver());
		assertEquals(Raid.TFA, tfa.getUnique().getRaid());

		final ChatParser.PurpleBroadcast spaced = ChatParser.parsePurple(
			"Special loot:\u00a0<col=ff0000>alice smith</col> - <col=ff0000>Zorya's tome (uncharged)</col>", false);
		assertNotNull(spaced);
		assertEquals("alice smith", spaced.getReceiver());
		assertEquals("Zorya's tome", spaced.getUnique().getItem().getName());

		final ChatParser.PurpleBroadcast itemFirst = ChatParser.parsePurple("Special loot: Obligator (uncharged) (Bob)", false);
		assertNotNull(itemFirst);
		assertEquals("Bob", itemFirst.getReceiver());
		assertEquals(Raid.TFA, itemFirst.getUnique().getRaid());

		final ChatParser.PurpleBroadcast cox = ChatParser.parsePurple("Special loot: Zezima - Twisted bow", false);
		assertNotNull(cox);
		assertEquals(Raid.COX, cox.getUnique().getRaid());
	}

	@Test
	public void ignoresPetsAndNonPurples()
	{
		assertNull(ChatParser.parsePurple("Canvasba found something special: Lil' Zik", false));
		assertNull(ChatParser.parsePurple("Canvasba found something special: Tumeken's guardian", false));
		assertNull(ChatParser.parsePurple("Dust recipients: Canvasba", true));
		assertNull(ChatParser.parsePurple("Special loot: Alice - Coins", false));
		assertNull(ChatParser.parsePurple("Special loot: Alice - Rondache shard", false));
		assertNull(ChatParser.parsePurple("Special loot:", true));
	}

	@Test
	public void completionFormatting()
	{
		assertCompletion("Your completed Chambers of Xeric count is:5", Raid.COX, 5);
		assertCompletion("Your completed Tombs of Amascut count is: 12,345", Raid.TOA, 12345);
		assertCompletion("<col=ef20ff>Your completed Theatre of Blood count is: 9.</col>", Raid.TOB, 9);
		assertNull(ChatParser.parseCompletion("Your completed Theatre of Blood count is: lots."));
		assertNull(ChatParser.parseCompletion("Your completed Theatre of Blood count is: 99999999999."));
		assertNull(ChatParser.parseCompletion("Bob: Your completed Theatre of Blood count is: 9."));
	}

	@Test
	public void receiverNamesAreCleaned()
	{
		final ChatParser.PurpleBroadcast iron = ChatParser.parsePurple("<img=2>Iron\u00a0Man found something special: Twisted bow!", false);
		assertNotNull(iron);
		assertEquals("Iron Man", iron.getReceiver());
		assertEquals(Raid.COX, iron.getUnique().getRaid());

		final ChatParser.PurpleBroadcast hyphen = ChatParser.parsePurple("Mr-Bob - Dexterous prayer scroll", true);
		assertNotNull(hyphen);
		assertEquals("Mr-Bob", hyphen.getReceiver());
	}

	@Test
	public void ignoresClanBroadcastsFromOtherRaids()
	{
		// Clanmates' drops are broadcast in clan chat even when you weren't in their raid
		assertNull(ChatParser.parsePurple("Clanmate received special loot from a raid: Twisted bow.", false));
		assertNull(ChatParser.parsePurple("Clanmate received a drop: Scythe of vitur (uncharged)", false));
		assertNull(ChatParser.parsePurple("Clanmate received special loot from a raid: Twisted bow.", true));
	}

	@Test
	public void specialLootHeaderIsExact()
	{
		assertTrue(ChatParser.isSpecialLootHeader("Special loot:"));
		assertTrue(ChatParser.isSpecialLootHeader("  SPECIAL LOOT:  "));
		assertFalse(ChatParser.isSpecialLootHeader("Special loot: Alice - Rondache"));
		assertFalse(ChatParser.isSpecialLootHeader("Special loot"));
	}

	@Test
	public void coxLinesNeedARealPurple()
	{
		assertNull(ChatParser.parsePurple("Someone - Olmlet", true));
		assertNull(ChatParser.parsePurple("Someone - Twisted ancestral colour kit", true));
		assertNull(ChatParser.parsePurple(" - Twisted bow", true));
	}

	private static void assertCompletion(String message, Raid raid, int kc)
	{
		final ChatParser.Completion completion = ChatParser.parseCompletion(message);
		assertNotNull(message, completion);
		assertEquals(raid, completion.getRaid());
		assertEquals(kc, completion.getKc());
	}

	private static void assertMode(String message, RaidMode mode)
	{
		final ChatParser.Completion completion = ChatParser.parseCompletion(message);
		assertNotNull(message, completion);
		assertEquals(message, mode, completion.getMode());
	}
}
