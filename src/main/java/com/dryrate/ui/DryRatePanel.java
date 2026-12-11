package com.dryrate.ui;

import com.dryrate.Raid;
import com.dryrate.data.RaidRecord;
import java.awt.BorderLayout;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import lombok.Setter;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/**
 * Side panel listing a collapsible card per tracked raid. All methods must be called on the Swing thread.
 */
public class DryRatePanel extends PluginPanel
{
	private final ItemManager itemManager;
	private final JPanel cardList = new JPanel();
	private final Map<Raid, RaidCard> cards = new EnumMap<>(Raid.class);
	private boolean showStartKc = true;
	private final Set<Raid> expanded = EnumSet.noneOf(Raid.class);

	@Setter
	private Consumer<Raid> resetHandler = raid ->
	{
	};

	@Inject
	DryRatePanel(ItemManager itemManager)
	{
		this.itemManager = itemManager;

		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

		final JPanel header = new JPanel();
		header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
		header.setOpaque(false);
		header.setBorder(BorderFactory.createEmptyBorder(0, 2, 10, 2));
		header.add(Theme.title("Dry Rate Tracker"));
		header.add(Box.createVerticalStrut(3));
		header.add(Theme.small("Raids since your last purple"));
		header.add(Theme.small("Click a raid to see its purples"));

		cardList.setLayout(new BoxLayout(cardList, BoxLayout.Y_AXIS));
		cardList.setOpaque(false);

		final JPanel content = new JPanel(new BorderLayout());
		content.setOpaque(false);
		content.add(header, BorderLayout.NORTH);
		content.add(cardList, BorderLayout.CENTER);
		add(content, BorderLayout.NORTH);
	}

	/**
	 * Replaces every card, e.g. after an account switch or when raids are toggled in the config.
	 */
	public void rebuild(Map<Raid, RaidRecord> records, boolean showStartKc)
	{
		this.showStartKc = showStartKc;
		cardList.removeAll();
		cards.clear();

		if (records.isEmpty())
		{
			final JLabel empty = Theme.body("<html><center>No raids are being tracked.<br>Enable some in the plugin's settings.</center></html>");
			empty.setHorizontalAlignment(SwingConstants.CENTER);
			empty.setBorder(BorderFactory.createEmptyBorder(20, 0, 0, 0));
			cardList.add(empty);
		}

		for (Map.Entry<Raid, RaidRecord> entry : records.entrySet())
		{
			final Raid raid = entry.getKey();
			final RaidCard card = new RaidCard(raid, itemManager, this::toggle, this::confirmReset, showStartKc);
			card.setRecord(entry.getValue(), expanded.contains(raid));
			cards.put(raid, card);
			cardList.add(card);
			cardList.add(Box.createVerticalStrut(8));
		}

		revalidate();
		repaint();
	}

	/**
	 * Refreshes a single raid's card.
	 */
	public void update(Raid raid, RaidRecord record)
	{
		final RaidCard card = cards.get(raid);
		if (card != null)
		{
			card.setRecord(record, expanded.contains(raid));
		}
	}

	private void toggle(Raid raid)
	{
		if (!expanded.remove(raid))
		{
			expanded.add(raid);
		}
		final RaidCard card = cards.get(raid);
		if (card != null)
		{
			card.setExpanded(expanded.contains(raid));
		}
	}

	private void confirmReset(Raid raid)
	{
		final int choice = JOptionPane.showConfirmDialog(this,
			"Reset all " + raid.getDisplayName() + " data?\n"
				+ "Your streaks and purple log for this raid will be cleared and\n"
				+ "tracking will start again from your next completion.",
			"Reset " + raid.getShortName(),
			JOptionPane.OK_CANCEL_OPTION,
			JOptionPane.WARNING_MESSAGE);

		if (choice == JOptionPane.OK_OPTION)
		{
			resetHandler.accept(raid);
		}
	}
}
