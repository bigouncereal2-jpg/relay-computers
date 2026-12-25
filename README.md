# Relay Computers

Programmable computers and interactive monitor walls for Minecraft Java 1.20.1 on Forge. Write Python, chat with local Ollama models, approve MCP tool calls and monitor Create factories.

[Download the latest release](https://github.com/bigouncereal2-jpg/relay-computers/releases/latest) · [Factory guide](Factory-guide.md)

![A desktop spanning eight monitors](Monitor-wall.png)

## Install

Import one of the Modrinth packs or put the Forge JAR in your mods folder. Tested with Forge 47.4.16. Create 6.0.8 is optional and enables the factory tools.

**Python runs on your actual computer with your account permissions.** Only run trusted code and configure trusted MCP servers. The approval dialog does not sandbox Python.

Install Python 3.12 for desktop integrations. Check the Python executable in `config/relay/settings.json` after opening a computer. The assistant uses Ollama on localhost and an installed model. Chromium mode uses Edge or Chrome on Windows with a temporary profile. Other platforms use a text reader.

## MCP setup

Relay is an MCP client. It launches local stdio servers automatically when you use **Assistant → Tools** or send a chat request. The bundled clock works without a separate installation.

To run the example MCP server manually from the repository root, use this command.

```sh
python -I src/main/resources/clock.py
```

It waits for newline-delimited JSON-RPC on standard input. To test it directly, paste this line and press Enter.

```json
{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}
```

For in-game use, open a Relay computer once, then check the `mcpServers` section of `config/relay/settings.json`. Keep your existing Python path and port. The default entry looks like this.

```json
{
  "mcpServers": {
    "clock": {
      "command": "@python",
      "args": ["-I", "@clock"]
    }
  }
}
```

Relay replaces `@python` with the configured interpreter and `@clock` with the bundled server. For your own trusted Python stdio server, add a sibling entry with `"command": "@python"` and `"args": ["C:/path/to/server.py"]`. Use an absolute path. Configured servers start before individual tool calls are approved.

For local AI chat, start Ollama if it is not already running.

```sh
ollama serve
```

Select an installed tool-capable model in **Assistant**, click **Tools**, and look for `clock__local_time`. Ask “Use clock__local_time to tell me the current time” and review the arguments before approving.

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

