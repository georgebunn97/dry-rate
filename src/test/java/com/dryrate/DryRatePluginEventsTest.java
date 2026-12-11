package com.dryrate;

import com.dryrate.data.PurpleDrop;
import com.dryrate.data.RaidRecord;
import com.google.gson.Gson;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.ObjectComposition;
import net.runelite.api.NPC;
import net.runelite.api.GameObject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MessageNode;
import net.runelite.api.GroundObject;
import net.runelite.api.Player;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatCommandManager;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.Text;
import org.junit.After;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Drives the whole plugin with the game events it listens for, against a mocked client and an in-memory config,
 * to check that real chat lines and chests end up as the right streaks, saves and chat messages.
 */
public class DryRatePluginEventsTest
{
	private static final String ME = "Me Myself";
	// TFA_VAULT_OWN_CHEST: 0 when the purple chest is yours, otherwise the number of your standard chest
	private static final int OWN_UNIQUE_CHEST = 0;
	private static final int OWN_STANDARD_CHEST = 3;
	private static final int TFA_FIRST_ROOM = 16471;
	private static final int TOA_WARDENS = 15184;
	private static final int TOA_TOMB = 14672;
	// Forms a ToB loot room chest takes, as seen by the local player; another raider's standard chest has no form
	private static final int TOB_PURPLE_YOURS = 32993;
	private static final int TOB_STANDARD_YOURS = 32992;
	private static final int TOB_PURPLE_OTHERS = 32991;
	private static final int TOB_STANDARD_OTHERS = -1;
	private static final int TFA_LOOT_ROOM = 16474;

	@Bind
	private final Client client = mock(Client.class);
	@Bind
	private final ClientThread clientThread = mock(ClientThread.class);
	@Bind
	private final ClientToolbar clientToolbar = mock(ClientToolbar.class);
	@Bind
	private final ChatMessageManager chatMessageManager = mock(ChatMessageManager.class);
	@Bind
	private final ChatCommandManager chatCommandManager = mock(ChatCommandManager.class);
	@Bind
	private final ItemManager itemManager = mock(ItemManager.class);
	@Bind
	private final DryRateConfig config = mock(DryRateConfig.class, CALLS_REAL_METHODS);
	@Bind
	private final ConfigManager configManager = mock(ConfigManager.class);
	@Bind
	private final Gson gson = new Gson();

	/**
	 * Config the plugin saved: "group.key" for global entries, "profile:group.key" for per-account ones.
	 */
	private final Map<String, String> savedConfig = new HashMap<>();
	private final List<String> chat = new ArrayList<>();
	private final List<Throwable> swingErrors = new ArrayList<>();
	private final AtomicInteger tick = new AtomicInteger(100);
	private String profile = "rsprofile.main";
	private int region = -1;

	private DryRatePlugin plugin;
	private BiConsumer<ChatMessage, String> dryCommand;
	private Thread.UncaughtExceptionHandler previousHandler;

	@Before
	public void setUp() throws Exception
	{
		previousHandler = Thread.getDefaultUncaughtExceptionHandler();
		Thread.setDefaultUncaughtExceptionHandler((t, e) -> swingErrors.add(e));

		final Player local = mock(Player.class);
		when(local.getName()).thenReturn(ME);
		when(client.getLocalPlayer()).thenReturn(local);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getTickCount()).thenAnswer(i -> tick.get());

		doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(clientThread).invokeLater(any(Runnable.class));

		when(itemManager.getImage(anyInt())).thenAnswer(i -> new AsyncBufferedImage(clientThread, 36, 32, BufferedImage.TYPE_INT_ARGB));

		doAnswer(i ->
		{
			final QueuedMessage message = i.getArgument(0);
			chat.add(Text.removeTags(message.getRuneLiteFormattedMessage()));
			return null;
		}).when(chatMessageManager).queue(any(QueuedMessage.class));

		when(configManager.getRSProfileKey()).thenAnswer(i -> profile);
		when(configManager.getRSProfileConfiguration(anyString(), anyString()))
			.thenAnswer(i -> savedConfig.get(profile + ":" + i.getArgument(0) + "." + i.getArgument(1)));
		doAnswer(i -> savedConfig.put(profile + ":" + i.getArgument(0) + "." + i.getArgument(1), String.valueOf((Object) i.getArgument(2))))
			.when(configManager).setRSProfileConfiguration(anyString(), anyString(), any(Object.class));
		when(configManager.getConfiguration(anyString(), anyString()))
			.thenAnswer(i -> savedConfig.get(i.getArgument(0) + "." + i.getArgument(1)));
		doAnswer(i -> savedConfig.put(i.getArgument(0) + "." + i.getArgument(1), String.valueOf((Object) i.getArgument(2))))
			.when(configManager).setConfiguration(anyString(), anyString(), any(Object.class));

