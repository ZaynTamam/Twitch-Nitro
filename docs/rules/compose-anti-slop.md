# Jetpack Compose Anti-Slop Design Rules (`twitch-nitro`)

- **Video & Chat First**: The interface recedes so live video and chat are the hero.
- **Color Palette (OLED Carbon)**:
  - Canvas background: `#000000` (player/fullscreen) / `#09090B` (app chrome)
  - Elevated surfaces: `#121215` (surface) / `#18181B` (elevated / sheets)
  - Hairline dividers: `#27272A` (`1.dp` or `0.5.dp`)
  - Text primary: `#F4F4F5` | secondary: `#A1A1AA` | muted: `#71717A`
  - Single restrained functional accent: `#E11D48` (LIVE indicator dot) & `#F4F4F5` / `#D4D4D8` high-contrast monochrome controls (or restrained `#A855F7` only for focused states — NEVER neon purple gradients or glows).
- **Hard Bans**:
  - NO gradients, gradient text, glowing borders, heavy drop shadows, decorative blobs, or decorative pulsing animations.
  - NO emojis in navigation labels, buttons, headers, or empty states.
  - NO wrapping every row in thick bordered cards; use spacing, typography, and hairline dividers.
- **HUD Overlay**: Subtle translucent scrim (`#B309090B`) ONLY on player controls when tapped. Crisp 180–220ms fade transitions.
- **Copywriting**: Direct, concise, human-neutral status messages (e.g., `"No followed channels live."`, `"Stream offline."`, `"Reconnecting to chat..."`).
- **120Hz Performance**:
  - Stable keys (`key = { it.id }`) on every `LazyColumn` item.
  - Immutable `@Immutable` UI models for chat messages and channel rows.
  - Zero allocations or regex parsing inside `@Composable` bodies; pre-parse emote spans in `twitch-core`.
