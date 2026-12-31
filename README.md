# BountyChain

A Paper 1.21+ Minecraft minigame plugin where players are linked in a circular hunting chain. Every player hunts one target while being hunted by another — eliminate your target, relink the chain, collect streaks and bounties, and be the last player standing.

## Features

- **Circular Hunt Chain**: Shuffles all Survival players in the world (minimum 3 players) into a closed loop where each player hunts the next. Eliminating a player automatically relinks their hunter to the eliminated player's target.
- **Target Tracking**:
  - Boss bar showing your current target.
  - Undroppable tracking compass that periodically updates to your target's location.
  - Warden heartbeat proximity cue that beats faster and louder as your hunter gets closer.
- **Kill Rewards & Bounties**:
  - Eliminating your assigned target awards **2 Golden Apples**, **1 Diamond**, and **4 Wind Charges**.
  - **3 kills**: Server-wide kill-streak announcement.
  - **5 kills**: Places a public bounty (**12 Golden Apples**, **10 Diamonds**, **24 Wind Charges**) on the player's head (drops on the ground if they die without a killer).
  - **10 kills**: Publicly broadcasts the player's coordinates every 5 minutes.
- **Match Flow & Safety**:
  - Random async spread across the starting world border with starter gear (compass + 16 cooked beef).
  - Configurable PvP grace period (including tamed pet damage protection) and shrinking world border.
  - Portal travel is disabled during matches.
  - Eliminated players, disconnectors, and late joiners are placed into Spectator mode.
  - Automatically restores the world border when the match ends or is stopped.

## Commands & Permissions

| Command | Description | Permission | Default |
| --- | --- | --- | --- |
| `/bounty start` | Starts a Bounty Chain match in your current world (requires 3+ Survival players). | `bounty.admin` | `op` |
| `/bounty stop` | Stops the active match and restores the world border. | `bounty.admin` | `op` |

## Configuration

Generated at `plugins/BountyChain/config.yml`:

```yaml
border-start: 2000
border-end: 100
grace-seconds: 300
shrink-after-seconds: 1200
shrink-duration-seconds: 1800
compass-update-seconds: 30
heartbeat-range: 80
```

| Key | Description | Default |
| --- | --- | --- |
| `border-start` | Initial world border diameter (in blocks). | `2000` |
| `border-end` | Final world border diameter after shrinking. | `100` |
| `grace-seconds` | Duration (in seconds) before PvP is enabled. | `300` |
| `shrink-after-seconds` | Delay (in seconds) before the border begins shrinking. | `1200` |
| `shrink-duration-seconds` | Time (in seconds) it takes the border to shrink to `border-end`. | `1800` |
| `compass-update-seconds` | How often (in seconds) tracking compasses update. | `30` |
| `heartbeat-range` | Distance (in blocks) at which a player hears the heartbeat of their hunter. | `80` |

## Building

Requires **Java 21** and **Maven**.

```bash
mvn clean package
```

The compiled plugin JAR will be created in `target/BountyChain-1.0.jar`. Place it in your Paper 1.21+ server's `plugins/` directory.

## License

This project is licensed under the [MIT License](LICENSE).
