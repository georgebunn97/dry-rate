package com.dryrate;

import com.google.common.collect.ImmutableList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import lombok.Getter;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;

/**
 * The raids this plugin tracks, along with everything needed to recognise their completions and purples.
 */
@Getter
public enum Raid
{
	COX("Chambers of Xeric", "CoX", ItemID.TWISTED_BOW, InterfaceID.RAIDS_REWARDS, InventoryID.RAIDS_REWARDS,
		ImmutableList.of(
			new UniqueItem(ItemID.TWISTED_BOW, "Twisted bow"),
			new UniqueItem(ItemID.KODAI_INSIGNIA, "Kodai insignia"),
			new UniqueItem(ItemID.ELDER_MAUL, "Elder maul"),
			new UniqueItem(ItemID.DRAGON_CLAWS, "Dragon claws"),
			new UniqueItem(ItemID.ANCESTRAL_HAT, "Ancestral hat"),
			new UniqueItem(ItemID.ANCESTRAL_ROBE_TOP, "Ancestral robe top"),
			new UniqueItem(ItemID.ANCESTRAL_ROBE_BOTTOM, "Ancestral robe bottom"),
			new UniqueItem(ItemID.DINHS_BULWARK, "Dinh's bulwark"),
			new UniqueItem(ItemID.DRAGONHUNTER_XBOW, "Dragon hunter crossbow"),
			new UniqueItem(ItemID.TWISTED_BUCKLER, "Twisted buckler"),
			new UniqueItem(ItemID.RAIDS_PRAYERSCROLL_AUGURY, "Arcane prayer scroll"),
			new UniqueItem(ItemID.RAIDS_PRAYERSCROLL, "Dexterous prayer scroll")
		)),
	TOB("Theatre of Blood", "ToB", ItemID.SCYTHE_OF_VITUR_UNCHARGED, InterfaceID.TOB_CHESTS, InventoryID.TOB_CHESTS,
		ImmutableList.of(
			new UniqueItem(ItemID.SCYTHE_OF_VITUR_UNCHARGED, "Scythe of vitur"),
			new UniqueItem(ItemID.GHRAZI_RAPIER, "Ghrazi rapier"),
			new UniqueItem(ItemID.SANGUINESTI_STAFF_UNCHARGED, "Sanguinesti staff"),
			new UniqueItem(ItemID.JUSTICIAR_FACEGUARD, "Justiciar faceguard"),
			new UniqueItem(ItemID.JUSTICIAR_CHESTGUARD, "Justiciar chestguard"),
			new UniqueItem(ItemID.JUSTICIAR_LEG_GUARDS, "Justiciar legguards"),
			new UniqueItem(ItemID.INFERNAL_DEFENDER_HILT, "Avernic defender hilt")
		)),
	TOA("Tombs of Amascut", "ToA", ItemID.TUMEKENS_SHADOW_UNCHARGED, InterfaceID.TOA_CHESTS, InventoryID.TOA_CHESTS,
		ImmutableList.of(
			new UniqueItem(ItemID.TUMEKENS_SHADOW_UNCHARGED, "Tumeken's shadow"),
			new UniqueItem(ItemID.ELIDINIS_WARD, "Elidinis' ward"),
			new UniqueItem(ItemID.MASORI_MASK, "Masori mask"),
			new UniqueItem(ItemID.MASORI_BODY, "Masori body"),
			new UniqueItem(ItemID.MASORI_CHAPS, "Masori chaps"),
			new UniqueItem(ItemID.LIGHTBEARER, "Lightbearer"),
			new UniqueItem(ItemID.OSMUMTENS_FANG, "Osmumten's fang")
		)),
	TFA("Fractured Archive", "TFA", ItemID.OBLIGATOR_UNCHARGED, InterfaceID.TFA_CHESTS, InventoryID.TFA_CHESTS,
		ImmutableList.of(
			new UniqueItem(ItemID.OBLIGATOR_UNCHARGED, "Obligator"),
			new UniqueItem(ItemID.ASCENSION_CROSSBOWS, "Ascension crossbows"),
			new UniqueItem(ItemID.TFA_ZEAL_REWARD, "Horn of Bran"),
			new UniqueItem(ItemID.ZORYAS_TOME_UNCHARGED, "Zorya's tome"),
			new UniqueItem(ItemID.RONDACHE, "Rondache")
		));

