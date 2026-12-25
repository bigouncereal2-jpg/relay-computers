# Relay Computers for Forge 1.20.1

The Factory app, Factory Link and Factory Output appear when Forge loads Create. The tested combination uses Create 6.0.8 and Forge 47.4.16. Use the same mods on the client and server.

## Stop a conveyor when a vault is full

1. Put a Create clutch in the drive shaft that powers the conveyor. Place a Factory Output beside that clutch. Keep other sources of redstone away from the clutch.
2. Select Factory Link. Right-click a Relay Computer, then a vault, then the Factory Output. The messages should assign the vault to port 1 and the output to port 2.
3. Right-click the computer again with the tool to finish. Switch to an empty hand. Right-click a monitor to toggle control, or right-click the computer for the full-screen desktop.
4. Open **Factory → Live**. Check the port numbers and the item IDs. Choose **Rules**, enter the following rule and press **Apply**.

```text
when count(1, minecraft:iron_ingot) > 64 then stop(2) else run(2)
```

At 65 iron ingots the output powers the clutch and stops the drive. At 64 or fewer it releases the clutch. To leave a gap between stopping and restarting, replace the rule with two lines.

```text
when count(1, minecraft:iron_ingot) >= 128 then stop(2)
when count(1, minecraft:iron_ingot) <= 32 then run(2)
```

When neither condition matches, the output holds its previous level. Rules run in order every four game ticks. Later matching level commands take priority. Use **Stop** to disable rules and clear all outputs. Clearing a signal lets a standard clutch transmit rotation again.

## More examples

Each example assumes a compatible sensor on port 1 and a Factory Output on port 2.

| What to do | Rule |
|---|---|
| Detect more than 20 diamonds on the entire belt | `when count(1, minecraft:diamond) > 20 then on(2) else off(2)` |
| Pulse a funnel or redstone mechanism as brass reaches one belt segment | `when present(1, create:brass_ingot) == 1 then pulse(2, 8)` |
| Reverse a gearshift above 80% inventory fullness | `when fill(1) > 80 then reverse(2) else forward(2)` |
| Switch a pump clutch above 8 buckets of water | `when fluid(1, minecraft:water) > 8000 then stop(2) else run(2)` |
| Turn on a lamp when a tank is below 10% | `when tank(1) < 10 then on(2) else off(2)` |
| Send analog strength 7 at a given signed shaft speed | `when rpm(1) >= 32 then signal(2, 7) else off(2)` |
| Warn when the kinetic network is overstressed | `when stress(1) == 1 then on(2) else off(2)` |
| Trigger a 20-tick pulse on a redstone rising edge | `when redstone(1) > 0 then pulse(2, 20)` |

Omit the item or fluid ID to count all contents. Use `>`, `>=`, `<`, `<=`, `==` or `!=`. Use a separate line per action. Pulses last 1 to 1200 ticks and temporarily override the normal output. A very fast item may pass a segment between samples.

## Dashboard

### Vault display

Link the computer to a Create item vault with Factory Link. Open the Python app on the computer and run this once.

```python
import factory

factory.show_vault(port=1, monitor=1)
```

Set `port` to the vault number in **Factory → Live**. Monitors are numbered from 1, largest wall first. For equal sizes the order is by position (Y, then Z, then X). Running the display command alone leaves existing automation intact. Use a separate run for `factory.install` or `factory.stop`.

The gauge shows storage fullness by stack size. The center number counts individual items. The bottom line counts completely empty slots, so a partially filled stack can still accept items even with zero free slots. The bars in Contents show the share of the total item count. Click **Checks** to see automation and watch conditions, then **Vault** to return.

### Choosing a display

Open **Dashboard** on the PC to select a powered monitor or wall. Opening it on a monitor uses that display directly. The dashboard stays on the selected screen while you use other apps on the PC. Select **Desktop** on that screen to return to the shared desktop.

Use the arrows to switch between linked devices. Scroll over the contents or conditions to page through each list. The total includes all contents. The breakdown shows the eight most abundant types. Readings update about once per second.

**Factory → Rules** accepts display-only checks alongside automation. Add the lines below to your existing rules and press **Apply**. Replacing the whole program also replaces any existing automation.

```text
watch count(1, minecraft:iron_ingot) > 64
watch fill(1) >= 80
```

These lines need only the linked vault. They show the current reading and a TRUE or FALSE result without a Factory Output. The dashboard also shows conditions from active automation rules. A port number after the comparison identifies the controlled output.

## Python

The existing Python app can read a snapshot from the linked computer and install a persistent rule. Only run code you trust. Python executes on your PC.

```python
import factory
print(factory.count(1, "minecraft:iron_ingot"))
limit = 64
factory.install(f"when count(1, minecraft:iron_ingot) > {limit} then stop(2) else run(2)")
```

`factory.devices` contains the readings at program start, refreshed in Minecraft about once per second. The snapshot lists up to eight distinct item IDs and eight fluid IDs per device. The native rules evaluate the complete contents. Pass multiple strings to `factory.install` for several lines. Use `factory.stop()` to clear outputs. The last request is submitted after a successful Python exit. Check Factory for the result.

## Controls and limits

- Right-click a monitor once to enter desktop mode. Click a field and type. Ctrl+L selects the browser address bar. Right-click again or press Esc to return to Minecraft.
- Use a Factory Link on the computer, then sneak-click a linked target to unlink it. Unlinking stops the program. Use Live to check the remaining port numbers.
- Each computer supports 16 ports within 32 blocks and up to 32 rules. You must be within 40 blocks to apply a program. The first player who links a device controls edits, along with operators.
- Applied rules are saved with the world and run while the computer and required devices are powered and loaded. Power loss or a missing required sensor stops the program. Check the devices and press Apply again. No chunks are force-loaded.
- A Factory Link uses two diagonal ingredients, copper at the upper right and redstone dust at the lower left. A Factory Output uses copper in the corners, redstone dust along the edges and iron in the center.
