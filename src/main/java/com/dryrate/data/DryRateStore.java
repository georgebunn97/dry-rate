package com.dryrate.data;

import com.dryrate.DryRateConfig;
import com.dryrate.Raid;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.util.EnumMap;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

/**
 * Saves records against the logged in RuneScape profile, so each account keeps its own streaks.
 */
@Slf4j
@Singleton
public class DryRateStore
{
	private static final String KEY_PREFIX = "record_";

	private final ConfigManager configManager;
	private final Gson gson;

	@Inject
	DryRateStore(ConfigManager configManager, Gson gson)
	{
		this.configManager = configManager;
		this.gson = gson;
	}

	/**
	 * @return whether a RuneScape profile is active to load from and save to
	 */
	public boolean hasProfile()
	{
		return configManager.getRSProfileKey() != null;
	}

	public Map<Raid, RaidRecord> load()
	{
		final Map<Raid, RaidRecord> records = new EnumMap<>(Raid.class);
		for (Raid raid : Raid.values())
		{
			final String json = configManager.getRSProfileConfiguration(DryRateConfig.GROUP, KEY_PREFIX + raid.name());
			if (json == null || json.isEmpty())
			{
				continue;
			}

			try
			{
				final RaidRecord record = gson.fromJson(json, RaidRecord.class);
				if (record != null)
				{
					records.put(raid, record);
				}
			}
			catch (JsonSyntaxException e)
			{
				log.warn("Discarding unreadable dry rate data for {}", raid, e);
			}
		}
		return records;
	}

	public void save(Raid raid, RaidRecord record)
	{
		if (!hasProfile())
		{
			return;
		}
		configManager.setRSProfileConfiguration(DryRateConfig.GROUP, KEY_PREFIX + raid.name(), gson.toJson(record));
	}
}
