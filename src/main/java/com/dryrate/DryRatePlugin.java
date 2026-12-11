package com.dryrate;

import com.dryrate.data.DryRateStore;
import com.dryrate.data.LegacyImport;
import com.dryrate.data.PurpleDrop;
import com.dryrate.data.RaidRecord;
import com.dryrate.tracking.ChatParser;
import com.dryrate.tracking.RaidTracker;
import com.dryrate.tracking.TobLootRoom;
import com.dryrate.ui.DryRatePanel;
import com.google.common.collect.ImmutableSet;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.time.Clock;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MessageNode;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GroundObjectSpawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatCommandManager;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

@Slf4j
@PluginDescriptor(
	name = "Dry Rate Tracker",
	description = "Personal and team dry streaks plus a purple log for every raid",
	tags = {"raids", "cox", "tob", "toa", "tfa", "purple", "unique", "dry", "streak", "loot"}
)
public class DryRatePlugin extends Plugin
{
	/**
	 * Ticks to wait after a completion before summarising it in chat, so purple broadcasts printed just after the
	 * completion count are reflected in the summary.
	 */
	private static final int SUMMARY_DELAY_TICKS = 4;
	/**
	 * How many ticks after a "Special loot:" header its "Player - Item" lines are accepted.
	 */
	private static final int SPECIAL_LOOT_LINE_TICKS = 2;
	/**
	 * The Fractured Archive's loot room lights its braziers partway through the room: one flame for a standard loot room,
	 * another when the team got a purple. Whose purple it is ({@code TFA_VAULT_OWN_CHEST}) is set a couple of ticks later, so the
	 * raid is settled this many ticks after the flames appear.
	 */
	static final int TFA_RESOLVE_TICKS = 3;
	private static final int TFA_FLAME_STANDARD = ObjectID.TFA_BRAZIER_GUTHIXLOOT01_FIRE01;
	private static final int TFA_FLAME_PURPLE = ObjectID.TFA_BRAZIER_GUTHIXLOOT01_FIRE02;
	private static final int TFA_PARTY_SIZE = 8;
	private static final int TFA_LOOT_REGION = 16474;
	/**
	 * Tombs of Amascut's final room, holding the sarcophagus and everyone's reward chests.
	 */
	private static final int TOA_TOMB_REGION = 14672;
	/**
	 * Tombs of Amascut's Nexus, puzzle and boss rooms. Being in one means a raid is under way, so the next Tomb belongs
	 * to it.
	 */
	private static final Set<Integer> TOA_RAID_REGIONS = ImmutableSet.of(
		14160, 15698, 15700, 14162, 14164, 15186, 15188, 14674, 14676, 15184, 15696);
	/**
	 * The Tomb's reward chests. If any of them shows a key, you have a standard chest, so a purple isn't yours.
	 */
	private static final int[] TOA_VAULT_CHESTS = {
		VarbitID.TOA_VAULT_CHEST_0, VarbitID.TOA_VAULT_CHEST_1, VarbitID.TOA_VAULT_CHEST_2, VarbitID.TOA_VAULT_CHEST_3,
		VarbitID.TOA_VAULT_CHEST_4, VarbitID.TOA_VAULT_CHEST_5, VarbitID.TOA_VAULT_CHEST_6, VarbitID.TOA_VAULT_CHEST_7};
	private static final int TOA_CHEST_KEY = 2;
	private static final int TOB_PARTY_SIZE = 5;
	/**
	 * {@code TOB_CLIENT_PARTYSTATUS} at or below this means the player isn't inside the Theatre.
	 */
	private static final int TOB_OUTSIDE = 1;
	private static final String TOB_ENTRY_MODE_WIPE = "You have failed. The vampyres take pity on you and allow you to try again.";
	private static final Set<Integer> VERZIK_ENTRY_MODE = ImmutableSet.of(
		NpcID.VERZIK_INITIAL_STORY, NpcID.VERZIK_PHASE1_STORY, NpcID.VERZIK_PHASE2_STORY, NpcID.VERZIK_PHASE3_STORY);
	private static final Set<ChatMessageType> RAID_MESSAGE_TYPES = EnumSet.of(
		ChatMessageType.GAMEMESSAGE,
		ChatMessageType.SPAM,
		ChatMessageType.FRIENDSCHATNOTIFICATION,
		ChatMessageType.CLAN_MESSAGE,
		ChatMessageType.CLAN_GIM_MESSAGE);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private ChatCommandManager chatCommandManager;

