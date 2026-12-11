# Dry Rate Tracker

RuneLite Plugin Hub plugin (`dry-rate-tracker`) tracking purple dry streaks for CoX, ToB, ToA and TFA.

## Testing

- `./gradlew build` compiles and runs every test. It must pass before any change is finished or committed.
- A Stop hook (`.claude/hooks/run-tests.sh`) runs `./gradlew test` automatically whenever code under `src/` changed,
  and sends Claude back to fix any failures.
- `DryRatePluginEventsTest` drives the whole plugin with game events; add a case there for any new behaviour or for a
  real chat line that was parsed wrongly.

## Saved data

Users' streaks are stored in RuneLite config under group `dryrate`, keys `record_<RAID>` (per account), as JSON of
`RaidRecord` / `PurpleDrop` / `ModeKc`. Never rename those keys, the `Raid` or `RaidMode` enum constants or any stored field: it makes existing
data unreadable. `DryRateStoreTest` fails if that happens. For an intentional format change, bump
`RaidRecord.FORMAT_VERSION` and convert older saves when loading.

## Shipping

The hub builds with `build=standard`, so `build.gradle` changes (e.g. test libraries) don't affect it. Releases are
made by pointing `commit=` in `plugins/dry-rate-tracker` of runelite/plugin-hub at the new commit.
