package com.dryrate.data;

import com.dryrate.DryRateConfig;
import com.dryrate.Raid;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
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
 * <p>
 * The key names and the JSON field names of {@link RaidRecord} and {@link PurpleDrop} are how saved data is found
 * again after an update. Renaming any of them loses every user's data, which is what DryRateStoreTest guards against.
 */
@Slf4j
@Singleton
public class DryRateStore
{
	static final String KEY_PREFIX = "record_";
	/**
	 * Unreadable saves are copied here before anything can overwrite them: backup_TOB_1764700000000.
	 */
	static final String BACKUP_PREFIX = "backup_";
	/**
	 * Where version 2 kept its data: one entry for every account.
	 */
	static final String LEGACY_KEY = "data";
	static final String LEGACY_IMPORTED_KEY = "legacyImported";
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

	static String key(Raid raid)
	{
		return KEY_PREFIX + raid.name();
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
			final String json = configManager.getRSProfileConfiguration(DryRateConfig.GROUP, key(raid));
			if (json == null || json.isEmpty())
			{
				continue;
			}

			final RaidRecord record = decode(json);
			if (record != null)
			{
				records.put(raid, record);
			}
			else
			{
				// The next save would overwrite this, so keep a copy that can be recovered by hand or by a later fix
				final String backupKey = BACKUP_PREFIX + raid.name() + "_" + System.currentTimeMillis();
				configManager.setRSProfileConfiguration(DryRateConfig.GROUP, backupKey, json);
				log.warn("Unreadable dry rate data for {} was backed up to {}", raid, backupKey);
			}
		}
		return records;
	}

	/**
	 * @return the record, or null if the JSON can't be read
	 */
	@Nullable
	RaidRecord decode(String json)
	{
		try
		{
			return gson.fromJson(json, RaidRecord.class);
		}
		catch (JsonParseException | IllegalStateException e)
		{
			log.debug("Unable to read dry rate record", e);
			return null;
		}
	}

	String encode(RaidRecord record)
	{
		record.setFormatVersion(RaidRecord.FORMAT_VERSION);
		return gson.toJson(record);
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
		catch (JsonParseException | IllegalStateException e)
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
		configManager.setRSProfileConfiguration(DryRateConfig.GROUP, key(raid), encode(record));
	}
}
