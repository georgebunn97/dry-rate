package com.dryrate;

import lombok.Value;

/**
 * A purple together with the raid it comes from.
 */
@Value
public class RaidUnique
{
	Raid raid;
	UniqueItem item;
}
