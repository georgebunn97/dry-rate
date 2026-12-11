package com.dryrate.ui;

import com.dryrate.Format;
import com.dryrate.Raid;
import com.dryrate.RaidMode;
import com.dryrate.UniqueItem;
import com.dryrate.data.PurpleDrop;
import com.dryrate.data.RaidRecord;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;

/**
 * A raid's summary (icon, start KC, personal and team streak) that expands into its purple log.
 */
class RaidCard extends JPanel
{
	private static final int RECENT_DROPS = 10;
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy").withZone(ZoneId.systemDefault());
	private static final ImageIcon ARROW_RIGHT = new ImageIcon(arrow(false));
	private static final ImageIcon ARROW_DOWN = new ImageIcon(arrow(true));

	private final Raid raid;
	private final ItemManager itemManager;

	private final JPanel header = new JPanel(new GridBagLayout());
	private final JLabel subtitle = Theme.small("");
	private final JLabel chevron = new JLabel(ARROW_RIGHT);
	private final StatTile personalTile = new StatTile("Personal", Theme.PERSONAL);
	private final StatTile teamTile = new StatTile("Team", Theme.PURPLE);
	private final StatTile pointsTile = new StatTile("Personal points", Theme.PERSONAL);
	private final JPanel details = new JPanel();
	private final Consumer<Raid> onReset;
	/**
	 * Whether the subtitle says which KC tracking started from.
	 */
	private final boolean showStartKc;

	private RaidRecord record = new RaidRecord();