		plugin = new DryRatePlugin();
		plugin.currentRegion = () -> region;
		final Injector injector = Guice.createInjector(BoundFieldModule.of(this));
		injector.injectMembers(plugin);
		final Field injectorField = Plugin.class.getDeclaredField("injector");
		injectorField.setAccessible(true);
		injectorField.set(plugin, injector);
	}

	@After
	public void tearDown() throws Exception
	{
		if (plugin != null)
		{
			plugin.shutDown();
		}
		flushSwing();
		Thread.setDefaultUncaughtExceptionHandler(previousHandler);
		assertTrue("Swing errors: " + swingErrors, swingErrors.isEmpty());
	}

	private void start() throws Exception
	{
		plugin.startUp();
		@SuppressWarnings("unchecked")
		final ArgumentCaptor<BiConsumer<ChatMessage, String>> captor = ArgumentCaptor.forClass(BiConsumer.class);
		verify(chatCommandManager).registerCommand(eq("!dry"), captor.capture());
		dryCommand = captor.getValue();
	}

	// ------------------------------------------------------------------ completions

	@Test
	public void completionsAreCountedSavedAndSummarised() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric count is: <col=ff0000>412</col>.");
		game("Your completed Chambers of Xeric count is: 413.");

		final RaidRecord cox = saved(Raid.COX);
		assertEquals(Integer.valueOf(412), cox.getStartKc());
		assertEquals(Integer.valueOf(413), cox.getLastKc());
		assertEquals(2, cox.getPersonalStreak());
		assertEquals(2, cox.getTeamStreak());

		assertTrue(chat.isEmpty());
		advanceTicks(4);
		assertEquals(1, chat.size());
		assertEquals("CoX dry streak - personal: 2, team: 2", chat.get(0));
	}

	@Test
	public void completionSummaryCanBeTurnedOff() throws Exception
	{
		doReturn(false).when(config).completionMessage();
		start();
		game("Your completed Chambers of Xeric count is: 5.");
		advanceTicks(10);
		assertTrue(chat.isEmpty());
		assertEquals(1, saved(Raid.COX).getCompletions());
	}

	@Test
	public void otherKillCountsAreIgnored() throws Exception
	{
		start();
		game("Your Zulrah kill count is: 300.");
		game("Your completed Chambers of Xeric practice count is: 3.");
		for (Raid raid : Raid.values())
		{
			assertNull(raid.toString(), saved(raid));
		}
	}

	@Test
	public void completionsOnlyCountFromTheGameItself() throws Exception
	{
		start();
		message(ChatMessageType.CLAN_MESSAGE, "", "Your completed Chambers of Xeric count is: 9.");
		message(ChatMessageType.PUBLICCHAT, "Troll", "Your completed Chambers of Xeric count is: 9.");
		assertNull(saved(Raid.COX));
	}

	@Test
	public void untrackedRaidsAreIgnored() throws Exception
	{
		doReturn(false).when(config).trackCox();
		doReturn(false).when(config).trackTob();
		doReturn(false).when(config).trackToa();
		doReturn(false).when(config).trackTfa();
		start();

		game("Your completed Chambers of Xeric count is: 5.");
		game("Someone found something special: Elder maul");
		tobRaid(5, TOB_PURPLE_YOURS, TOB_STANDARD_OTHERS);
		toaRaid(5, true, true);
		tfaRaid(5, true, OWN_UNIQUE_CHEST);

		for (Raid raid : Raid.values())
		{
			assertNull(raid.toString(), saved(raid));
		}
		assertTrue(chat.isEmpty());
	}

	// ------------------------------------------------------------------ purples

	@Test
	public void teammatePurpleResetsOnlyTheTeamStreak() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric count is: 50.");
		game("Your completed Chambers of Xeric count is: 51.");
		game("Bob found something special: Kodai insignia");

		final RaidRecord cox = saved(Raid.COX);
		assertEquals(2, cox.getPersonalStreak());
		assertEquals(0, cox.getTeamStreak());
		assertEquals(1, cox.getDrops().size());
		assertEquals("Bob", cox.getDrops().get(0).getReceiver());
		assertEquals(ItemID.KODAI_INSIGNIA, cox.getDrops().get(0).getItemId());
		assertEquals("CoX purple: Kodai insignia for Bob after 1 team dry. Your personal streak: 2", chat.get(0));

		// The purple message replaces the completion summary
		advanceTicks(10);
		assertEquals(1, chat.size());
	}

	@Test
	public void ownPurpleFromBroadcastAndChestIsCountedOnce() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric count is: 20.");
		game("Your completed Chambers of Xeric count is: 21.");
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "Special loot:");
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "<col=ef20ff>" + ME + " - Twisted bow</col>");
		chest(InventoryID.RAIDS_REWARDS, ItemID.TWISTED_BOW, ItemID.COINS);

		final RaidRecord cox = saved(Raid.COX);
		assertEquals(1, cox.getDrops().size());
		assertTrue(cox.getDrops().get(0).isMine());
		assertEquals(0, cox.getPersonalStreak());
		assertEquals(0, cox.getTeamStreak());
		assertEquals(1, cox.getDrops().get(0).getPersonalDryBefore());
		assertEquals(1, chat.size());
		assertEquals("CoX purple: Twisted bow in your name after 1 dry!", chat.get(0));
	}

	@Test
	public void coxSpecialLootLinesNeedTheHeader() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric count is: 138.");

		// A bare "Player - Item" line on its own is not trusted
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "Bob - Twisted bow");
		assertTrue(saved(Raid.COX).getDrops().isEmpty());

		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "<col=ef20ff>Special loot:</col>");
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "<col=ef20ff>" + ME + " - Kodai insignia</col>");
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "<col=ef20ff>Bob - Dragon claws</col>");

		final RaidRecord cox = saved(Raid.COX);
		assertEquals(2, cox.getDrops().size());
		assertTrue(cox.getDrops().get(0).isMine());
		assertEquals(ItemID.KODAI_INSIGNIA, cox.getDrops().get(0).getItemId());
		assertEquals("Bob", cox.getDrops().get(1).getReceiver());

		// Long after the header, a stray line is ignored again
		advanceTicks(5);
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "Carl - Elder maul");
		assertEquals(2, saved(Raid.COX).getDrops().size());
	}

	// ------------------------------------------------------------------ The Fractured Archive

	@Test
	public void tfaIsOnlyCountedInTheLootRoom() throws Exception
	{
		start();
		enterRegion(TFA_FIRST_ROOM);
		game("Your completed Fractured Archive count is: 8.");
		advanceTicks(10);
		// The completion message alone counts nothing and says nothing
		assertNull(saved(Raid.TFA));
		assertTrue(chat.isEmpty());

		ownChest(OWN_STANDARD_CHEST);
		enterRegion(TFA_LOOT_ROOM);
		lootRoomFlames(false);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS);

		final RaidRecord tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getCompletions());
		assertEquals(Integer.valueOf(8), tfa.getStartKc());
		assertEquals("TFA dry streak - personal: 1, team: 1", chat.get(chat.size() - 1));
	}

	@Test
	public void tfaCountsWithoutACompletionMessage() throws Exception
	{
		start();
		tfaRaid(null, false, OWN_STANDARD_CHEST);
		RaidRecord tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getCompletions());
		assertEquals(1, tfa.getPersonalStreak());
		assertNull(tfa.getStartKc());

		tfaRaid(41, false, OWN_STANDARD_CHEST);
		tfaRaid(null, false, OWN_STANDARD_CHEST);
		tfa = saved(Raid.TFA);
		assertEquals(3, tfa.getCompletions());
		assertEquals(Integer.valueOf(41), tfa.getStartKc());
		// The next count after the last one seen
		assertEquals(Integer.valueOf(42), tfa.getLastKc());
	}

	@Test
	public void tfaTeammatesPurpleResetsOnlyTheTeamStreak() throws Exception
	{
		start();
		tfaRaid(1, false, OWN_STANDARD_CHEST);
		tfaRaid(2, true, OWN_STANDARD_CHEST);

		final RaidRecord tfa = saved(Raid.TFA);
		assertEquals(2, tfa.getPersonalStreak());
		assertEquals(0, tfa.getTeamStreak());
		assertEquals(1, tfa.getDrops().size());
		assertFalse(tfa.getDrops().get(0).isMine());
		assertEquals("TFA purple: a purple for the team after 1 team dry. Your personal streak: 2", chat.get(chat.size() - 1));
	}

	@Test
	public void tfaYourPurpleIsKnownBeforeOpeningTheChest() throws Exception
	{
		start();
		tfaRaid(1, false, OWN_STANDARD_CHEST);
		tfaRaid(2, true, OWN_UNIQUE_CHEST);

		RaidRecord tfa = saved(Raid.TFA);
		assertEquals(0, tfa.getPersonalStreak());
		assertEquals(0, tfa.getTeamStreak());
		assertTrue(tfa.getDrops().get(0).isMine());
		assertFalse(tfa.getDrops().get(0).isKnownItem());
		assertEquals(1, tfa.getDrops().get(0).getPersonalDryBefore());
		assertEquals("TFA purple: a purple in your name after 1 dry!", chat.get(chat.size() - 1));

		// Opening the chest names it without counting it again
		chest(InventoryID.TFA_CHESTS, ItemID.RONDACHE);
		tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getDrops().size());
		assertEquals(ItemID.RONDACHE, tfa.getDrops().get(0).getItemId());
		assertEquals(1, tfa.getDrops().get(0).getPersonalDryBefore());
		assertEquals(0, tfa.getPersonalStreak());
	}

	@Test
	public void tfaBroadcastsNameTeammatesPurples() throws Exception
	{
		when(client.getVarcStrValue(VarClientID.TFA_CLIENT_NAME1)).thenReturn("Alice");
		start();
		tfaRaid(1, true, OWN_STANDARD_CHEST);
		message(ChatMessageType.CLAN_MESSAGE, "", "Special loot: Alice - Zorya's tome (uncharged)");

		final RaidRecord tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getDrops().size());
		assertEquals("Alice", tfa.getDrops().get(0).getReceiver());
		assertEquals(ItemID.ZORYAS_TOME_UNCHARGED, tfa.getDrops().get(0).getItemId());
	}

	@Test
	public void tfaBroadcastBeforeTheFlamesIsNotCountedTwice() throws Exception
	{
		when(client.getVarcStrValue(VarClientID.TFA_CLIENT_NAME0)).thenReturn("Alice");
		start();
		ownChest(OWN_STANDARD_CHEST);
		enterRegion(TFA_FIRST_ROOM);
		message(ChatMessageType.CLAN_MESSAGE, "", "Special loot: Alice - Obligator (uncharged)");
		enterRegion(TFA_LOOT_ROOM);
		lootRoomFlames(true);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS);

		final RaidRecord tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getDrops().size());
		assertEquals("Alice", tfa.getDrops().get(0).getReceiver());
		assertEquals("TFA purple: Obligator for Alice after 0 team dry. Your personal streak: 1", chat.get(chat.size() - 1));
	}

	@Test
	public void tfaIgnoresPurplesFromOutsideYourParty() throws Exception
	{
		start();
		tfaRaid(1, false, OWN_STANDARD_CHEST);
		message(ChatMessageType.CLAN_MESSAGE, "", "Special loot: Clanmate - Rondache");
		assertTrue(saved(Raid.TFA).getDrops().isEmpty());
		assertEquals(1, saved(Raid.TFA).getTeamStreak());
	}

	@Test
	public void tfaRaidThatNeverReachedTheLootRoomIsNotCounted() throws Exception
	{
		start();
		enterRegion(TFA_FIRST_ROOM);
		game("Your completed Fractured Archive count is: 1.");
		enterRegion(-1);
		advanceTicks(5);
		// Left without seeing the loot room; the next raid starts afresh
		tfaRaid(2, false, OWN_STANDARD_CHEST);

		final RaidRecord tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getCompletions());
		assertEquals(Integer.valueOf(2), tfa.getStartKc());
	}

	@Test
	public void tfaSpectatorsAreIgnored() throws Exception
	{
		when(client.getVarbitValue(VarbitID.TFA_CLIENT_SPECTATE_MODE)).thenReturn(2);
		start();
		tfaRaid(1, true, OWN_UNIQUE_CHEST);
		assertNull(saved(Raid.TFA));
		assertTrue(chat.isEmpty());
	}

	@Test
	public void tfaEachLootRoomVisitIsSettledOnce() throws Exception
	{
		start();
		ownChest(OWN_STANDARD_CHEST);
		enterRegion(TFA_LOOT_ROOM);
		lootRoomFlames(false);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS);
		// More flames during the same visit change nothing
		lootRoomFlames(true);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS + 5);

		final RaidRecord tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getCompletions());
		assertTrue(tfa.getDrops().isEmpty());
	}

	@Test
	public void tfaFlamesOutsideTheLootRoomAreIgnored() throws Exception
	{
		start();
		enterRegion(TFA_FIRST_ROOM);
		lootRoomFlames(true);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS);
		assertNull(saved(Raid.TFA));
	}

	@Test
	public void tfaLeavingBeforeItSettlesIsNotCounted() throws Exception
	{
		start();
		ownChest(OWN_STANDARD_CHEST);
		enterRegion(TFA_FIRST_ROOM);
		enterRegion(TFA_LOOT_ROOM);
		lootRoomFlames(false);
		enterRegion(-1);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS);
		assertNull(saved(Raid.TFA));

		enterRegion(TFA_LOOT_ROOM);
		lootRoomFlames(false);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS);
		assertEquals(1, saved(Raid.TFA).getCompletions());
	}

	@Test
	public void purpleMessagesCanBeTurnedOff() throws Exception
	{
		doReturn(false).when(config).purpleMessage();
		start();
		game("Your completed Chambers of Xeric count is: 1.");
		game("Bob found something special: Dragon claws");
		advanceTicks(10);
		assertEquals(1, saved(Raid.COX).getDrops().size());
		assertTrue(chat.toString(), chat.stream().noneMatch(m -> m.contains("purple")));
	}

	// ------------------------------------------------------------------ !dry

	@Test
	public void dryCommandShowsYourStreaks() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric count is: 412.");

		final MessageNode own = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(own, ChatMessageType.PUBLICCHAT, "<img=2>" + ME, "!drycox", null, 0), "!drycox");
		final ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
		verify(own).setRuneLiteFormatMessage(text.capture());
		assertEquals("CoX dry streak - personal: 1, team: 1 (tracking since KC 412)", Text.removeTags(text.getValue()));

		final MessageNode all = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(all, ChatMessageType.CLAN_CHAT, ME, "!dry", null, 0), "!dry");
		verify(all).setRuneLiteFormatMessage(text.capture());
		assertEquals("Dry streaks (personal/team) - CoX: 1/1 | ToB: none yet | ToA: none yet | TFA: none yet",
			Text.removeTags(text.getValue()));
	}

	@Test
	public void dryCommandCanHideTheStartKc() throws Exception
	{
		doReturn(false).when(config).showStartKc();
		start();
		game("Your completed Chambers of Xeric count is: 412.");

		assertEquals("CoX dry streak - personal: 1, team: 1", dry("!drycox"));
	}

	@Test
	public void dryCommandLeavesOtherPlayersAlone() throws Exception
	{
		start();
		final MessageNode theirs = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(theirs, ChatMessageType.PUBLICCHAT, "Someone Else", "!dry", null, 0), "!dry");
		verify(theirs, never()).setRuneLiteFormatMessage(anyString());
	}

	@Test
	public void dryCommandCanBeTurnedOff() throws Exception
	{
		doReturn(false).when(config).chatCommands();
		start();
		final MessageNode own = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(own, ChatMessageType.PUBLICCHAT, ME, "!dry", null, 0), "!dry");
		verify(own, never()).setRuneLiteFormatMessage(anyString());
	}

	// ------------------------------------------------------------------ saved data

	@Test
	public void eachAccountKeepsItsOwnStreaks() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric count is: 10.");

		profile = "rsprofile.alt";
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, profile));
		game("Your completed Chambers of Xeric count is: 900.");
		assertEquals(Integer.valueOf(900), saved(Raid.COX).getStartKc());

		profile = "rsprofile.main";
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, profile));
		game("Your completed Chambers of Xeric count is: 11.");
		final RaidRecord main = saved(Raid.COX);
		assertEquals(Integer.valueOf(10), main.getStartKc());
		assertEquals(2, main.getPersonalStreak());
	}

	@Test
	public void streaksSurviveARestart() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric count is: 30.");
		game("Your completed Chambers of Xeric count is: 31.");
		plugin.shutDown();

		plugin = new DryRatePlugin();
		plugin.currentRegion = () -> region;
		final Injector injector = Guice.createInjector(BoundFieldModule.of(this));
		injector.injectMembers(plugin);
		final Field injectorField = Plugin.class.getDeclaredField("injector");
		injectorField.setAccessible(true);
		injectorField.set(plugin, injector);
		plugin.startUp();

		game("Your completed Chambers of Xeric count is: 32.");
		final RaidRecord cox = saved(Raid.COX);
		assertEquals(Integer.valueOf(30), cox.getStartKc());
		assertEquals(3, cox.getPersonalStreak());
	}

	@Test
	public void version2StreaksAreImportedOnce() throws Exception
	{
		savedConfig.put("dryrate.data", "{\"COX\":{\"currentDryStreak\":38,\"totalCompletions\":38,\"totalUniques\":0,"
			+ "\"previousDryStreaks\":[],\"lastDropTime\":0}}");
		start();

		final RaidRecord cox = saved(Raid.COX);
		assertNotNull(cox);
		assertEquals(38, cox.getPersonalStreak());
		assertTrue(cox.isImported());
		assertEquals("true", savedConfig.get("dryrate.legacyImported"));
		assertTrue(chat.toString(), chat.get(0).contains("carried over"));

		game("Your completed Chambers of Xeric count is: 777.");
		assertEquals(39, saved(Raid.COX).getPersonalStreak());

		// Logging into another account doesn't import the same streaks again
		profile = "rsprofile.alt";
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, profile));
		assertNull(saved(Raid.COX));
	}

	// ------------------------------------------------------------------ CoX points

	@Test
	public void coxPointsAreReadFromTheGameAndSummarised() throws Exception
	{
		start();
		coxCompletion(200, 31_250);
		coxCompletion(201, 28_900);

		final RaidRecord cox = saved(Raid.COX);
		assertEquals(Integer.valueOf(200), cox.getPointsSinceKc());
		assertEquals(60_150, cox.getPersonalPointsDry());

		advanceTicks(4);
		assertEquals("CoX dry streak - personal: 2 (60,150 points), team: 2", chat.get(chat.size() - 1));
	}

	@Test
	public void coxPurpleShowsPointsDry() throws Exception
	{
		start();
		coxCompletion(200, 40_000);
		coxCompletion(201, 35_000);
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", "Special loot:");
		message(ChatMessageType.FRIENDSCHATNOTIFICATION, "", ME + " - Twisted bow");

		final RaidRecord cox = saved(Raid.COX);
		assertEquals(0, cox.getPersonalPointsDry());
		assertEquals(Long.valueOf(40_000), cox.getDrops().get(0).getPersonalPointsDryBefore());
		assertEquals("CoX purple: Twisted bow in your name after 1 dry (40,000 points)!", chat.get(chat.size() - 1));
	}

	@Test
	public void dryCoxCommandIncludesPoints() throws Exception
	{
		start();
		coxCompletion(500, 52_345);

		final MessageNode own = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(own, ChatMessageType.PUBLICCHAT, ME, "!drycox", null, 0), "!drycox");
		final ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
		verify(own).setRuneLiteFormatMessage(text.capture());
		assertEquals("CoX dry streak - personal: 1, team: 1, personal points: 52,345 (tracking since KC 500)",
			Text.removeTags(text.getValue()));
	}

	@Test
	public void otherRaidsDontReadCoxPoints() throws Exception
	{
		when(client.getVarpValue(VarPlayerID.RAIDS_PLAYERSCORE)).thenReturn(99_999);
		start();
		toaRaid(10, false, false);
		assertFalse(saved(Raid.TOA).isTrackingPoints());
		assertEquals("ToA dry streak - personal: 1, team: 1", chat.get(chat.size() - 1));
	}

	// ------------------------------------------------------------------ Theatre of Blood

	@Test
	public void tobIsSettledOnceEveryRaidersChestIsSeen() throws Exception
	{
		start();
		tobParty(ME, "Alice", "Bob");
		game("Your completed Theatre of Blood count is: 412.");
		advanceTicks(10);
		// The completion message alone counts nothing and says nothing
		assertNull(saved(Raid.TOB));
		assertTrue(chat.isEmpty());

		tobChest(0, TOB_STANDARD_YOURS);
		tobChest(1, TOB_STANDARD_OTHERS);
		assertNull(saved(Raid.TOB));
		tobChest(2, TOB_STANDARD_OTHERS);

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(1, tob.getCompletions());
		assertEquals(Integer.valueOf(412), tob.getStartKc());
		assertEquals("ToB dry streak - personal: 1, team: 1", chat.get(chat.size() - 1));
	}

	@Test
	public void tobYourPurpleChest() throws Exception
	{
		start();
		tobRaid(1, TOB_STANDARD_YOURS, TOB_STANDARD_OTHERS);
		tobRaid(2, TOB_PURPLE_YOURS, TOB_STANDARD_OTHERS);

		RaidRecord tob = saved(Raid.TOB);
		assertEquals(0, tob.getPersonalStreak());
		assertEquals(0, tob.getTeamStreak());
		assertTrue(tob.getDrops().get(0).isMine());
		assertEquals(1, tob.getDrops().get(0).getPersonalDryBefore());
		assertEquals("ToB purple: a purple in your name after 1 dry!", chat.get(chat.size() - 1));
	}

	@Test
	public void tobRewardChestNamesYourPurple() throws Exception
	{
		start();
		tobParty(ME, "Alice");
		tobChest(0, TOB_PURPLE_YOURS);
		tobChest(1, TOB_STANDARD_OTHERS);
		chest(InventoryID.TOB_CHESTS, ItemID.SCYTHE_OF_VITUR_UNCHARGED);

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(1, tob.getDrops().size());
		assertEquals(ItemID.SCYTHE_OF_VITUR_UNCHARGED, tob.getDrops().get(0).getItemId());
		assertTrue(tob.getDrops().get(0).isMine());
	}

	@Test
	public void tobTeammatesPurpleChest() throws Exception
	{
		start();
		tobRaid(1, TOB_STANDARD_YOURS, TOB_STANDARD_OTHERS, TOB_STANDARD_OTHERS);
		tobParty(ME, "Alice", "Bob");
		tobChest(0, TOB_STANDARD_YOURS);
		tobChest(1, TOB_PURPLE_OTHERS);
		tobChest(2, TOB_STANDARD_OTHERS);

		RaidRecord tob = saved(Raid.TOB);
		assertEquals(2, tob.getPersonalStreak());
		assertEquals(0, tob.getTeamStreak());
		assertFalse(tob.getDrops().get(0).isMine());
		assertEquals("ToB purple: a purple for the team after 1 team dry. Your personal streak: 2", chat.get(chat.size() - 1));

		// The game's broadcast names it, but only for someone in the party
		game("Carl found something special: Justiciar faceguard");
		game("Alice found something special: Ghrazi rapier");
		tob = saved(Raid.TOB);
		assertEquals(1, tob.getDrops().size());
		assertEquals("Alice", tob.getDrops().get(0).getReceiver());
		assertEquals(ItemID.GHRAZI_RAPIER, tob.getDrops().get(0).getItemId());
	}

	@Test
	public void tobHardModeDoesntSetTheNormalModeStart() throws Exception
	{
		start();
		tobRaidWith("Your completed Theatre of Blood: Hard Mode count is: 26.", TOB_STANDARD_YOURS);
		tobRaidWith("Your completed Theatre of Blood count is: 451.", TOB_STANDARD_YOURS);
		tobRaidWith("Your completed Theatre of Blood: Hard Mode count is: 27.", TOB_PURPLE_YOURS);

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(Arrays.asList("KC 451", "HM 26"), tob.startKcLabels());
		assertEquals(3, tob.getCompletions());
		assertEquals(0, tob.getPersonalStreak());
		final PurpleDrop drop = tob.getDrops().get(0);
		assertEquals(27, drop.getKc());
		assertEquals(RaidMode.HARD, drop.getMode());
		assertEquals("ToB dry streak - personal: 0, team: 0 (tracking since KC 451, HM 26)", dry("!drytob"));
	}

	@Test
	public void coxAndToaModesKeepTheirOwnCounts() throws Exception
	{
		start();
		game("Your completed Chambers of Xeric Challenge Mode count is: 57.");
		tick.addAndGet(1000);
		game("Your completed Chambers of Xeric count is: 900.");
		assertEquals(Arrays.asList("KC 900", "CM 57"), saved(Raid.COX).startKcLabels());

		enterRegion(TOA_WARDENS);
		game("Your completed Tombs of Amascut: Expert Mode count is: 120.");
		toaTomb(false, false);
		enterRegion(-1);
		toaRaid(300, false, false);
		assertEquals(Arrays.asList("KC 300", "Expert 120"), saved(Raid.TOA).startKcLabels());
	}

	@Test
	public void savesFromBeforeModesKeepEverything() throws Exception
	{
		// Exactly what the previous release saved after a Hard Mode raid, with a purple already logged
		savedConfig.put(profile + ":dryrate.record_TOB", "{\"formatVersion\":1,\"startKc\":26,\"trackingSince\":1764000000000,"
			+ "\"lastKc\":26,\"completions\":4,\"personalStreak\":3,\"teamStreak\":2,\"longestPersonalStreak\":3,"
			+ "\"longestTeamStreak\":2,\"drops\":[{\"itemId\":22486,\"receiver\":\"Alice\",\"mine\":false,\"kc\":24,"
			+ "\"teamDryBefore\":1,\"personalDryBefore\":0,\"timestamp\":1764100000000}],\"imported\":false}");
		start();
		assertEquals("ToB dry streak - personal: 3, team: 2 (tracking since KC 26)", dry("!drytob"));

		tobRaidWith("Your completed Theatre of Blood count is: 451.", TOB_STANDARD_YOURS);

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(5, tob.getCompletions());
		assertEquals(4, tob.getPersonalStreak());
		assertEquals(3, tob.getTeamStreak());
		assertEquals(1764000000000L, tob.getTrackingSince());
		assertEquals(Integer.valueOf(26), tob.getStartKc());
		assertEquals(1, tob.getDrops().size());
		assertEquals("Alice", tob.getDrops().get(0).getReceiver());
		assertEquals(24, tob.getDrops().get(0).getKc());
		assertNull(tob.getDrops().get(0).getMode());
		assertEquals("ToB dry streak - personal: 4, team: 3 (tracking since KC 451)", dry("!drytob"));
	}

	@Test
	public void tobCountsWithoutACompletionMessage() throws Exception
	{
		start();
		tobRaid(null, TOB_STANDARD_YOURS);
		tobRaid(80, TOB_STANDARD_YOURS);
		tobRaid(null, TOB_STANDARD_YOURS);

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(3, tob.getCompletions());
		assertEquals(Integer.valueOf(80), tob.getStartKc());
		assertEquals(Integer.valueOf(81), tob.getLastKc());
	}

	@Test
	public void tobChestsSeenAgainInTheSameRaidDontCount() throws Exception
	{
		start();
		tobParty(ME, "Alice");
		tobChest(0, TOB_STANDARD_YOURS);
		tobChest(1, TOB_STANDARD_OTHERS);
		// Walking back in reloads the chests
		tobChest(0, TOB_STANDARD_YOURS);
		tobChest(1, TOB_PURPLE_OTHERS);
		advanceTicks(3);
		assertEquals(1, saved(Raid.TOB).getCompletions());
		assertTrue(saved(Raid.TOB).getDrops().isEmpty());
	}

	@Test
	public void tobEntryModeIsNotCounted() throws Exception
	{
		start();
		tobParty(ME, "Alice");
		final NPC verzik = mock(NPC.class);
		when(verzik.getId()).thenReturn(NpcID.VERZIK_PHASE3_STORY);
		plugin.onNpcSpawned(new NpcSpawned(verzik));
		tobChest(0, TOB_STANDARD_YOURS);
		tobChest(1, TOB_STANDARD_OTHERS);
		assertNull(saved(Raid.TOB));
	}

	@Test
	public void tobChestsOutsideYourRaidAreIgnored() throws Exception
	{
		start();
		// You're not one of the raiders, e.g. a party you aren't in
		tobParty("Alice", "Bob");
		tobChest(0, TOB_PURPLE_OTHERS);
		tobChest(1, TOB_STANDARD_OTHERS);
		assertNull(saved(Raid.TOB));
	}

	@Test
	public void tobCountFromAnAbandonedRaidDoesntLabelTheNext() throws Exception
	{
		start();
		tobParty(ME, "Alice");
		game("Your completed Theatre of Blood count is: 50.");
		// Left before the loot room
		leaveTob();
		tobRaid(null, TOB_STANDARD_YOURS, TOB_STANDARD_OTHERS);

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(1, tob.getCompletions());
		assertNull(tob.getStartKc());
	}

	@Test
	public void tobEntryModeCountDoesntLabelARaid() throws Exception
	{
		start();
		tobParty(ME);
		game("Your completed Theatre of Blood: Entry Mode count is: 3.");
		tobChest(0, TOB_STANDARD_YOURS);
		assertNull(saved(Raid.TOB).getStartKc());
	}

	@Test
	public void eachLootRoomRaidOnlyCountsItsOwnResult() throws Exception
	{
		start();
		tobRaid(1, TOB_PURPLE_YOURS);
		toaRaid(1, false, false);
		tfaRaid(1, false, OWN_STANDARD_CHEST);

		assertEquals(0, saved(Raid.TOB).getPersonalStreak());
		assertEquals(1, saved(Raid.TOA).getPersonalStreak());
		assertEquals(1, saved(Raid.TFA).getPersonalStreak());
		assertNull(saved(Raid.COX));
	}

	// ------------------------------------------------------------------ Tombs of Amascut

	@Test
	public void toaIsOnlyCountedInTheTomb() throws Exception
	{
		start();
		enterRegion(TOA_WARDENS);
		game("Your completed Tombs of Amascut: Expert Mode count is: 57.");
		advanceTicks(10);
		// The completion message alone counts nothing and says nothing
		assertNull(saved(Raid.TOA));
		assertTrue(chat.isEmpty());

		toaTomb(false, false);
		final RaidRecord toa = saved(Raid.TOA);
		assertEquals(1, toa.getCompletions());
		assertEquals(Integer.valueOf(57), toa.getStartKc());
		assertEquals("ToA dry streak - personal: 1, team: 1", chat.get(chat.size() - 1));
	}

	@Test
	public void toaYourPurpleSarcophagus() throws Exception
	{
		start();
		toaRaid(1, false, false);
		toaRaid(2, true, true);

		RaidRecord toa = saved(Raid.TOA);
		assertEquals(0, toa.getPersonalStreak());
		assertEquals(0, toa.getTeamStreak());
		assertTrue(toa.getDrops().get(0).isMine());
		assertEquals(1, toa.getDrops().get(0).getPersonalDryBefore());
		assertEquals("ToA purple: a purple in your name after 1 dry!", chat.get(chat.size() - 1));

		// Opening the sarcophagus names it
		chest(InventoryID.TOA_CHESTS, ItemID.OSMUMTENS_FANG);
		toa = saved(Raid.TOA);
		assertEquals(1, toa.getDrops().size());
		assertEquals(ItemID.OSMUMTENS_FANG, toa.getDrops().get(0).getItemId());
	}

	@Test
	public void toaTeammatesPurpleSarcophagus() throws Exception
	{
		start();
		toaRaid(1, false, false);
		toaRaid(2, true, false);

		RaidRecord toa = saved(Raid.TOA);
		assertEquals(2, toa.getPersonalStreak());
		assertEquals(0, toa.getTeamStreak());
		assertFalse(toa.getDrops().get(0).isMine());
		assertEquals("ToA purple: a purple for the team after 1 team dry. Your personal streak: 2", chat.get(chat.size() - 1));

		// The in-raid broadcast names it; a clan broadcast of someone else's drop doesn't
		enterRegion(TOA_TOMB);
		message(ChatMessageType.CLAN_MESSAGE, "", "Clanmate found something special: Masori body");
		game("Alice found something special: Lightbearer");
		toa = saved(Raid.TOA);
		assertEquals(1, toa.getDrops().size());
		assertEquals("Alice", toa.getDrops().get(0).getReceiver());
		assertEquals(ItemID.LIGHTBEARER, toa.getDrops().get(0).getItemId());
	}

	@Test
	public void toaCountsWithoutACompletionMessage() throws Exception
	{
		start();
		toaRaid(null, false, false);
		toaRaid(300, false, false);
		toaRaid(null, false, false);

		final RaidRecord toa = saved(Raid.TOA);
		assertEquals(3, toa.getCompletions());
		assertEquals(Integer.valueOf(300), toa.getStartKc());
		assertEquals(Integer.valueOf(301), toa.getLastKc());
	}

	@Test
	public void toaTombIsSettledOncePerRaid() throws Exception
	{
		start();
		toaRaid(1, false, false);
		// Logging back in inside the Tomb, or the area reloading, doesn't count it again
		enterRegion(-1);
		toaTomb(true, false);
		assertEquals(1, saved(Raid.TOA).getCompletions());
		assertTrue(saved(Raid.TOA).getDrops().isEmpty());
	}

	@Test
	public void toaTombWithoutARaidIsIgnored() throws Exception
	{
		start();
		toaTomb(true, true);
		assertNull(saved(Raid.TOA));
	}

	// ------------------------------------------------------------------ helpers

	private void coxCompletion(int kc, int personalPoints)
	{
		when(client.getVarpValue(VarPlayerID.RAIDS_PLAYERSCORE)).thenReturn(personalPoints);
		game("Your completed Chambers of Xeric count is: " + kc + ".");
		// Raids are at least several minutes apart, so each completion is its own raid
		tick.addAndGet(1000);
		plugin.onGameTick(new GameTick());
	}

	private void toaRaid(Integer kc, boolean purple, boolean yours)
	{
		enterRegion(TOA_WARDENS);
		if (kc != null)
		{
			game("Your completed Tombs of Amascut count is: " + kc + ".");
		}
		toaTomb(purple, yours);
		enterRegion(-1);
	}

	/**
	 * Walks into the Tomb with its sarcophagus and chests set up: everyone but the purple's owner has a chest.
	 */
	private void toaTomb(boolean purple, boolean yours)
	{
		when(client.getVarbitValue(VarbitID.TOA_VAULT_SARCOPHAGUS)).thenReturn(purple ? 3 : 2);
		// A chest showing a key means you have a standard chest, so a purple isn't yours
		when(client.getVarbitValue(VarbitID.TOA_VAULT_CHEST_0)).thenReturn(yours ? 0 : 2);
		when(client.getVarbitValue(VarbitID.TOA_VAULT_CHEST_1)).thenReturn(0);
		when(client.getVarbitValue(VarbitID.TOA_VAULT_CHEST_2)).thenReturn(0);
		enterRegion(TOA_TOMB);
		advanceTicks(1);
	}

	private void tobRaid(Integer kc, int... chestForms)
	{
		tobRaidWith(kc == null ? null : "Your completed Theatre of Blood count is: " + kc + ".", chestForms);
	}

	private void tobRaidWith(String completionMessage, int... chestForms)
	{
		final String[] party = new String[chestForms.length];
		party[0] = ME;
		for (int i = 1; i < party.length; i++)
		{
			party[i] = "Raider " + i;
		}
		tobParty(party);
		if (completionMessage != null)
		{
			game(completionMessage);
		}
		for (int i = 0; i < chestForms.length; i++)
		{
			tobChest(i, chestForms[i]);
		}
		leaveTob();
	}

	/**
	 * Puts the player inside the Theatre with this party; the first names fill the first slots.
	 */
	private void tobParty(String... names)
	{
		when(client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(2);
		for (int i = 0; i < 5; i++)
		{
			when(client.getVarcStrValue(VarClientID.TOB_CLIENT_NAME0 + i)).thenReturn(i < names.length ? names[i] : "");
			when(client.getVarbitValue(VarbitID.TOB_CLIENT_P0 + i)).thenReturn(i < names.length ? 30 : 0);
		}
		advanceTicks(1);
	}

	private void leaveTob()
	{
		when(client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(1);
		advanceTicks(1);
	}

	/**
	 * A loot room chest appearing, showing the given form (or its plain object when nobody's form applies).
	 */
	private void tobChest(int slot, int form)
	{
		final int objectId = 33086 + slot;
		final ObjectComposition definition = mock(ObjectComposition.class);
		if (form != TOB_STANDARD_OTHERS)
		{
			final ObjectComposition current = mock(ObjectComposition.class);
			when(current.getId()).thenReturn(form);
			when(definition.getImpostor()).thenReturn(current);
		}
		when(client.getObjectDefinition(objectId)).thenReturn(definition);

		final GameObject chest = mock(GameObject.class);
		when(chest.getId()).thenReturn(objectId);
		final GameObjectSpawned spawned = new GameObjectSpawned();
		spawned.setGameObject(chest);
		plugin.onGameObjectSpawned(spawned);
	}

	private void tfaRaid(Integer kc, boolean purpleFlames, int ownChest)
	{
		ownChest(ownChest);
		enterRegion(TFA_FIRST_ROOM);
		advanceTicks(20);
		if (kc != null)
		{
			game("Your completed Fractured Archive count is: " + kc + ".");
		}
		enterRegion(TFA_LOOT_ROOM);
		lootRoomFlames(purpleFlames);
		advanceTicks(DryRatePlugin.TFA_RESOLVE_TICKS);
		enterRegion(-1);
		advanceTicks(1);
	}

	private void ownChest(int value)
	{
		when(client.getVarbitValue(VarbitID.TFA_VAULT_OWN_CHEST)).thenReturn(value);
	}

	private void enterRegion(int newRegion)
	{
		region = newRegion;
		advanceTicks(1);
	}

	private void lootRoomFlames(boolean purple)
	{
		// Several braziers light together
		for (int i = 0; i < 4; i++)
		{
			final GroundObject flame = mock(GroundObject.class);
			when(flame.getId()).thenReturn(purple ? ObjectID.TFA_BRAZIER_GUTHIXLOOT01_FIRE02 : ObjectID.TFA_BRAZIER_GUTHIXLOOT01_FIRE01);
			final GroundObjectSpawned spawned = new GroundObjectSpawned();
			spawned.setGroundObject(flame);
			plugin.onGroundObjectSpawned(spawned);
		}
	}

	private void game(String message)
	{
		message(ChatMessageType.GAMEMESSAGE, "", message);
	}

	private void message(ChatMessageType type, String name, String message)
	{
		plugin.onChatMessage(new ChatMessage(mock(MessageNode.class), type, name, message, null, 0));
	}

	private void chest(int inventoryId, int... itemIds)
	{
		final Item[] items = new Item[itemIds.length];
		for (int i = 0; i < itemIds.length; i++)
		{
			items[i] = new Item(itemIds[i], 1);
		}
		final ItemContainer container = mock(ItemContainer.class);
		when(container.getItems()).thenReturn(items);
		plugin.onItemContainerChanged(new ItemContainerChanged(inventoryId, container));
	}

	private void advanceTicks(int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			tick.incrementAndGet();
			plugin.onGameTick(new GameTick());
		}
	}

	/**
	 * The local player's own !dry command, as it reads once the plugin has replaced it.
	 */
	private String dry(String command)
	{
		final MessageNode node = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(node, ChatMessageType.PUBLICCHAT, ME, command, null, 0), command);
		final ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
		verify(node).setRuneLiteFormatMessage(text.capture());
		return Text.removeTags(text.getValue());
	}

	private RaidRecord saved(Raid raid)
	{
		final String json = savedConfig.get(profile + ":dryrate.record_" + raid.name());
		return json == null ? null : gson.fromJson(json, RaidRecord.class);
	}

	private static void flushSwing() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
		});
	}
}
