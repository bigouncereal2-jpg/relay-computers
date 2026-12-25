# Relay Computers

Programmable computers and interactive monitor walls for Minecraft Java 1.20.1 on Forge. Write Python, chat with local Ollama models, approve MCP tool calls and monitor Create factories.

[Download the latest release](https://github.com/bigouncereal2-jpg/relay-computers/releases/latest) · [Factory guide](Factory-guide.md)

![A desktop spanning eight monitors](Monitor-wall.png)

## Install

Import one of the Modrinth packs or put the Forge JAR in your mods folder. Tested with Forge 47.4.16. Create 6.0.8 is optional and enables the factory tools.

**Python runs on your actual computer with your account permissions.** Only run trusted code and configure trusted MCP servers. The approval dialog does not sandbox Python.

Install Python 3.12 for desktop integrations. Check the Python executable in `config/relay/settings.json` after opening a computer. The assistant uses Ollama on localhost and an installed model. Chromium mode uses Edge or Chrome on Windows with a temporary profile. Other platforms use a text reader.

## First computer

Place a Relay Computer beside a monitor. Add more monitors facing the same direction to expand the display. Right-click a monitor with an empty hand to take control. Click a field to type. Right-click again or press Esc to exit. For remote displays, connect HDMI to the computer and power to an outlet.

## Vault display

Use Factory Link on the computer and then a Create item vault. Run this in the Python app for port 1 and the largest connected monitor.

```python
import factory
factory.show_vault(port=1, monitor=1)
```

![Live vault totals and capacity](Vault.png)

## Build

Use JDK 17 and run `./gradlew build` or `.\gradlew.bat build` on Windows. The JAR appears in `build/libs`.

Relay Computers is all rights reserved. The included Forge license and credits apply to Forge components.
