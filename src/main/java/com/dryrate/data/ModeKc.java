package com.dryrate.data;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The completion counts seen for one mode of a raid, e.g. Theatre of Blood: Hard Mode.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModeKc
{
	/**
	 * Completion count of the first raid tracked in this mode.
	 */
	private Integer startKc;
	/**
	 * Completion count of the most recent raid tracked in this mode.
	 */
	private Integer lastKc;
}
