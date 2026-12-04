package com.dryrate;

import com.dryrate.data.DryRateStore;
import com.dryrate.data.LegacyImport;
import com.dryrate.data.PurpleDrop;
import com.dryrate.data.RaidRecord;
import com.dryrate.tracking.ChatParser;
import com.dryrate.tracking.RaidTracker;
import com.dryrate.ui.DryRatePanel;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.time.Clock;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MessageNode;
import net.runelite.api.Player;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.NpcChanged;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.NpcID;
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
		if (DryRateConfig.GROUP.equals(event.getGroup()) && event.getKey().startsWith("track"))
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

		// Completion counts only ever come from the game itself, never a clan broadcast
		if (type == ChatMessageType.GAMEMESSAGE || type == ChatMessageType.SPAM)
		{
			final ChatParser.Completion completion = ChatParser.parseCompletion(message);
			if (completion != null)
			{
				if (isTracked(completion.getRaid()))
				{
					final Raid raid = completion.getRaid();
					tracker.onCompletion(raid, completion.getKc(), personalPoints(raid));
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
	public void onNpcSpawned(NpcSpawned event)
	{
		checkTfaUniqueChest(event.getNpc());
	}

	@Subscribe
	public void onNpcChanged(NpcChanged event)
	{
		checkTfaUniqueChest(event.getNpc());
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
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
			response = ChatCommands.single(raid, tracker.getRecord(raid));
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
	 * The Fractured Archive's unique chest only appears when the team rolled a purple. The chest is an NPC that may
	 * be transformed, so both its base and transformed ids are checked.
	 */
	private void checkTfaUniqueChest(NPC npc)
	{
		if (!isTracked(Raid.TFA))
		{
			return;
		}

		final NPCComposition transformed = npc.getTransformedComposition();
		if (isTfaUniqueChest(npc.getId()) || (transformed != null && isTfaUniqueChest(transformed.getId())))
		{
			final RaidTracker.Result result = tracker.onTeamPurpleSeen(Raid.TFA);
			log.debug("TFA unique chest seen ({})", result);
			announcePurple(Raid.TFA, result);
		}
	}

	private static boolean isTfaUniqueChest(int id)
	{
		return id == NpcID.TFA_UNIQUE_CHEST_VAULT_CLOSED || id == NpcID.TFA_UNIQUE_CHEST_VAULT_OPEN;
	}

	/**
	 * The local player's points for the raid just completed. Chambers of Xeric keeps them in a varp until you leave
	 * the raid, which is how RuneLite's Raids plugin reads them too.
	 */
	@Nullable
	private Integer personalPoints(Raid raid)
	{
		return raid.tracksPoints() ? client.getVarpValue(VarPlayerID.RAIDS_PLAYERSCORE) : null;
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
				panel.rebuild(snapshots);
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
