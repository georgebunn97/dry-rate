package com.dryrate.ui;

import java.awt.Color;
import java.awt.Font;
import javax.swing.JLabel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * Shared colours and label factories so every part of the panel looks consistent.
 */
final class Theme
{
	static final Color CARD = ColorScheme.DARKER_GRAY_COLOR;
	static final Color CARD_HOVER = ColorScheme.DARKER_GRAY_HOVER_COLOR;
	static final Color TILE = ColorScheme.DARK_GRAY_COLOR;
	static final Color DIVIDER = ColorScheme.DARK_GRAY_COLOR;

	static final Color TEXT = Color.WHITE;
	static final Color TEXT_MUTED = ColorScheme.LIGHT_GRAY_COLOR;
	static final Color TEXT_FAINT = ColorScheme.MEDIUM_GRAY_COLOR;

	static final Color PERSONAL = ColorScheme.BRAND_ORANGE;
	static final Color PURPLE = new Color(0xB4, 0x6B, 0xFF);
	static final Color DANGER = ColorScheme.PROGRESS_ERROR_COLOR;

	private Theme()
	{
	}

	static JLabel label(String text, Font font, Color color)
	{
		final JLabel label = new JLabel(text);
		label.setFont(font);
		label.setForeground(color);
		return label;
	}

	static JLabel title(String text)
	{
		return label(text, FontManager.getRunescapeBoldFont(), TEXT);
	}

	static JLabel body(String text)
	{
		return label(text, FontManager.getRunescapeFont(), TEXT_MUTED);
	}

	static JLabel small(String text)
	{
		return label(text, FontManager.getRunescapeSmallFont(), TEXT_FAINT);
	}

	static JLabel sectionHeader(String text)
	{
		return label(text.toUpperCase(), FontManager.getRunescapeSmallFont(), TEXT_FAINT);
	}
}