	private final String displayName;
	private final String shortName;
	/**
	 * Item shown as the raid's icon in the panel.
	 */
	private final int iconItemId;
	/**
	 * Interface showing the local player's reward chest.
	 */
	private final int rewardInterfaceId;
	/**
	 * Item container holding the local player's reward chest contents.
	 */
	private final int rewardInventoryId;
	/**
	 * Purples from the raid's unique table, rarest first.
	 */
	private final List<UniqueItem> uniques;

	Raid(String displayName, String shortName, int iconItemId, int rewardInterfaceId, int rewardInventoryId, List<UniqueItem> uniques)
	{
		this.rewardInterfaceId = rewardInterfaceId;
		this.displayName = displayName;
		this.shortName = shortName;
		this.iconItemId = iconItemId;
		this.rewardInventoryId = rewardInventoryId;
		this.uniques = uniques;
	}

	/**
	 * Whether the raid awards points that weight your purple chance, so points dry is worth tracking.
	 */
	public boolean tracksPoints()
	{
		return this == COX;
	}

	@Nullable
	public UniqueItem uniqueById(int itemId)
	{
		for (UniqueItem item : uniques)
		{
			if (item.getItemId() == itemId)
			{
				return item;
			}
		}
		return null;
	}

	@Nullable
	public static Raid forRewardInterface(int interfaceId)
	{
		for (Raid raid : values())
		{
			if (raid.rewardInterfaceId == interfaceId)
			{
				return raid;
			}
		}
		return null;
	}

	@Nullable
	public static Raid forRewardInventory(int inventoryId)
	{
		for (Raid raid : values())
		{
			if (raid.rewardInventoryId == inventoryId)
			{
				return raid;
			}
		}
		return null;
	}

	/**
	 * Finds the raid and purple for an item name as it appears in a chat broadcast,
	 * e.g. "Scythe of vitur (uncharged)" or "Twisted bow".
	 */
	@Nullable
	public static RaidUnique findUniqueByName(String chatName)
	{
		final String wanted = normaliseItemName(chatName);
		for (Raid raid : values())
		{
			for (UniqueItem item : raid.uniques)
			{
				if (normaliseItemName(item.getName()).equals(wanted))
				{
					return new RaidUnique(raid, item);
				}
			}
		}
		return null;
	}

	static String normaliseItemName(String name)
	{
		return name.toLowerCase(Locale.ROOT)
			.replace(' ', ' ')
			.replace("(uncharged)", "")
			.replaceAll("[^a-z' ]", "")
			.trim();
	}

	/**
	 * Maps the mode name from a "Your completed X count is: N" message to a raid.
	 * Returns null for modes that cannot award purples (e.g. Theatre of Blood: Entry Mode).
	 */
	@Nullable
	public static Raid fromCompletionName(String name)
	{
		final String lower = name.toLowerCase(Locale.ROOT).trim();
		if (lower.contains("entry mode") && lower.startsWith("theatre of blood"))
		{
			return null;
		}
		if (lower.contains("practice"))
		{
			return null;
		}
		if (lower.startsWith("chambers of xeric"))
		{
			return COX;
		}
		if (lower.startsWith("theatre of blood"))
		{
			return TOB;
		}
		if (lower.startsWith("tombs of amascut"))
		{
			return TOA;
		}
		if (lower.startsWith("fractured archive") || lower.startsWith("the fractured archive"))
		{
			return TFA;
		}
		return null;
	}

	@Override
	public String toString()
	{
		return displayName;
	}
}
