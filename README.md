# WordEcho

WordEcho is a server-side Fabric 1.21.11 Minecraft AI chat mod. It supports OpenAI-compatible, DeepSeek-compatible, and custom third-party API endpoints.

## Release

- Mod version: `0.1.2`
- Minecraft: `1.21.11`
- Fabric Loader: `0.19.3+`
- Java: `21+`

The release directory contains the ready-to-install JAR, the single-file offline editor, example configuration, and Chinese installation notes.

## Features

- Chat-box conversations with `@AI`, names, and configurable keywords.
- Event-driven replies for death, item changes, movement, joining, combat, advancement, and other events.
- Thinking strength, web search, context limits, daily budgets, personas, rule conditions, and fallback models.
- Built-in Web management service with login, roles, isolated user workspaces, history, audit records, and a Minecraft-only terminal.
- Singleplayer, LAN, dedicated servers, offline-mode servers, and third-party API gateways.
- Configuration compatibility migration from `config/worldmind/` to `config/wordecho/`.

## Files

- `release/WordEcho-0.1.2+1.21.11.jar`
- `release/WordEcho-Editor.html`
- `release/web.example.json`
- `release/使用说明.md`
- `WordEcho-0.1.2.zip`

The Web UI is embedded in the JAR. The standalone HTML editor is only needed for offline configuration editing.