	RaidCard(Raid raid, ItemManager itemManager, Consumer<Raid> onToggle, Consumer<Raid> onReset, boolean showStartKc)
	{
		this.showStartKc = showStartKc;
		this.raid = raid;
		this.itemManager = itemManager;
		this.onReset = onReset;

		setLayout(new BorderLayout());
		setBackground(Theme.CARD);

		buildHeader();

		details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
		details.setOpaque(false);
		details.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.DIVIDER),
			BorderFactory.createEmptyBorder(8, 8, 8, 8)));
		details.setVisible(false);

		add(header, BorderLayout.NORTH);
		add(details, BorderLayout.CENTER);

		final MouseAdapter click = new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				onToggle.accept(raid);
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				setBackground(Theme.CARD_HOVER);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				setBackground(Theme.CARD);
			}
		};
		addListenerDeep(header, click);
	}

	private void buildHeader()
	{
		header.setOpaque(false);
		header.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		header.setToolTipText("Click to show the " + raid.getShortName() + " purple log");

		final JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		icon.setHorizontalAlignment(SwingConstants.CENTER);
		itemManager.getImage(raid.getIconItemId()).addTo(icon);

		final JLabel name = Theme.title(raid.getDisplayName());

		final GridBagConstraints c = new GridBagConstraints();
		c.gridx = 0;
		c.gridy = 0;
		c.gridheight = 2;
		c.insets = new Insets(0, 0, 0, 6);
		header.add(icon, c);

		c.gridx = 1;
		c.gridheight = 1;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		c.anchor = GridBagConstraints.SOUTHWEST;
		c.insets = new Insets(0, 0, 1, 0);
		header.add(name, c);

		c.gridy = 1;
		c.anchor = GridBagConstraints.NORTHWEST;
		c.insets = new Insets(0, 0, 0, 0);
		header.add(subtitle, c);

		c.gridx = 2;
		c.gridy = 0;
		c.gridheight = 2;
		c.weightx = 0;
		c.fill = GridBagConstraints.NONE;
		c.anchor = GridBagConstraints.CENTER;
		header.add(chevron, c);

		final JPanel tiles = new JPanel(new GridLayout(1, 2, 6, 0));
		tiles.setOpaque(false);
		personalTile.setToolTipText("Completions since a purple in your name");
		teamTile.setToolTipText("Completions since anyone in your team got a purple");
		tiles.add(personalTile);
		tiles.add(teamTile);

		c.gridx = 0;
		c.gridy = 2;
		c.gridwidth = 3;
		c.gridheight = 1;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		c.insets = new Insets(8, 0, 0, 0);
		header.add(tiles, c);

		if (raid.tracksPoints())
		{
			c.gridy = 3;
			c.insets = new Insets(6, 0, 0, 0);
			header.add(pointsTile, c);
		}
	}

	void setRecord(RaidRecord record, boolean expanded)
	{
		this.record = record;

		if (record.isTracking())
		{
			subtitle.setText("Tracking since " + String.join(" \u00B7 ", record.startKcLabels()));
			subtitle.setToolTipText("First tracked " + DATE.format(Instant.ofEpochMilli(record.getTrackingSince()))
				+ " - " + format(record.getCompletions()) + " completions tracked"
				+ (record.isImported() ? ", including streaks carried over from the previous version" : ""));
			personalTile.setValue(format(record.getPersonalStreak()));
			teamTile.setValue(format(record.getTeamStreak()));
		}
		else if (record.hasStreaks())
		{
			subtitle.setText(record.isImported() ? "Carried over, KC set next raid" : "Tracking, KC not seen yet");
			subtitle.setToolTipText((record.isImported() ? "Streaks carried over from the previous version of the plugin. "
				: "") + "The starting KC is recorded once a completion message shows it");
			personalTile.setValue(format(record.getPersonalStreak()));
			teamTile.setValue(format(record.getTeamStreak()));
		}
		else
		{
			subtitle.setText("Not started yet");
			subtitle.setToolTipText(null);
			personalTile.setValue("-");
			teamTile.setValue("-");
		}

		if (raid.tracksPoints())
		{
			if (record.isTrackingPoints())
			{
				pointsTile.setValue(Format.number(record.getPersonalPointsDry()));
				pointsTile.setToolTipText("Your points since a purple in your name, tracked since "
					+ RaidMode.kc(record.getPointsSinceMode(), format(record.getPointsSinceKc())));
			}
			else
			{
				pointsTile.setValue("-");
				pointsTile.setToolTipText("Your points are tracked from your next " + raid.getShortName() + " completion");
			}
		}

		// The other states have no KC in them and say whether tracking has started, so only this one is hidden
		subtitle.setVisible(showStartKc || !record.isTracking());
		setExpanded(expanded);
	}

	void setExpanded(boolean expanded)
	{
		chevron.setIcon(expanded ? ARROW_DOWN : ARROW_RIGHT);
		if (expanded)
		{
			buildDetails();
		}
		details.setVisible(expanded);
		revalidate();
		repaint();
	}

	// ------------------------------------------------------------------ expanded view

	private void buildDetails()
	{
		details.removeAll();

		addFullWidth(statsTable());

		details.add(Box.createVerticalStrut(12));
		addFullWidth(uniqueTable());

		details.add(Box.createVerticalStrut(12));
		addFullWidth(recentDrops());

		details.add(Box.createVerticalStrut(10));
		addFullWidth(footer());
	}

	private JPanel statsTable()
	{
		final JPanel table = newTable();
		final GridBagConstraints c = tableConstraints();

		addTableHeader(table, c, "Stats", "You", "Team");
		addTableRow(table, c, null, "Completions", Theme.TEXT_MUTED,
			null, Theme.TEXT, format(record.getCompletions()), Theme.TEXT);
		addTableRow(table, c, null, "Purples", Theme.TEXT_MUTED,
			format((int) record.countMine()), Theme.PERSONAL, format(record.getDrops().size()), Theme.PURPLE);
		addTableRow(table, c, null, "Longest dry", Theme.TEXT_MUTED,
			format(record.getLongestPersonalStreak()), Theme.PERSONAL, format(record.getLongestTeamStreak()), Theme.PURPLE);
		if (raid.tracksPoints() && record.isTrackingPoints())
		{
			addWideRow(table, c, "Points earned", record.getTotalPersonalPoints());
			addWideRow(table, c, "Longest points dry", record.getLongestPersonalPointsDry());
		}
		return table;
	}

	private JPanel uniqueTable()
	{
		final JPanel table = newTable();
		final GridBagConstraints c = tableConstraints();

		addTableHeader(table, c, "Purples", "You", "Seen");

		for (UniqueItem item : raid.getUniques())
		{
			final long mine = record.countMine(item.getItemId());
			final long others = record.countOthers(item.getItemId());
			addTableRow(table, c, itemIcon(item.getItemId(), mine == 0, item.getName()), item.getName(),
				mine > 0 ? Theme.TEXT : others > 0 ? Theme.TEXT_MUTED : Theme.TEXT_FAINT,
				String.valueOf(mine), mine > 0 ? Theme.PERSONAL : Theme.TEXT_FAINT,
				String.valueOf(others), others > 0 ? Theme.PURPLE : Theme.TEXT_FAINT);
		}

		final long unknown = record.countUnknownOthers();
		if (unknown > 0)
		{
			c.gridy++;
			c.gridx = 0;
			c.gridwidth = 4;
			c.insets = new Insets(4, 0, 0, 0);
			table.add(Theme.small("+" + unknown + " teammate purple" + (unknown == 1 ? "" : "s") + ", item unknown"), c);
		}

		return table;
	}

	private static JPanel newTable()
	{
		final JPanel table = new JPanel(new GridBagLayout());
		table.setOpaque(false);
		return table;
	}

	private static GridBagConstraints tableConstraints()
	{
		final GridBagConstraints c = new GridBagConstraints();
		c.gridy = -1;
		c.fill = GridBagConstraints.HORIZONTAL;
		c.anchor = GridBagConstraints.WEST;
		return c;
	}

	private static void addTableHeader(JPanel table, GridBagConstraints c, String title, String col1, String col2)
	{
		c.gridy++;
		c.insets = new Insets(0, 0, 4, 0);
		c.gridx = 0;
		c.gridwidth = 2;
		c.weightx = 1;
		table.add(shrinkable(Theme.sectionHeader(title)), c);
		c.gridwidth = 1;
		c.weightx = 0;
		c.gridx = 2;
		table.add(column(Theme.sectionHeader(col1)), c);
		c.gridx = 3;
		table.add(column(Theme.sectionHeader(col2)), c);
	}

	private static void addTableRow(JPanel table, GridBagConstraints c, JLabel icon, String name, Color nameColour,
		String col1, Color col1Colour, String col2, Color col2Colour)
	{
		c.gridy++;
		c.insets = new Insets(1, 0, 1, 0);
		c.gridwidth = 1;

		final JLabel nameLabel = shrinkable(Theme.label(name, FontManager.getRunescapeSmallFont(), nameColour));
		nameLabel.setToolTipText(name);
		if (icon != null)
		{
			c.gridx = 0;
			c.weightx = 0;
			table.add(icon, c);
			nameLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 2));
			c.gridx = 1;
		}
		else
		{
			c.gridx = 0;
			c.gridwidth = 2;
		}
		c.weightx = 1;
		table.add(nameLabel, c);

		c.gridwidth = 1;
		c.weightx = 0;
		c.gridx = 2;
		table.add(column(Theme.label(col1 == null ? "" : col1, FontManager.getRunescapeSmallFont(), col1Colour)), c);
		c.gridx = 3;
		table.add(column(Theme.label(col2 == null ? "" : col2, FontManager.getRunescapeSmallFont(), col2Colour)), c);
	}

	/**
	 * A row whose value spans both number columns, for points that are too long for one.
	 */
	private static void addWideRow(JPanel table, GridBagConstraints c, String name, long points)
	{
		c.gridy++;
		c.insets = new Insets(1, 0, 1, 0);
		c.gridx = 0;
		c.gridwidth = 2;
		c.weightx = 1;
		final JLabel nameLabel = shrinkable(Theme.label(name, FontManager.getRunescapeSmallFont(), Theme.TEXT_MUTED));
		nameLabel.setToolTipText(name);
		table.add(nameLabel, c);

		c.gridx = 2;
		c.weightx = 0;
		final JLabel value = Theme.label(Format.compact(points), FontManager.getRunescapeSmallFont(), Theme.PERSONAL);
		value.setHorizontalAlignment(SwingConstants.RIGHT);
		value.setToolTipText(Format.number(points) + " points");
		table.add(value, c);
		c.gridwidth = 1;
	}

	/**
	 * Lets a label give up width (truncating with an ellipsis) rather than squeezing the number columns.
	 */
	private static JLabel shrinkable(JLabel label)
	{
		label.setMinimumSize(new Dimension(0, label.getPreferredSize().height));
		return label;
	}

	private static JLabel column(JLabel label)
	{
		label.setHorizontalAlignment(SwingConstants.RIGHT);
		final Dimension size = new Dimension(28, label.getPreferredSize().height);
		label.setPreferredSize(size);
		label.setMinimumSize(size);
		return label;
	}

	private JPanel recentDrops()
	{
		final JPanel list = new JPanel();
		list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
		list.setOpaque(false);

		final JLabel heading = Theme.sectionHeader("Recent purples");
		heading.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
		addLeft(list, heading);

		final List<PurpleDrop> drops = record.getDrops();
		if (drops.isEmpty())
		{
			addLeft(list, Theme.small(record.hasStreaks() ? "None yet. Stay strong." : "Nothing tracked yet."));
			return list;
		}

		for (int i = drops.size() - 1; i >= Math.max(0, drops.size() - RECENT_DROPS); i--)
		{
			addLeft(list, dropRow(drops.get(i)));
			list.add(Box.createVerticalStrut(2));
		}
		return list;
	}

	private JPanel dropRow(PurpleDrop drop)
	{
		final UniqueItem item = raid.uniqueById(drop.getItemId());
		final String itemName = item != null ? item.getName() : "Unknown purple";

		final JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(Theme.TILE);
		row.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 2, 0, 0, drop.isMine() ? Theme.PERSONAL : Theme.PURPLE),
			BorderFactory.createEmptyBorder(2, 4, 2, 4)));

		row.add(itemIcon(item != null ? item.getItemId() : raid.getIconItemId(), item == null, itemName), BorderLayout.WEST);

		final String who = drop.isMine() ? "You" : drop.getReceiver() != null ? drop.getReceiver() : "Teammate";
		final int dry = drop.isMine() ? drop.getPersonalDryBefore() : drop.getTeamDryBefore();

		final JPanel text = new JPanel(new GridLayout(2, 1));
		text.setOpaque(false);
		text.add(shrinkable(Theme.label(itemName, FontManager.getRunescapeSmallFont(), Theme.TEXT)));

		final JPanel meta = new JPanel(new BorderLayout(4, 0));
		meta.setOpaque(false);
		meta.add(shrinkable(Theme.label(who, FontManager.getRunescapeSmallFont(), drop.isMine() ? Theme.PERSONAL : Theme.TEXT_MUTED)), BorderLayout.CENTER);
		final Long pointsDry = drop.isMine() ? drop.getPersonalPointsDryBefore() : null;
		meta.add(Theme.small(RaidMode.kc(drop.getMode(), drop.getKc() > 0 ? format(drop.getKc()) : "?") + " \u00B7 " + format(dry) + " dry"
			+ (pointsDry != null ? " \u00B7 " + Format.compact(pointsDry) : "")), BorderLayout.EAST);
		text.add(meta);
		row.add(text, BorderLayout.CENTER);

		row.setToolTipText(itemName + " - " + who + " - " + DATE.format(Instant.ofEpochMilli(drop.getTimestamp()))
			+ (drop.isMine() ? " - " + dry + " raids dry for you" : " - " + dry + " raids dry for the team")
			+ (pointsDry != null ? " (" + Format.number(pointsDry) + " points)" : ""));
		return row;
	}

	private JPanel footer()
	{
		final JPanel footer = new JPanel(new BorderLayout());
		footer.setOpaque(false);

		final JButton reset = new JButton("Reset");
		reset.setFont(FontManager.getRunescapeSmallFont());
		reset.setForeground(Theme.DANGER);
		reset.setBackground(Theme.TILE);
		reset.setFocusPainted(false);
		reset.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
		reset.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		reset.setToolTipText("Clear all " + raid.getShortName() + " data");
		reset.addActionListener(e -> onReset.accept(raid));
		footer.add(reset, BorderLayout.EAST);
		return footer;
	}

	// ------------------------------------------------------------------ helpers

	private JLabel itemIcon(int itemId, boolean dimmed, String tooltip)
	{
		final JLabel label = new JLabel();
		label.setPreferredSize(new Dimension(36, 32));
		label.setHorizontalAlignment(SwingConstants.CENTER);
		label.setToolTipText(tooltip);

		final AsyncBufferedImage image = itemManager.getImage(itemId);
		if (!dimmed)
		{
			image.addTo(label);
		}
		else
		{
			final Runnable apply = () -> label.setIcon(new ImageIcon(ImageUtil.alphaOffset(ImageUtil.grayscaleImage(image), 0.35f)));
			apply.run();
			// onLoaded callbacks run on the client thread
			image.onLoaded(() -> SwingUtilities.invokeLater(apply));
		}
		return label;
	}

	private void addFullWidth(JPanel panel)
	{
		panel.setAlignmentX(LEFT_ALIGNMENT);
		details.add(panel);
	}

	private static void addLeft(JPanel parent, javax.swing.JComponent child)
	{
		child.setAlignmentX(LEFT_ALIGNMENT);
		if (child instanceof JPanel)
		{
			child.setMaximumSize(new Dimension(Integer.MAX_VALUE, child.getPreferredSize().height));
		}
		parent.add(child);
	}

	private static void addListenerDeep(java.awt.Component component, MouseAdapter listener)
	{
		component.addMouseListener(listener);
		component.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		if (component instanceof java.awt.Container)
		{
			for (java.awt.Component child : ((java.awt.Container) component).getComponents())
			{
				addListenerDeep(child, listener);
			}
		}
	}

	private static String format(int value)
	{
		return NumberFormat.getIntegerInstance().format(value);
	}

	private static BufferedImage arrow(boolean down)
	{
		final BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
		final java.awt.Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(Theme.TEXT_FAINT);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		if (down)
		{
			g.drawPolyline(new int[]{2, 5, 8}, new int[]{3, 6, 3}, 3);
		}
		else
		{
			g.drawPolyline(new int[]{3, 6, 3}, new int[]{2, 5, 8}, 3);
		}
		g.dispose();
		return img;
	}

	/**
	 * A big number with a coloured caption, used for the two streaks.
	 */
	private static final class StatTile extends JPanel
	{
		private final JLabel value = Theme.label("-", FontManager.getRunescapeBoldFont(), Theme.TEXT);

		StatTile(String caption, Color accent)
		{
			setLayout(new BorderLayout());
			setBackground(Theme.TILE);
			final Border stripe = BorderFactory.createMatteBorder(2, 0, 0, 0, accent);
			setBorder(BorderFactory.createCompoundBorder(stripe, BorderFactory.createEmptyBorder(4, 6, 4, 6)));

			value.setHorizontalAlignment(SwingConstants.CENTER);
			value.setFont(FontManager.getRunescapeBoldFont().deriveFont(20f));

			final JLabel label = Theme.label(caption + " dry", FontManager.getRunescapeSmallFont(), accent);
			label.setHorizontalAlignment(SwingConstants.CENTER);

			add(value, BorderLayout.CENTER);
			add(label, BorderLayout.SOUTH);
		}

		void setValue(String text)
		{
			value.setText(text);
		}

		@Override
		public void setToolTipText(String text)
		{
			super.setToolTipText(text);
			value.setToolTipText(text);
		}
	}
}
