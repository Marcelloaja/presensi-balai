# Design Direction: Presensi Balai

Reading this as: Daylight utility control app for an intern commuting in rainy weather on a Xiaomi Redmi Note 12 Pro, in a crisp high-contrast daylight utility style, dial ENERGY 1 / RHYTHM 2 / MOTION 1.

## Dial & Levers
- **ENERGY 1**: Calm, factual, zero marketing fluff. One glance shows whether auto-attendance is armed, how far the user is from the office, and today's attendance status.
- **RHYTHM 2**: Primary status & action hero card on top (focal point), followed by compact permission/readiness checklist rows, an inline live-webview/test sheet, and a bottom configuration block. Sections vary structurally (hero status -> checklist -> action/log).
- **MOTION 1**: No pulsing dots, no floating cards, no endless loops. Only standard Android ripple/press feedback and state changes.

## Color Palette (2 core + 1 accent + neutrals)
- **Background**: `#F8FAFC` (daylight slate-white, avoids sterile flat white while staying readable outdoors)
- **Card Surface**: `#FFFFFF` with `1dp` `#E2E8F0` border (flat structural separation instead of heavy shadows)
- **Primary Core (Authority/Header)**: `#1E3A8A` (deep navy matching Balai Bahasa web header)
- **Deliberate Accent (Key CTA & Armed State)**: `#0F766E` (Teal 700, 5.48:1 contrast with `#FFFFFF` text for WCAG AA compliance)
- **Text Primary**: `#0F172A` (>15:1 on white)
- **Text Secondary**: `#475569` (~7.5:1 on white)
- **Status Semantics** (paired with explicit text labels, never color alone):
  - Ready / Success: `#0F766E` text on `#CCFBF1` tint
  - Warning / Permission Needed: `#B45309` text on `#FEF3C7` tint
  - Error / Failed: `#B91C1C` text on `#FEE2E2` tint

## Typography
- System `sans-serif` / `sans-serif-medium` for outdoor readability on Redmi Note 12 Pro.
- `tnum` (tabular numerals) for time (`06:00 - 07:30`), distance (`m`), and accuracy (`m`) so numbers never jitter when GPS updates.
