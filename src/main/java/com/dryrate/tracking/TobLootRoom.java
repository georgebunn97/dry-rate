package com.dryrate.tracking;

import com.google.common.collect.ImmutableSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.Value;

/**
 * Works out a Theatre of Blood raid's result from its loot room. Every raider gets a chest there, and what each chest
 * shows (the chest object's current form) says whether it's a standard chest, your purple, or someone else's purple.
 * Once a chest has been seen for every raider, the raid is settled, once, until the party leaves the Theatre.
 */
public class TobLootRoom
{
	static final int CHEST_PURPLE_YOURS = 32993;
	static final int CHEST_STANDARD_YOURS = 32992;
	static final int CHEST_PURPLE_OTHERS = 32991;
	/**
	 * Every object that can be a loot room chest, before its current form is known.
	 */
	public static final Set<Integer> CHEST_OBJECTS = ImmutableSet.of(
		33086, 33087, 33088, 33089, 33090, CHEST_PURPLE_YOURS, CHEST_STANDARD_YOURS, CHEST_PURPLE_OTHERS);

	@Value
	public static class Outcome
	{
		boolean teamPurple;
		boolean yourPurple;
	}

	private final Set<String> raiders = new HashSet<>();
	private final List<Integer> chests = new ArrayList<>();
	private boolean settled;
	private boolean entryMode;

	/**
	 * Adds a raider seen in the party this raid. Names are compared ignoring case.
	 */
	public void addRaider(String name)
	{
		raiders.add(name.toLowerCase());
	}

	public boolean isRaider(@Nullable String name)
	{
		return name != null && raiders.contains(name.toLowerCase());
	}

	public int getPartySize()
	{
		return raiders.size();
	}

	/**
	 * Entry Mode can't award purples, so its raids aren't counted.
	 */
	public void setEntryMode(boolean entryMode)
	{
		this.entryMode = entryMode;
	}

	/**
	 * @param chestForm what the chest currently shows, i.e. the object's current form
	 * @return the raid's result once a chest has been seen for every raider, otherwise null
	 */
	@Nullable
	public Outcome onChest(int chestForm)
	{
		if (settled || raiders.isEmpty())
		{
			return null;
		}

		chests.add(chestForm);
		if (chests.size() != raiders.size())
		{
			return null;
		}

		settled = true;
		if (entryMode)
		{
			return null;
		}
		final boolean yours = chests.contains(CHEST_PURPLE_YOURS);
		final boolean purple = yours || chests.contains(CHEST_PURPLE_OTHERS);
		return new Outcome(purple, yours);
	}

	/**
	 * Forgets the raid, e.g. when the party leaves the Theatre.
	 */
	public void reset()
	{
		raiders.clear();
		chests.clear();
		settled = false;
		entryMode = false;
	}
}
