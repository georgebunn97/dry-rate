package com.dryrate.data;

import com.dryrate.RaidMode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A purple seen at the end of a raid, either in the local player's name or a teammate's.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurpleDrop
{
	public static final int UNKNOWN_ITEM = -1;

	/**
	 * Item id of the purple, or {@link #UNKNOWN_ITEM} when we only know the team received one.
	 */
	private int itemId;
	/**
	 * Name of the player it went to, or null when unknown.
	 */
	private String receiver;
	/**
	 * Whether it went to the local player.
	 */
	private boolean mine;
	/**
	 * Completion count of the raid it dropped in.
	 */
	private int kc;
	/**
	 * Mode of the raid it dropped in, which {@link #kc} counts, or null when unknown (drops from before modes were
	 * tracked, or raids whose mode wasn't seen).
	 */
	private RaidMode mode;
	/**
	 * Completed raids without a team purple before this one.
	 */
	private int teamDryBefore;
	/**
	 * Completed raids without a personal purple before this one (only meaningful when {@link #mine}).
	 */
	private int personalDryBefore;
	/**
	 * Epoch millis.
	 */
	private long timestamp;
	/**
	 * Personal points earned in raids without a purple before this one, or null when points weren't tracked
	 * (other raids, teammates' purples, or drops from before points tracking was added).
	 */
	private Long personalPointsDryBefore;

	public boolean isKnownItem()
	{
		return itemId != UNKNOWN_ITEM;
	}
}
