# Health++ design: Sky Glass

Locked 2026-11-24; written into the app at lock plan step 4 (2026-11-28). Replaces **Instrument** (R6.2); since step 6 (SW1, 2026-12-16) every screen is on the sky
and the old screens and the "Sky (preview)" switch are gone.

The app reads like looking at a clear sky: clean, precise, open. Each screen sits on a live sky drawn from your body (BodySky),
and its content floats on glass over it. The sky is judged first; the glass serves it.

History and measurements: `docs/design-exploration/LOG.md` (R0 → RP4). The prototype (`design-prototype/`) stays the reference:
a change to an approved look goes through a round there first.

## Rules

- **Scene:** the sky renderer draws every screen's background (horizon at 37%, the open calm loch, the two maples, a flat page
  under the cards). No flat shapes, CSS-style gradients or painted assets in its place. The scene's own colours (twilight
  lavender, night ultramarine) live in its shader palettes, not in UI tokens.
- **Hero:** the readiness number large and light on the left of the sky, its word under it, then a small detail line.
  **No bar, no gauge, no arc**, anywhere the sky replaces a screen (`ScoreGauge`, the `StatusChip` bars and rings retire there).
- **Glass by the hour, measured:** which glass, ink and good/bad pair a screen takes is decided by `GlassRule` over the frame
  the renderer just drew (once a sky is complete, then once a minute), never picked by hand.
  - Day (05:45–20:00, dawn and dusk included, DD1/TW1): white glass, 22% or more (as strong as the floor needs: ~34–41% at
    dusk), saturate 1.6, blur 29 dp (SG1: the prototype's 22 px, 30% stronger), no edge, a soft ink shadow; dark ink.
  - Night (20:00–05:45, when the frame chooses it): the land's own hue at Y .02, 22%, saturate 1, blur 29 dp, a faint light edge and top
    highlight, a dark soft shadow; light ink.
  - Nav: its own measured strength, at least 30%.
  - Sky text takes the ink that needs the weaker veil; a veil only when measured (in practice only the ink-swap minutes).
  - The button over the sky: blue, then a white pill, then navy, the first that reaches 3.1:1 against the sky behind it.
  - Android 8–9 (no `wrapHardwareBuffer`): the hour's tint without blur, at a strength measured for 3.0.
- **Contrast floor 3.0:1, measured over the rendered scene** for all text (G2: the user chose the feel over AA 4.5; small text
  below 4.5 at dusk and dawn is accepted); 3:1 for non-text. Never estimated.
- **Colour never carries meaning alone:** good/bad colour only on the glass and always with its word (TR2). By day the day pair
  while it holds 3.0 over the measured glass, else the darker dusk pair; at night the light pair.
- **The moon rule:** sky text keeps left of x 262 of 412 while the moon is up (20:00 → 05:45) and all day on a storm day.
- **Proportions:** radius 26 dp, side margin 12 dp, gap 12 dp, no hairline (3.16). Cards start on the grassy lip, 42% down,
  below the grass: the shore, the lip and the trees' trunks stay in view at rest.
- **Type:** system Roboto (no new font); sizes only from `SkyType`; **no text under 12 sp** (PH1; a test fails otherwise).
- **Motion:** a data sync or the hour changes the sky with a 1.8 s fade once the new sky is complete (1.2 s with reduced
  motion); tilt parallax at a third (M2); under "remove animations" no live layer and no tilt. Scrolling keeps the sky still
  and lifts, blurs and fades the near land over 200 px (SC1), and blurs the **whole sky** with it (SG1): sharp → 10 px → 48 px,
  eased over the same 200 px; the glass follows, so a card is never sharper than the sky beside it.
- **Touch and access:** 48 dp targets, TalkBack labels, the sky explained on tap and in TalkBack text (D4), errors never by
  colour alone.
- **Tokens:** every colour is a `SkyColors` (or, on the old screens, `HealthColors`) token; a test fails on a raw `Color(0x…)`
  anywhere else in `ui/`.

## Tokens

### Glass and ink (`SkyColors`; the rule picks among them)
| Token | Value | Use |
|---|---|---|
| `GlassDay` | `#FFFFFF` at ≥ 22% | day glass |
| night glass | land hue at Y .02, 22% (`GlassRule.landTint`) | night glass |
| `GlassDayShadow` / `…Near` | `#0E2A43` 10% (0 10 28) / 5% (0 1 1) | day shadow |
| `GlassNightEdge` / `…Top` / `…Shadow` | white 10% inset / white 8% top / black 12% (0 10 28) | night edge |
| `InkDayPrimary` / `InkDaySecondary` | `#0E2A43` / `#2E4A62` | day ink (sky text: primary) |
| `InkNightPrimary` / `InkNightSecondary` / `InkNightSky` | `#FFFFFF` / `#C9D7EA` / `#F2F6FB` | night ink |
| `GoodDay` / `BadDay` | `#17703C` / `#B23A2E` | day, dawn |
| `GoodDusk` / `BadDusk` | `#0E5A2C` / `#8A2A20` | dusk, or a day the day pair fails |
| `GoodNight` / `BadNight` | `#7BE3A4` / `#FFA095` | night |
| `ButtonBlue` / `ButtonPill` (ink `#0B3A66`) / `ButtonNavy` | `#0B5FA5` / `#FFFFFF` / `#082F5A` | the button over the sky |

### Shape and space (`SkyShapes`)
| Token | Value |
|---|---|
| `Card` | radius 26 dp |
| `Margin` / `Gap` | 12 dp / 12 dp |
| `LIP` | cards from 42% of the screen height |
| `GlassRule.GLASS_BLUR` | 29 dp, the glass blur (the renderer draws it, the rule measures it) |
| `SKY_TEXT_RIGHT` | 262 / 412 while the moon is up |

### Type (`SkyType`, sp at the 412 dp design frame)
| Token | Size | Weight | Use |
|---|---|---|---|
| `Hero` | 89 | Light, −0.035 em | the readiness number |
| `HeroWord` | 23 | Regular | the hero's word |
| `Measure` | 30 | Light | a measurement in a card (58 bpm) |
| `Value` | 29 | Medium | a tile's value |
| `Title` | 19 | Medium | card titles |
| `Body` / `BodyStrong` | 15 | Regular / Medium | text, list rows |
| `Unit` | 14 | Regular | units beside a measurement |
| `Small` | 12.5 | Regular | secondary lines |
| `Label` | 12 | Regular | tile labels, legends, footnotes: the floor |

## Components (`ui/sky/Glass.kt`)

- `SkyGlass`: one per page on the sky; takes the renderer's glass image and its frame sample, runs `GlassRule`, holds the look.
  Provided through `LocalSkyGlass`.
- `Modifier.skyGlass(glass, look, kind)`: draws glass behind any element (cards; `GlassKind.NAV` for the tab bar).
- `GlassCard`: a card with the measured ink as content colour and `Body` type. `GlassTile`: label, value, detail (good/bad
  colour on the detail, the word always in it). `SkyHero`: number, word, detail on the sky, in the sky ink, inside the moon rule.

Source of truth: `ui/SkyTokens.kt` (`SkyColors`, `SkyShapes`, `SkyType`, `SkyGlassLook`), `ui/sky/Glass.kt`,
`domain/sky/GlassRule.kt`. Tests: `SkyTokensTest`, `GlassRuleParityTest`, `ThemeContrastTest`.

The old screens' tokens (Instrument: `HealthColors`, `HealthShapes`, `HealthType` in `ui/DashboardModels.kt` and `ui/Theme.kt`)
stay until those screens are removed.
