---
description: Mandatory UI/UX Strategy for :app Benchmark Playground (Jetpack Compose Material 3)
---

# UI/UX Strategy for :app Benchmark Playground

All agents designing, generating, or modifying UI components in `:app` MUST strictly apply the 3-skill strategy adapted from conversation `e43d130f-dda0-46c4-b991-a880e1de4d8e` (`/ui-ux-pro-max`, `/hallmark`, and `/impeccable`):

### 1. Knowledge & Design System Tokens (`/ui-ux-pro-max`)
- **Theme:** High-Integrity Cyber / FinTech Telemetry (Dark Mode First).
  - Background: Deep carbon/obsidian (`#0D1117`, `#161B22`).
  - Surfaces: `#21262D`, outline `#30363D`.
  - Integrity Status: Emerald green (`#2EA043`) for Clean Integrity, Crimson (`#DA3633`) for Frida/Root Tamper Alert.
  - Silicon Accelerator Accents: Electric Cyan (`#388BFD`) for NPU/NNAPI, Amber Gold (`#D29922`) for GPU Vulkan, Slate Gray (`#8B949E`) for CPU Fallback.
- **Typography & Ergonomics:**
  - Numeric Telemetry: `JetBrains Mono` for real-time frame times (ms), P95/P99 latency, FPS, and memory addresses.
  - Interface Labels: `Inter` / System Sans for HUD descriptions and benchmark labels.
  - Touch Targets: Strictly minimum `48dp x 48dp` for all interactive elements.
  - Contrast Ratio: Minimum `4.5:1` (WCAG 2.1 AA) across all text and HUD indicators.

### 2. Anti-Slop Layout Craftsmanship 0 → 1 (`/hallmark`)
- **Banned AI Tropes:**
  - NO generic purple-to-blue gradient cards.
  - NO nested cards-inside-cards or nested rounded containers.
  - NO decorative emoji icons, faux badges, or middle-dot meta strings.
- **Industrial HUD Aesthetics:**
  - Single-screen dashboard fitting all key telemetry above the fold without vertical scroll churn.
  - Real-time video preview surface with clean, single-pixel bounding-box Canvas overlays (zero recomposition overhead).
  - Pinned corner FPS/telemetry sparklines.

### 3. Direction, Hardening & Quality Gates 1 → N (`/impeccable`)
- **Tuning Verbs:**
  - `bolder`: Primary performance metrics (P99 latency, dropped frames count, integrity status).
  - `quieter`: Secondary static hardware specs (SoC model, Android Build ID).
- **State Hardening (`harden`):**
  - Explicit handling of camera permission denied/revoked, camera disconnect, and orientation changes.
  - Empty-state UI with clear instructions before the first 100-iteration benchmark is triggered.
  - Fallback banner if StrongBox is unavailable and standard TEE encryption is active.
- **Quality Gates:**
  - Agents must verify layouts using Nielsen Heuristics (`critique`) and accessibility/recomposition audits (`audit`) before marking Phase 4 tasks complete.
