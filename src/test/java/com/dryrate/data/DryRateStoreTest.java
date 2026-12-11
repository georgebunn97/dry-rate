package com.dryrate.data;

import com.dryrate.DryRateConfig;
import com.dryrate.Raid;
import com.dryrate.RaidMode;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import net.runelite.client.config.ConfigManager;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Guards the saved data format. If one of these tests fails after a change, that change would make existing users'
 * saved streaks unreadable: rename things back, or bump {@link RaidRecord#FORMAT_VERSION} and convert old saves.
 */
public class DryRateStoreTest
{
	/**
	 * Exactly what version 3.0 wrote to dryrate.record_TOB. Must always load.
	 */
	private static final String SAVED_BY_3_0 = "{\"startKc\":412,\"trackingSince\":1764000000000,\"lastKc\":440,"
		+ "\"completions\":29,\"personalStreak\":17,\"teamStreak\":3,\"longestPersonalStreak\":25,\"longestTeamStreak\":11,"
		+ "\"drops\":[{\"itemId\":22486,\"receiver\":\"Teammate\",\"mine\":false,\"kc\":437,\"teamDryBefore\":11,"
		+ "\"personalDryBefore\":0,\"timestamp\":1764100000000},"
		+ "{\"itemId\":-1,\"mine\":false,\"kc\":438,\"teamDryBefore\":0,\"personalDryBefore\":0,\"timestamp\":1764200000000}]}";

	private ConfigManager configManager;
	private DryRateStore store;

	@Before
	public void setUp()
	{
		configManager = mock(ConfigManager.class);
		when(configManager.getRSProfileKey()).thenReturn("rsprofile.abc");
		store = new DryRateStore(configManager, new Gson());
	}

	@Test
	public void storageKeysNeverChange()
	{
		assertEquals("dryrate", DryRateConfig.GROUP);
		assertEquals("record_COX", DryRateStore.key(Raid.COX));
		assertEquals("record_TOB", DryRateStore.key(Raid.TOB));
		assertEquals("record_TOA", DryRateStore.key(Raid.TOA));
		assertEquals("record_TFA", DryRateStore.key(Raid.TFA));
		assertEquals("data", DryRateStore.LEGACY_KEY);
		assertEquals("legacyImported", DryRateStore.LEGACY_IMPORTED_KEY);
	}

	@Test
	public void readsVersion3_0Saves()
	{
		final RaidRecord record = store.decode(SAVED_BY_3_0);
		assertNotNull(record);
		assertEquals(1, record.getFormatVersion());
		assertEquals(Integer.valueOf(412), record.getStartKc());
		assertEquals(1764000000000L, record.getTrackingSince());
		assertEquals(Integer.valueOf(440), record.getLastKc());
		assertEquals(29, record.getCompletions());
		assertEquals(17, record.getPersonalStreak());
		assertEquals(3, record.getTeamStreak());
		assertEquals(25, record.getLongestPersonalStreak());
		assertEquals(11, record.getLongestTeamStreak());
		assertFalse(record.isImported());
		// Saves from before points tracking load with no points tracked
		assertFalse(record.isTrackingPoints());
		assertEquals(0, record.getPersonalPointsDry());
		assertNull(record.getDrops().get(0).getPersonalPointsDryBefore());

		assertEquals(2, record.getDrops().size());
		final PurpleDrop rapier = record.getDrops().get(0);
		assertEquals(22486, rapier.getItemId());
		assertEquals("Teammate", rapier.getReceiver());
		assertFalse(rapier.isMine());
		assertEquals(437, rapier.getKc());
		assertEquals(11, rapier.getTeamDryBefore());
		assertEquals(1764100000000L, rapier.getTimestamp());

		final PurpleDrop unknown = record.getDrops().get(1);
		assertFalse(unknown.isKnownItem());
		assertNull(unknown.getReceiver());
	}

	@Test
	public void savedFieldNamesNeverChange()
	{
		final RaidRecord record = store.decode(SAVED_BY_3_0);
		record.setImported(true);

		record.setPointsSinceKc(420);
		record.setPointsSinceMode(RaidMode.NORMAL);
		record.recordModeKc(RaidMode.HARD, 26);
		record.getDrops().get(0).setPersonalPointsDryBefore(123_456L);
		record.getDrops().get(0).setMode(RaidMode.HARD);
		final JsonObject json = new JsonParser().parse(store.encode(record)).getAsJsonObject();

		// Fields can be added (append them here); existing ones must never be renamed or removed
		assertEquals(set("formatVersion", "startKc", "trackingSince", "lastKc", "completions", "personalStreak",
			"teamStreak", "longestPersonalStreak", "longestTeamStreak", "drops", "imported",
			"pointsSinceKc", "personalPointsDry", "longestPersonalPointsDry", "totalPersonalPoints",
			"modeKcs", "pointsSinceMode"), json.keySet());
		assertEquals(set("itemId", "receiver", "mine", "kc", "teamDryBefore", "personalDryBefore", "timestamp",
			"personalPointsDryBefore", "mode"), json.getAsJsonArray("drops").get(0).getAsJsonObject().keySet());
		assertEquals(set("startKc", "lastKc"), json.getAsJsonObject("modeKcs").getAsJsonObject("HARD").keySet());
		assertEquals("HARD", json.getAsJsonArray("drops").get(0).getAsJsonObject().get("mode").getAsString());
		assertEquals("NORMAL", json.get("pointsSinceMode").getAsString());
		assertEquals(RaidRecord.FORMAT_VERSION, json.get("formatVersion").getAsInt());
	}

	@Test
	public void modeNamesNeverChange()
	{
		// Saved as mode names in modeKcs, pointsSinceMode and each drop's mode
		assertEquals(set("NORMAL", "ENTRY", "HARD", "CHALLENGE", "EXPERT"),
			set(Arrays.stream(RaidMode.values()).map(Enum::name).toArray(String[]::new)));
	}

	@Test
	public void savesFromBeforeModesLoadWithNoModes()
	{
		final RaidRecord record = store.decode(SAVED_BY_3_0);
		assertTrue(record.getModeKcs().isEmpty());
		assertNull(record.getPointsSinceMode());
		assertNull(record.getDrops().get(0).getMode());
		// The single count saved then is still shown until each mode has its own
		assertEquals(Arrays.asList("KC 412"), record.startKcLabels());
	}

	@Test
	public void savesWithModesRoundTrip()
	{
		final RaidRecord original = store.decode(SAVED_BY_3_0);
		original.recordModeKc(RaidMode.NORMAL, 441);
		original.recordModeKc(RaidMode.HARD, 26);
		original.recordModeKc(RaidMode.HARD, 27);
		original.getDrops().get(0).setMode(RaidMode.HARD);
		original.setPointsSinceMode(RaidMode.HARD);

		final RaidRecord copy = store.decode(store.encode(original));
		assertEquals(original, copy);
		assertEquals(new ModeKc(26, 27), copy.modeKc(RaidMode.HARD));
		assertEquals(Arrays.asList("KC 441", "HM 26"), copy.startKcLabels());
	}

	@Test
	public void modesFromANewerVersionDontBreakLoading()
	{
		// A mode this version doesn't know is skipped rather than making the whole save unreadable
		final RaidRecord record = store.decode("{\"startKc\":5,\"completions\":3,\"pointsSinceMode\":\"MYTHIC\","
			+ "\"modeKcs\":{\"MYTHIC\":{\"startKc\":1,\"lastKc\":2},\"NORMAL\":{\"startKc\":5,\"lastKc\":7}},"
			+ "\"drops\":[{\"itemId\":1,\"kc\":2,\"mode\":\"MYTHIC\"}]}");
		assertNotNull(record);
		assertEquals(3, record.getCompletions());
		assertNull(record.getPointsSinceMode());
		assertNull(record.getDrops().get(0).getMode());
		assertEquals(Arrays.asList("KC 5"), record.startKcLabels());
	}

	@Test
	public void saveThenLoadGivesTheSameRecord()
	{
		final RaidRecord original = store.decode(SAVED_BY_3_0);
		final RaidRecord copy = store.decode(store.encode(original));
		assertEquals(original, copy);
	}

	@Test
	public void loadsEveryRaidFromItsOwnKey()
	{
		when(configManager.getRSProfileConfiguration("dryrate", "record_TOB")).thenReturn(SAVED_BY_3_0);
		when(configManager.getRSProfileConfiguration("dryrate", "record_COX")).thenReturn("{\"startKc\":5,\"completions\":1}");

		final Map<Raid, RaidRecord> records = store.load();
		assertEquals(set(Raid.TOB, Raid.COX), records.keySet());
		assertEquals(17, records.get(Raid.TOB).getPersonalStreak());
		assertEquals(Integer.valueOf(5), records.get(Raid.COX).getStartKc());
		verify(configManager, never()).setRSProfileConfiguration(anyString(), anyString(), anyString());
	}

	@Test
	public void unreadableSavesAreBackedUpNotLost()
	{
		final String broken = "{\"startKc\":412,\"personalStreak\":[1,2]}";
		when(configManager.getRSProfileConfiguration("dryrate", "record_TOA")).thenReturn(broken);

		final Map<Raid, RaidRecord> records = store.load();
		assertFalse(records.containsKey(Raid.TOA));
		verify(configManager).setRSProfileConfiguration(eq("dryrate"), startsWith("backup_TOA_"), eq(broken));
	}

	@Test
	public void savesNothingWithoutAProfile()
	{
		when(configManager.getRSProfileKey()).thenReturn(null);
		store.save(Raid.TOB, new RaidRecord());
		verify(configManager, never()).setRSProfileConfiguration(anyString(), anyString(), anyString());
	}

	@Test
	public void savesToTheRaidsKey()
	{
		store.save(Raid.TFA, new RaidRecord());
		verify(configManager).setRSProfileConfiguration(eq("dryrate"), eq("record_TFA"), startsWith("{\"formatVersion\":1"));
	}

	@Test
	public void legacyDataIsOnlyImportedOnce()
	{
		when(configManager.getConfiguration("dryrate", "data")).thenReturn(
			"{\"TOB\":{\"currentDryStreak\":38,\"totalCompletions\":38,\"totalUniques\":0,\"previousDryStreaks\":[],\"lastDropTime\":0}}");
		final Map<String, LegacyImport.LegacyData> legacy = store.loadLegacy();
		assertNotNull(legacy);
		assertEquals(38, legacy.get("TOB").getCurrentDryStreak());

		store.markLegacyImported();
		verify(configManager).setConfiguration("dryrate", "legacyImported", true);

		when(configManager.getConfiguration("dryrate", "legacyImported")).thenReturn("true");
		assertNull(store.loadLegacy());
	}

	@Test
	public void unreadableLegacyDataIsSkipped()
	{
		when(configManager.getConfiguration("dryrate", "data")).thenReturn("not json at all {");
		assertNull(store.loadLegacy());
	}

	@SafeVarargs
	private static <T> Set<T> set(T... values)
	{
		return new HashSet<>(Arrays.asList(values));
	}
}
