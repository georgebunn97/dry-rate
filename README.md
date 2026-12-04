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

Each raid is counted from the signal that settles its result, so your streak never updates before you know whether
there was a purple:

| Raid | Counted when | Purple for the team | Purple in your name |
| --- | --- | --- | --- |
| Chambers of Xeric | The completion message (`Your completed ... count is: N`) | A `<player> - <item>` line under *Special loot* | The same line naming you |
| Theatre of Blood | A chest has been seen for every raider in the loot room | Any raider's chest showing purple | Your chest showing purple |
| Tombs of Amascut | You reach the Tomb | The sarcophagus showing purple | No reward chest showing a key |
| The Fractured Archive | The loot room's braziers light | The purple brazier flame | No standard vault chest for you |

Other signals fill in the details:

| Signal | Used for |
| --- | --- |
| `Your completed <raid> count is: N` | Labelling ToB, ToA and TFA raids with their KC (if it isn't seen, the next KC is assumed) |
| Your reward chest's contents | Naming your purple |
| `<player> found something special: <item>` and *Special loot* lines | Naming teammates' purples, only for players in your party |
| Your CoX points (the same value RuneLite's Raids plugin shows) | Personal points dry for Chambers of Xeric |

Each raid is counted once. Theatre of Blood resets when the party leaves the Theatre, Tombs of Amascut when you're back
in the raid's other rooms, and The Fractured Archive on each visit to its loot room. Entry Mode Theatre of Blood and
spectators in The Fractured Archive aren't counted. The same purple is never counted twice, even when a broadcast and
the reward chest both report it.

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