	@Inject
	private DryRateConfig config;

	@Inject
	private DryRateStore store;

	@Inject
	private Gson gson;

	private DryRatePanel panel;
	private NavigationButton navButton;
	private RaidTracker tracker;

	/**
	 * Raids awaiting their completion summary, keyed to the tick it is due.
	 */
	private final Map<Raid, Integer> pendingSummaries = new EnumMap<>(Raid.class);
	private int specialLootHeaderTick = -1;
	/**
	 * Region the local player is standing in; replaceable so tests don't need a real scene.
	 */
	IntSupplier currentRegion = this::currentRegion;

	/**
	 * Whether a Tombs of Amascut raid is under way and its Tomb hasn't been settled yet.
	 */
	private boolean toaRaidInProgress;
	/**
	 * The Tombs of Amascut completion message, if one was seen. Only used to label the raid with its count.
	 */
	private ChatParser.Completion toaCompletion;

	private final TobLootRoom tobLootRoom = new TobLootRoom();
	/**
	 * The Theatre of Blood completion message, if one was seen. Only used to label the raid with its count.
	 */
	private ChatParser.Completion tobCompletion;

	/**
	 * This raid's completion message, if one was seen. Only used to label the raid with its count.
	 */
	private ChatParser.Completion tfaCompletion;
	private boolean tfaFlamesSeen;
	private boolean tfaTeamPurple;
	private int tfaResolveTick = -1;

