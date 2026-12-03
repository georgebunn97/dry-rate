package com.dryrate.data;

import com.dryrate.DryRateConfig;
import com.dryrate.Raid;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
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
	/**
	 * Where version 2 kept its data: one entry for every account.
	 */
	private static final String LEGACY_KEY = "data";
	private static final String LEGACY_IMPORTED_KEY = "legacyImported";
	private static final Type LEGACY_TYPE = new TypeToken<Map<String, LegacyImport.LegacyData>>()
	{
	}.getType();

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

	/**
	 * Version 2's data, or null if there is none or it has already been imported. It is left in place so it can be
	 * recovered if needed.
	 */
	@Nullable
	public Map<String, LegacyImport.LegacyData> loadLegacy()
	{
		if (Boolean.parseBoolean(configManager.getConfiguration(DryRateConfig.GROUP, LEGACY_IMPORTED_KEY)))
		{
			return null;
		}

		final String json = configManager.getConfiguration(DryRateConfig.GROUP, LEGACY_KEY);
		if (json == null || json.isEmpty())
		{
			return null;
		}

		try
		{
			return gson.fromJson(json, LEGACY_TYPE);
		}
		catch (JsonSyntaxException e)
		{
			log.warn("Unable to read version 2 dry rate data", e);
			return null;
		}
	}

	public void markLegacyImported()
	{
		configManager.setConfiguration(DryRateConfig.GROUP, LEGACY_IMPORTED_KEY, true);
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
