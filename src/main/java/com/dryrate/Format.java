package com.dryrate;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Number formatting shared by the panel and chat messages.
 */
public final class Format
{
	private Format()
	{
	}

	/**
	 * e.g. 345678 -> "345,678"
	 */
	public static String number(long value)
	{
		return NumberFormat.getIntegerInstance(Locale.ENGLISH).format(value);
	}

	/**
	 * Short form for narrow columns: 950 -> "950", 45230 -> "45.2k", 345678 -> "346k", 2345678 -> "2.35m"
	 */
	public static String compact(long value)
	{
		final long abs = Math.abs(value);
		if (abs < 1_000)
		{
			return Long.toString(value);
		}
		if (abs < 100_000)
		{
			return trim(String.format(Locale.ENGLISH, "%.1f", value / 1_000.0)) + "k";
		}
		if (abs < 999_500)
		{
			return Math.round(value / 1_000.0) + "k";
		}
		if (abs < 10_000_000)
		{
			return trim(String.format(Locale.ENGLISH, "%.2f", value / 1_000_000.0)) + "m";
		}
		return trim(String.format(Locale.ENGLISH, "%.1f", value / 1_000_000.0)) + "m";
	}

	private static String trim(String decimal)
	{
		return decimal.contains(".") ? decimal.replaceAll("0+$", "").replaceAll("\\.$", "") : decimal;
	}
}
