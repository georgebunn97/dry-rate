package com.dryrate;

import com.dryrate.data.RaidRecord;
import com.google.gson.Gson;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MessageNode;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.NpcID;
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
		game("Your completed Theatre of Blood count is: <col=ff0000>412</col>.");
		game("Your completed Theatre of Blood count is: 413.");

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(Integer.valueOf(412), tob.getStartKc());
		assertEquals(Integer.valueOf(413), tob.getLastKc());
		assertEquals(2, tob.getPersonalStreak());
		assertEquals(2, tob.getTeamStreak());

		assertTrue(chat.isEmpty());
		advanceTicks(4);
		assertEquals(1, chat.size());
		assertEquals("ToB dry streak - personal: 2, team: 2", chat.get(0));
	}

	@Test
	public void completionSummaryCanBeTurnedOff() throws Exception
	{
		doReturn(false).when(config).completionMessage();
		start();
		game("Your completed Tombs of Amascut count is: 5.");
		advanceTicks(10);
		assertTrue(chat.isEmpty());
		assertEquals(1, saved(Raid.TOA).getCompletions());
	}

	@Test
	public void entryModeAndOtherCountsAreIgnored() throws Exception
	{
		start();
		game("Your completed Theatre of Blood: Entry Mode count is: 3.");
		game("Your Zulrah kill count is: 300.");
		assertNull(saved(Raid.TOB));
	}

	@Test
	public void completionsOnlyCountFromTheGameItself() throws Exception
	{
		start();
		message(ChatMessageType.CLAN_MESSAGE, "", "Your completed Theatre of Blood count is: 9.");
		message(ChatMessageType.PUBLICCHAT, "Troll", "Your completed Theatre of Blood count is: 9.");
		assertNull(saved(Raid.TOB));
	}

	@Test
	public void untrackedRaidsAreIgnored() throws Exception
	{
		doReturn(false).when(config).trackToa();
		start();
		game("Your completed Tombs of Amascut count is: 5.");
		game("Someone found something special: Osmumten's fang");
		assertNull(saved(Raid.TOA));
	}

	// ------------------------------------------------------------------ purples

	@Test
	public void teammatePurpleResetsOnlyTheTeamStreak() throws Exception
	{
		start();
		game("Your completed Theatre of Blood count is: 50.");
		game("Your completed Theatre of Blood count is: 51.");
		game("Bob found something special: Ghrazi rapier");

		final RaidRecord tob = saved(Raid.TOB);
		assertEquals(2, tob.getPersonalStreak());
		assertEquals(0, tob.getTeamStreak());
		assertEquals(1, tob.getDrops().size());
		assertEquals("Bob", tob.getDrops().get(0).getReceiver());
		assertEquals(ItemID.GHRAZI_RAPIER, tob.getDrops().get(0).getItemId());
		assertEquals("ToB purple: Ghrazi rapier for Bob after 1 team dry. Your personal streak: 2", chat.get(0));

		// The purple message replaces the completion summary
		advanceTicks(10);
		assertEquals(1, chat.size());
	}

	@Test
	public void ownPurpleFromBroadcastAndChestIsCountedOnce() throws Exception
	{
		start();
		game("Your completed Tombs of Amascut count is: 20.");
		game("Your completed Tombs of Amascut count is: 21.");
		game("<col=ef20ff>" + ME + " found something special: Tumeken's shadow (uncharged)</col>");
		chest(InventoryID.TOA_CHESTS, ItemID.TUMEKENS_SHADOW_UNCHARGED, ItemID.COINS);

		final RaidRecord toa = saved(Raid.TOA);
		assertEquals(1, toa.getDrops().size());
		assertTrue(toa.getDrops().get(0).isMine());
		assertEquals(0, toa.getPersonalStreak());
		assertEquals(0, toa.getTeamStreak());
		assertEquals(1, toa.getDrops().get(0).getPersonalDryBefore());
		assertEquals(1, chat.size());
		assertEquals("ToA purple: Tumeken's shadow in your name after 1 dry!", chat.get(0));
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

	@Test
	public void tfaUniqueChestThenRewardChest() throws Exception
	{
		start();
		game("Your completed Fractured Archive count is: 7.");
		game("Your completed Fractured Archive count is: 8.");

		final NPC chest = mock(NPC.class);
		when(chest.getId()).thenReturn(NpcID.TFA_UNIQUE_CHEST_VAULT_CLOSED);
		plugin.onNpcSpawned(new NpcSpawned(chest));

		RaidRecord tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getDrops().size());
		assertFalse(tfa.getDrops().get(0).isKnownItem());
		assertEquals(0, tfa.getTeamStreak());
		assertEquals(2, tfa.getPersonalStreak());
		assertEquals("TFA purple: a purple for the team after 1 team dry. Your personal streak: 2", chat.get(0));

		chest(InventoryID.TFA_CHESTS, ItemID.RONDACHE);
		tfa = saved(Raid.TFA);
		assertEquals(1, tfa.getDrops().size());
		assertTrue(tfa.getDrops().get(0).isMine());
		assertEquals(ItemID.RONDACHE, tfa.getDrops().get(0).getItemId());
		assertEquals(0, tfa.getPersonalStreak());
	}

	@Test
	public void inlineTfaBroadcast() throws Exception
	{
		start();
		game("Your completed Fractured Archive count is: 1.");
		message(ChatMessageType.CLAN_MESSAGE, "", "Special loot: Alice - Zorya's tome (uncharged)");
		assertEquals("Alice", saved(Raid.TFA).getDrops().get(0).getReceiver());
	}

	@Test
	public void purpleMessagesCanBeTurnedOff() throws Exception
	{
		doReturn(false).when(config).purpleMessage();
		start();
		game("Your completed Theatre of Blood count is: 1.");
		game("Bob found something special: Justiciar faceguard");
		advanceTicks(10);
		assertEquals(1, saved(Raid.TOB).getDrops().size());
		assertTrue(chat.toString(), chat.stream().noneMatch(m -> m.contains("purple")));
	}

	// ------------------------------------------------------------------ !dry

	@Test
	public void dryCommandShowsYourStreaks() throws Exception
	{
		start();
		game("Your completed Theatre of Blood count is: 412.");

		final MessageNode own = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(own, ChatMessageType.PUBLICCHAT, "<img=2>" + ME, "!drytob", null, 0), "!drytob");
		final ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
		verify(own).setRuneLiteFormatMessage(text.capture());
		assertEquals("ToB dry streak - personal: 1, team: 1 (tracking since KC 412)", Text.removeTags(text.getValue()));

		final MessageNode all = mock(MessageNode.class);
		dryCommand.accept(new ChatMessage(all, ChatMessageType.CLAN_CHAT, ME, "!dry", null, 0), "!dry");
		verify(all).setRuneLiteFormatMessage(text.capture());
		assertEquals("Dry streaks (personal/team) - CoX: none yet | ToB: 1/1 | ToA: none yet | TFA: none yet",
			Text.removeTags(text.getValue()));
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
		game("Your completed Theatre of Blood count is: 10.");

		profile = "rsprofile.alt";
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, profile));
		game("Your completed Theatre of Blood count is: 900.");
		assertEquals(Integer.valueOf(900), saved(Raid.TOB).getStartKc());

		profile = "rsprofile.main";
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, profile));
		game("Your completed Theatre of Blood count is: 11.");
		final RaidRecord main = saved(Raid.TOB);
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
		savedConfig.put("dryrate.data", "{\"TOB\":{\"currentDryStreak\":38,\"totalCompletions\":38,\"totalUniques\":0,"
			+ "\"previousDryStreaks\":[],\"lastDropTime\":0}}");
		start();

		final RaidRecord tob = saved(Raid.TOB);
		assertNotNull(tob);
		assertEquals(38, tob.getPersonalStreak());
		assertTrue(tob.isImported());
		assertEquals("true", savedConfig.get("dryrate.legacyImported"));
		assertTrue(chat.toString(), chat.get(0).contains("carried over"));

		game("Your completed Theatre of Blood count is: 777.");
		assertEquals(39, saved(Raid.TOB).getPersonalStreak());

		// Logging into another account doesn't import the same streaks again
		profile = "rsprofile.alt";
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, profile));
		assertNull(saved(Raid.TOB));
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
		game("Your completed Theatre of Blood count is: 10.");
		assertFalse(saved(Raid.TOB).isTrackingPoints());
		advanceTicks(4);
		assertEquals("ToB dry streak - personal: 1, team: 1", chat.get(chat.size() - 1));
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