	@Provides
	DryRateConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(DryRateConfig.class);
	}

	@Override
	protected void startUp()
	{
		tracker = new RaidTracker(Clock.systemUTC(), this::onRecordChanged);
		panel = injector.getInstance(DryRatePanel.class);
		panel.setResetHandler(raid -> clientThread.invokeLater(() ->
		{
			if (tracker != null)
			{
				tracker.reset(raid);
			}
		}));

		final BufferedImage icon = ImageUtil.loadImageResource(getClass(), "panel_icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Dry Rate Tracker")
			.icon(icon)
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);

		chatCommandManager.registerCommand(ChatCommands.DRY, this::onDryCommand);
		for (String command : ChatCommands.RAID_COMMANDS.keySet())
		{
			chatCommandManager.registerCommand(command, this::onDryCommand);
		}

		clientThread.invokeLater(this::loadProfile);
	}

	@Override
	protected void shutDown()
	{
		chatCommandManager.unregisterCommand(ChatCommands.DRY);
		for (String command : ChatCommands.RAID_COMMANDS.keySet())
		{
			chatCommandManager.unregisterCommand(command);
		}

		clientToolbar.removeNavigation(navButton);
		pendingSummaries.clear();
		clearTfaRaid();
		tobLootRoom.reset();
		navButton = null;
		panel = null;
		tracker = null;
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		loadProfile();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (DryRateConfig.GROUP.equals(event.getGroup()) && (event.getKey().startsWith("track") || event.getKey().equals("showStartKc")))
		{
			refreshPanel();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		final ChatMessageType type = event.getType();
		if (!RAID_MESSAGE_TYPES.contains(type))
		{
			return;
		}

		final String message = event.getMessage();

		if (type == ChatMessageType.GAMEMESSAGE && message.contains(TOB_ENTRY_MODE_WIPE))
		{
			tobLootRoom.reset();
			return;
		}

		// Completion counts only ever come from the game itself, never a clan broadcast
		if (type == ChatMessageType.GAMEMESSAGE || type == ChatMessageType.SPAM)
		{
			final ChatParser.Completion completion = ChatParser.parseCompletion(message);
			if (completion != null)
			{
				if (isTracked(completion.getRaid()))
				{
					final Raid raid = completion.getRaid();
					if (raid == Raid.TFA)
					{
						// Counted in the loot room; the message only labels the raid with its count
						tfaCompletion = completion;
						return;
					}
					if (raid == Raid.TOB)
					{
						tobCompletion = completion;
						return;
					}
					if (raid == Raid.TOA)
					{
						toaCompletion = completion;
						return;
					}
					tracker.onCompletion(raid, completion.getKc(), completion.getMode(), personalPoints(raid));
					pendingSummaries.put(completion.getRaid(), client.getTickCount() + SUMMARY_DELAY_TICKS);
				}
				return;
			}
		}

		if (ChatParser.isSpecialLootHeader(message))
		{
			specialLootHeaderTick = client.getTickCount();
			return;
		}

		final boolean afterHeader = specialLootHeaderTick >= 0
			&& client.getTickCount() - specialLootHeaderTick <= SPECIAL_LOOT_LINE_TICKS;
		final ChatParser.PurpleBroadcast purple = ChatParser.parsePurple(message, afterHeader);
		if (purple == null)
		{
			return;
		}

		final Raid raid = purple.getUnique().getRaid();
		if (!isTracked(raid))
		{
			return;
		}

		final boolean mine = isLocalPlayer(purple.getReceiver());
		if (!mine && ((raid == Raid.TFA && !isInTfaParty(purple.getReceiver()))
			|| (raid == Raid.TOB && !tobLootRoom.isRaider(Text.standardize(purple.getReceiver())))
			|| (raid == Raid.TOA && (type != ChatMessageType.GAMEMESSAGE || !isInToa()))))
		{
			// Someone else's raid, e.g. a clan broadcast
			return;
		}
		final RaidTracker.Result result = tracker.onPurple(raid, purple.getUnique().getItem(), purple.getReceiver(), mine);
		log.debug("Purple broadcast {} -> {} ({})", purple.getUnique().getItem().getName(), purple.getReceiver(), result);
		announcePurple(raid, result);
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		// The reward container is usually populated by the time the interface opens; read it in case no change fires
		final Raid raid = Raid.forRewardInterface(event.getGroupId());
		if (raid != null && isTracked(raid))
		{
			clientThread.invokeLater(() -> readRewardChest(raid, client.getItemContainer(raid.getRewardInventoryId())));
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		final Raid raid = Raid.forRewardInventory(event.getContainerId());
		if (raid != null && isTracked(raid))
		{
			readRewardChest(raid, event.getItemContainer());
		}
	}

	@Subscribe
	public void onGameObjectSpawned(GameObjectSpawned event)
	{
		final int id = event.getGameObject().getId();
		if (!TobLootRoom.CHEST_OBJECTS.contains(id) || !isTracked(Raid.TOB)
			|| localPlayerName() == null || !tobLootRoom.isRaider(Text.standardize(localPlayerName())))
		{
			return;
		}

		// The chest's current form says whose chest it is and whether it's purple
		final ObjectComposition chest = client.getObjectDefinition(id);
		final ObjectComposition form = chest == null ? null : chest.getImpostor();
		final TobLootRoom.Outcome outcome = tobLootRoom.onChest(form != null && form.getId() > 0 ? form.getId() : id);
		if (outcome != null)
		{
			settleTobRaid(outcome);
		}
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		if (VERZIK_ENTRY_MODE.contains(event.getNpc().getId()))
		{
			tobLootRoom.setEntryMode(true);
		}
	}

	@Subscribe
	public void onGroundObjectSpawned(GroundObjectSpawned event)
	{
		final int id = event.getGroundObject().getId();
		if ((id != TFA_FLAME_STANDARD && id != TFA_FLAME_PURPLE) || tfaFlamesSeen || !isTracked(Raid.TFA)
			|| currentRegion.getAsInt() != TFA_LOOT_REGION)
		{
			return;
		}

		// Several braziers light at once; the first decides
		tfaFlamesSeen = true;
		tfaTeamPurple = id == TFA_FLAME_PURPLE;
		tfaResolveTick = client.getTickCount() + TFA_RESOLVE_TICKS;
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		trackTfaRaid();
		trackTobParty();
		trackToaRaid();
		if (tfaResolveTick >= 0 && client.getTickCount() >= tfaResolveTick)
		{
			resolveTfaRaid();
		}

		if (pendingSummaries.isEmpty())
		{
			return;
		}

		final int tick = client.getTickCount();
		final Set<Raid> due = EnumSet.noneOf(Raid.class);
		pendingSummaries.forEach((raid, dueTick) ->
		{
			if (tick >= dueTick)
			{
				due.add(raid);
			}
		});

		for (Raid raid : due)
		{
			pendingSummaries.remove(raid);
			sendCompletionSummary(raid);
		}
	}

	/**
	 * Replaces the local player's own !dry command in their chatbox with their streaks, the same way RuneLite's
	 * built-in !kc command works. Other players' commands are left alone, as their streaks aren't known here.
	 */
	private void onDryCommand(ChatMessage chatMessage, String message)
	{
		if (!config.chatCommands() || tracker == null)
		{
			return;
		}

		final boolean own = chatMessage.getType() == ChatMessageType.PRIVATECHATOUT || isLocalPlayer(chatMessage.getName());
		if (!own)
		{
			return;
		}

		final String command = message.trim().split("\\s+", 2)[0];
		final Raid raid = ChatCommands.raidFor(command, message);
		final String response;
		if (raid != null)
		{
			response = ChatCommands.single(raid, tracker.getRecord(raid), config.showStartKc());
		}
		else
		{
			final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
			for (Raid r : Raid.values())
			{
				if (isTracked(r))
				{
					records.put(r, tracker.getRecord(r));
				}
			}
			response = ChatCommands.all(records);
		}

		final MessageNode node = chatMessage.getMessageNode();
		node.setRuneLiteFormatMessage(response);
		client.refreshChat();
	}

	// ------------------------------------------------------------------ helpers

	private void readRewardChest(Raid raid, @Nullable ItemContainer container)
	{
		if (container == null || tracker == null)
		{
			return;
		}

		final Set<Integer> seen = new HashSet<>();
		for (Item item : container.getItems())
		{
			final UniqueItem unique = raid.uniqueById(item.getId());
			if (unique != null && item.getQuantity() > 0 && seen.add(unique.getItemId()))
			{
				final RaidTracker.Result result = tracker.onPersonalChestPurple(raid, unique, localPlayerName());
				log.debug("Reward chest purple {} ({})", unique.getName(), result);
				announcePurple(raid, result);
			}
		}
	}

	/**
	 * Each visit to the loot room is settled once, by the first flame that lights. Leaving the room ends the visit,
	 * dropping a result that hasn't been settled yet.
	 */
	private void trackTfaRaid()
	{
		if (currentRegion.getAsInt() != TFA_LOOT_REGION && (tfaFlamesSeen || tfaResolveTick >= 0))
		{
			tfaFlamesSeen = false;
			tfaTeamPurple = false;
			tfaResolveTick = -1;
		}
	}

	private int currentRegion()
	{
		final Player local = client.getLocalPlayer();
		if (local == null)
		{
			return -1;
		}
		return WorldPoint.fromLocalInstance(client, local.getLocalLocation()).getRegionID();
	}

	/**
	 * Counts the raid now its loot room has shown whether the team got a purple, and whose it is. The vault gives
	 * everyone a standard chest except whoever owns the purple, so an unset {@code TFA_VAULT_OWN_CHEST} means it's yours.
	 */
	private void resolveTfaRaid()
	{
		final ChatParser.Completion completion = tfaCompletion;
		final boolean teamPurple = tfaTeamPurple;
		// Stays set until the player leaves, so the rest of this visit isn't counted again
		tfaResolveTick = -1;
		tfaCompletion = null;

		if (client.getVarbitValue(VarbitID.TFA_CLIENT_SPECTATE_MODE) >= 2)
		{
			// Watching someone else's raid
			return;
		}
		final boolean personalPurple = teamPurple && client.getVarbitValue(VarbitID.TFA_VAULT_OWN_CHEST) == 0;

		log.debug("TFA {} settled: team purple {}, yours {}", completion, teamPurple, personalPurple);
		settle(Raid.TFA, completion, teamPurple, personalPurple);
	}

	private void clearTfaRaid()
	{
		tfaCompletion = null;
		tfaFlamesSeen = false;
		tfaTeamPurple = false;
		tfaResolveTick = -1;
	}

	/**
	 * Keeps the Theatre of Blood party up to date while inside, and forgets the raid once the party leaves.
	 */
	private void trackTobParty()
	{
		if (client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS) <= TOB_OUTSIDE)
		{
			if (tobLootRoom.getPartySize() > 0 || tobCompletion != null)
			{
				tobLootRoom.reset();
				tobCompletion = null;
			}
			return;
		}

		for (int i = 0; i < TOB_PARTY_SIZE; i++)
		{
			final String name = client.getVarcStrValue(VarClientID.TOB_CLIENT_NAME0 + i);
			// A slot's orb is 0 when nobody is in it
			if (name != null && !name.isEmpty() && client.getVarbitValue(VarbitID.TOB_CLIENT_P0 + i) != 0)
			{
				tobLootRoom.addRaider(Text.standardize(name));
			}
		}
	}

	/**
	 * Settles a Tombs of Amascut raid when the player reaches the Tomb. The sarcophagus is purple when its value is odd,
	 * and the purple is yours unless one of the reward chests shows a key, which means you have a standard chest.
	 * Each raid is settled once; a new one starts when the player is back in the raid's other rooms.
	 */
	private void trackToaRaid()
	{
		final int region = currentRegion.getAsInt();
		if (TOA_RAID_REGIONS.contains(region))
		{
			toaRaidInProgress = true;
			return;
		}
		if (region != TOA_TOMB_REGION || !toaRaidInProgress || !isTracked(Raid.TOA))
		{
			return;
		}

		toaRaidInProgress = false;
		final ChatParser.Completion completion = toaCompletion;
		toaCompletion = null;

		final boolean teamPurple = client.getVarbitValue(VarbitID.TOA_VAULT_SARCOPHAGUS) % 2 != 0;
		boolean yourPurple = teamPurple;
		for (int chest : TOA_VAULT_CHESTS)
		{
			if (client.getVarbitValue(chest) == TOA_CHEST_KEY)
			{
				yourPurple = false;
				break;
			}
		}

		log.debug("ToA {} settled: team purple {}, yours {}", completion, teamPurple, yourPurple);
		settle(Raid.TOA, completion, teamPurple, yourPurple);
	}

	private boolean isInToa()
	{
		final int region = currentRegion.getAsInt();
		return region == TOA_TOMB_REGION || TOA_RAID_REGIONS.contains(region);
	}

	/**
	 * Counts a raid whose loot room has shown its result, and posts the one chat message for it.
	 */
	private void settle(Raid raid, @Nullable ChatParser.Completion completion, boolean teamPurple, boolean yourPurple)
	{
		if (completion != null)
		{
			tracker.onCompletion(raid, completion.getKc(), completion.getMode(), null);
		}
		else
		{
			tracker.onCompletion(raid, null, null, null);
		}
		if (yourPurple)
		{
			tracker.onPersonalPurpleSeen(raid, localPlayerName());
		}
		else if (teamPurple)
		{
			tracker.onTeamPurpleSeen(raid);
		}

		if (teamPurple)
		{
			// Describes the purple even if a broadcast already named it before the loot room settled
			announcePurple(raid, RaidTracker.Result.APPLIED);
		}
		else
		{
			sendCompletionSummary(raid);
		}
	}

	private void settleTobRaid(TobLootRoom.Outcome outcome)
	{
		final ChatParser.Completion completion = tobCompletion;
		tobCompletion = null;

		log.debug("ToB {} settled: {}", completion, outcome);
		settle(Raid.TOB, completion, outcome.isTeamPurple(), outcome.isYourPurple());
	}

	private boolean isInTfaParty(String name)
	{
		final String wanted = Text.sanitize(name);
		for (int i = 0; i < TFA_PARTY_SIZE; i++)
		{
			final String member = client.getVarcStrValue(VarClientID.TFA_CLIENT_NAME0 + i);
			if (member != null && Text.sanitize(member).equalsIgnoreCase(wanted))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * The local player's points for the raid just completed. Chambers of Xeric keeps them in a varp until you leave
	 * the raid, which is how RuneLite's Raids plugin reads them too.
	 */
	@Nullable
	private Integer personalPoints(Raid raid)
	{
		if (!raid.tracksPoints())
		{
			return null;
		}
		// Nobody finishes a raid on 0 points, so 0 means the value wasn't available rather than a real score
		final int points = client.getVarpValue(VarPlayerID.RAIDS_PLAYERSCORE);
		return points > 0 ? points : null;
	}

	private boolean isTracked(Raid raid)
	{
		switch (raid)
		{
			case COX:
				return config.trackCox();
			case TOB:
				return config.trackTob();
			case TOA:
				return config.trackToa();
			case TFA:
				return config.trackTfa();
			default:
				return false;
		}
	}

	private void loadProfile()
	{
		if (tracker == null)
		{
			return;
		}
		pendingSummaries.clear();
		clearTfaRaid();
		tobLootRoom.reset();
		tobCompletion = null;
		toaRaidInProgress = false;
		toaCompletion = null;
		if (!store.hasProfile())
		{
			tracker.load(new EnumMap<>(Raid.class));
			refreshPanel();
			return;
		}

		final Map<Raid, RaidRecord> records = store.load();
		importLegacy(records);
		tracker.load(records);
		refreshPanel();
	}

	/**
	 * Carries streaks from version 2 into the first account logged in after updating. Version 2 kept one set of
	 * streaks for every account, so there is no way to tell which account they belonged to.
	 */
	private void importLegacy(Map<Raid, RaidRecord> records)
	{
		final Map<String, LegacyImport.LegacyData> legacy = store.loadLegacy();
		if (legacy == null)
		{
			return;
		}

		final Set<Raid> changed = LegacyImport.apply(legacy, records);
		for (Raid raid : changed)
		{
			store.save(raid, records.get(raid));
		}
		store.markLegacyImported();

		if (!changed.isEmpty())
		{
			log.info("Imported dry streaks from version 2 for {}", changed);
			send(new ChatMessageBuilder()
				.append(ChatColorType.NORMAL)
				.append("Dry Rate Tracker: your dry streaks from the previous version have been carried over to this account.")
				.build());
		}
	}

	private void onRecordChanged(Raid raid)
	{
		final RaidRecord record = tracker.getRecord(raid);
		store.save(raid, record);
		final RaidRecord snapshot = copy(record);
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null)
			{
				panel.update(raid, snapshot);
			}
		});
	}

	private void refreshPanel()
	{
		final Map<Raid, RaidRecord> snapshots = new EnumMap<>(Raid.class);
		final boolean showStartKc = config.showStartKc();
		for (Raid raid : Raid.values())
		{
			if (isTracked(raid))
			{
				snapshots.put(raid, copy(tracker.getRecord(raid)));
			}
		}
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null)
			{
				panel.rebuild(snapshots, showStartKc);
			}
		});
	}

	private RaidRecord copy(RaidRecord record)
	{
		return gson.fromJson(gson.toJson(record), RaidRecord.class);
	}

	@Nullable
	private String localPlayerName()
	{
		final Player local = client.getLocalPlayer();
		return local == null ? null : Text.sanitize(local.getName());
	}

	private boolean isLocalPlayer(@Nullable String name)
	{
		if (name == null)
		{
			return false;
		}
		final String local = localPlayerName();
		return local != null && local.equalsIgnoreCase(Text.sanitize(name));
	}

	private void sendCompletionSummary(Raid raid)
	{
		if (!config.completionMessage() || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}

		final RaidRecord record = tracker.getRecord(raid);
		final PurpleDrop latest = latestDrop(record);
		if (latest != null && record.getTeamStreak() == 0 && record.getLastKc() != null && latest.getKc() == record.getLastKc())
		{
			// A purple was seen before the completion message; describe it instead of a streak of zero
			if (config.purpleMessage())
			{
				send(describePurple(raid, record, latest));
			}
			return;
		}

		final ChatMessageBuilder builder = new ChatMessageBuilder()
			.append(ChatColorType.HIGHLIGHT)
			.append(raid.getShortName())
			.append(ChatColorType.NORMAL)
			.append(" dry streak - personal: ")
			.append(ChatColorType.HIGHLIGHT)
			.append(String.valueOf(record.getPersonalStreak()))
			.append(ChatColorType.NORMAL);
		if (record.isTrackingPoints())
		{
			builder.append(" (")
				.append(ChatColorType.HIGHLIGHT)
				.append(Format.number(record.getPersonalPointsDry()))
				.append(ChatColorType.NORMAL)
				.append(" points)");
		}
		builder.append(", team: ")
			.append(ChatColorType.HIGHLIGHT)
			.append(String.valueOf(record.getTeamStreak()));
		send(builder.build());
	}

	private void announcePurple(Raid raid, RaidTracker.Result result)
	{
		if (result != RaidTracker.Result.APPLIED || !config.purpleMessage())
		{
			return;
		}

		final RaidRecord record = tracker.getRecord(raid);
		final PurpleDrop drop = latestDrop(record);
		if (drop == null)
		{
			return;
		}

		// A summary still due for this raid would repeat the same streaks, so this replaces it
		pendingSummaries.remove(raid);
		send(describePurple(raid, record, drop));
	}

	@Nullable
	private static PurpleDrop latestDrop(RaidRecord record)
	{
		return record.getDrops().isEmpty() ? null : record.getDrops().get(record.getDrops().size() - 1);
	}

	private static String describePurple(Raid raid, RaidRecord record, PurpleDrop drop)
	{
		final ChatMessageBuilder builder = new ChatMessageBuilder()
			.append(ChatColorType.HIGHLIGHT)
			.append(raid.getShortName())
			.append(ChatColorType.NORMAL)
			.append(" purple: ");

		if (drop.isMine())
		{
			builder.append(ChatColorType.HIGHLIGHT)
				.append(itemName(raid, drop))
				.append(ChatColorType.NORMAL)
				.append(" in your name after ")
				.append(ChatColorType.HIGHLIGHT)
				.append(String.valueOf(drop.getPersonalDryBefore()))
				.append(ChatColorType.NORMAL)
				.append(" dry");
			if (drop.getPersonalPointsDryBefore() != null)
			{
				builder.append(" (")
					.append(ChatColorType.HIGHLIGHT)
					.append(Format.number(drop.getPersonalPointsDryBefore()))
					.append(ChatColorType.NORMAL)
					.append(" points)");
			}
			builder.append("!");
		}
		else
		{
			builder.append(ChatColorType.HIGHLIGHT)
				.append(drop.isKnownItem() ? itemName(raid, drop) : "a purple")
				.append(ChatColorType.NORMAL)
				.append(drop.getReceiver() != null ? " for " + drop.getReceiver() : " for the team")
				.append(" after ")
				.append(ChatColorType.HIGHLIGHT)
				.append(String.valueOf(drop.getTeamDryBefore()))
				.append(ChatColorType.NORMAL)
				.append(" team dry. Your personal streak: ")
				.append(ChatColorType.HIGHLIGHT)
				.append(String.valueOf(record.getPersonalStreak()));
		}
		return builder.build();
	}

	private static String itemName(Raid raid, PurpleDrop drop)
	{
		final UniqueItem item = raid.uniqueById(drop.getItemId());
		return item == null ? "a purple" : item.getName();
	}

	private void send(String message)
	{
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(message)
			.build());
	}
}
