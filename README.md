# Dry Rate Tracker

A RuneLite plugin that tracks how long you've gone without a purple in every Old School RuneScape raid:

- **Chambers of Xeric** (including Challenge Mode)
- **Theatre of Blood** (Normal and Hard Mode; Entry Mode is skipped because it can't award purples)
- **Tombs of Amascut** (every raid level)
- **The Fractured Archive**

## Features

- **Personal dry streak**: completions since a purple in your name.
- **Team dry streak**: completions since anyone in your team got a purple.
- **Chambers of Xeric points dry**: your personal points since your last purple, alongside the raid count. Points
  decide your purple chance in CoX, so for big scaled raids this is the fairer measure. Shown in the panel, the
  end-of-raid message, purple messages and `!drycox`. Points are counted from the first CoX completion after updating.
- **Tracking start KC**: each raid shows the completion count it started tracking from.
- **Purple log**: click a raid in the side panel to expand it. You'll see every purple from that raid with its icon,
  how many you've had in your name and how many you've seen go to others, plus your most recent purples with the KC
  and how long you were dry.
- **Longest streaks**: your longest personal and team dry streaks.
- **Chat summaries**: optionally post your streaks to chat after each raid, and how long you were dry when a purple drops.
- **Chat commands**: type `!dry` in any chat for your streaks in every raid, or `!drycox`, `!drytob`, `!drytoa` or
  `!drytfa` (also `!dry tob` and so on) for one raid. Your own message is replaced with your streaks in your chatbox,
  the same way RuneLite's `!kc` command works. Other players see the command you typed.
- **Per-account data**: streaks are saved against your RuneScape profile, so each account keeps its own.

## How it works

Detection uses the game's own messages and loot interfaces, the same signals RuneLite's loot tracker and other raid
plugins use:

| Signal | Used for |
| --- | --- |
| `Your completed <raid> count is: N` | Counting a completion and its KC |
| Your CoX points (the same value RuneLite's Raids plugin shows) | Personal points dry for Chambers of Xeric |
| `<player> found something special: <item>` | ToB / ToA purples, for you and teammates |
| `<player> - <item>` under *Special loot* | CoX purples, for you and teammates |
| Your reward chest's contents | Confirms purples in your name (all raids) |
| The Fractured Archive's unique chest appearing | Team purple when no broadcast names the item |

Each completion opens a short window, and purples seen inside it belong to that raid. A purple seen just before the
completion message is held until that message arrives, so the order the game prints messages in doesn't matter.
The same purple is never counted twice, even when the chat broadcast and the reward chest both report it.

## Settings

| Section | Setting | Default |
| --- | --- | --- |
| Raids | Track each raid (untracked raids are hidden from the panel) | On |
| Chat messages | Dry streak after each raid | On |
| Chat messages | Purple summary | On |
| Chat messages | !dry commands | On |

Each raid has a **Reset** button in its expanded view if you want to start that raid's tracking again.

## Building

```bash
./gradlew build
```

To run a development client with the plugin loaded:

```bash
./gradlew shadowJar
java -ea -jar build/libs/dry-rate-3.0.0-all.jar --developer-mode
```
