# Drop 2048

Working title of the design doc was *Cascade*. The app is **Drop 2048**; the engine module is
`:libraries:cascade`, because the template already owns the name `drop2048`.

This document is the design source of truth. It starts from `cascade-game-spec.md` v1.0 and
differs from it in three ways: it resolves the open questions, it cuts v1 down to a shippable
loop, and it says how the thing is actually built on this template. Where a number appears here
and in the original spec, this one wins.

**Every number is a starting assumption to be tuned against the balance harness (see 4) and then
against real play data. None of them are truths.**

---

## 0. Status

**Feature complete, 2026-09-11.** Every chunk in `BUILD-PLAN.md` has landed. The full gate is
green: **1,017 tests, 0 failures, 0 skipped**, both platforms building, detekt clean, R8 validated.

The game is playable end to end: tutorial, Endless, persistence with mid-cascade resume, stats,
achievements, platform leaderboards, sharing, settings with the five palettes and the
accessibility block, launch gates, remote config, telemetry, ads, Pro, and a debug menu. The Daily
Challenge was built in C6 and removed on 2026-09-20 by owner ruling (**D27**).

**What is not done, and none of it is code:**

- **No audio.** The playback path is live on both platforms with per-cascade-step pitch; the sample
  bank does not exist. See `OWNER-TODO.md`.
- **iOS is compile-verified only.** Nothing has ever been rendered or run on it — the screenshot
  harness is Robolectric. Ads and billing are unwired there (and, deliberately, *incapable* of
  paying out rather than merely absent). Blocked on `xcode-select`.
- **Placeholder art.** Every icon surface still reads "YOUR APPS IMAGE HERE".
- **No store accounts**, so no live ad units, no purchasable IAP, no Game Center boards.

See `ORCHESTRATION.md` for where every decision came from and what it cost.

## 1. Pitch

A block falls into a narrow grid. You steer it. When it lands on a matching number the two
combine and double. Chains trigger chains. Build to 2048 and the row detonates. Blocks fall
faster as you go. Fill the grid and you're stacked out.

Tetris skeleton, 2048 brain.

## 2. v1 scope

**In.** Endless mode on one board. Every merge, cascade and burst rule. All three specials. The
rising spawn floor. Tutorial. Stats. Achievements.
Platform leaderboards. Full settings including accessibility. Pro IAP. Rewarded continue and
rewarded double-coins-equivalent. Interstitials under the section 12 gating. Debug menu.

**Out of v1, on purpose.**

| Cut | Why |
|---|---|
| Coins as a currency | Coins exist only to buy powerups and cosmetics. Both are cut, so the currency has no sink and would be a ledger with nothing to spend it on. |
| The five purchasable powerups | The largest single chunk of work in the spec, and the loop has to prove itself without them first. Freeze, Hammer, Bomb, Reroll and Undo are all designed against a board state the engine already exposes, so they are additive later, not a rewrite. **Undo ships anyway** as a debug and QA affordance, because the engine gets it for free (see 5.6). |
| Narrow and Wide boards | Each is a separate leaderboard, separate high score, separate balance curve. Triples the tuning surface to answer a question nobody has asked yet. |
| Cosmetic themes | The colorblind palettes ship as accessibility settings, not as purchases. |
| Zen mode | It is a one-line change to the engine (never tick) and a Pro perk. Add it when Pro exists and someone asks. |
| Goal levels | Already v2 in the original spec. |

**The consequence for monetization.** With coins and powerups gone — and the Daily's second
attempt gone with the mode (**D27**) — Pro's value is: no ads, all palettes, two continues
instead of one. That is thinner than the original spec's Pro and it needs to be priced honestly.
$2.99, not $3.99, until Zen and the powerup economy land. **The price is worth another look now
that Pro is three things rather than four**; D27 deliberately did not move it in passing.

## 3. Board

**5 columns x 8 rows.** Row 0 is the top. **Settled in C3 on device; fixed for v1.**

The mockups drew 5 x 7. Both were built and played on an iPhone 16e. The case for 7 was that it
draws bigger blocks; it does not. At five columns the cell size is set by the **width** of the
phone, not its height, so 7 rows drew a cell about 3% larger and turned the rest of the height
into gutter above and below the stack. Seven costs a full row of reaction time in the danger
state and buys nothing.

`board.rows` stays a remote-config key so the question can be reopened with real data. The high
score table is not comparable across dimensions, so it does not move mid-version.

### 3.1 Row zero

Row 0 is a normal cell during play. Blocks pass through it and may rest there while a cascade
resolves.

**Stacked out:** after a resolution phase completes fully (every merge, every burst, all
gravity), if any cell in row 0 is occupied, the run ends. Not during. The distinction matters
and is the single most common way this genre gets it wrong.

Row 1 becoming occupied after a resolution triggers the danger state (see 8.3). One full row of
warning.

### 3.2 Coordinates

`(col, row)`, `(0, 0)` top-left, row index increases downward, gravity pulls toward increasing
row.

### 3.3 Where a block enters

**A uniform random column, always at row 0.** Owner ruling, 2026-09-20 (D26). It was the middle
column until then.

The column is drawn from the run's own RNG inside the spawn draw, not from anywhere else, because
SPEC 4.1's seed-plus-inputs property is what undo, save/resume, replay and bug
reports all stand on.

Nothing constrains the draw against the board and nothing needs to: 3.1 ends the run when row 0 is
occupied after a resolution, so row 0 is empty in every column by the time anything spawns. The
engine keeps its `SPAWN_BLOCKED` fault as the guard on that reasoning rather than making the fault
unreachable by re-drawing.

Measured at 10,000 clocked runs per policy: the greedy policy's median level fell 19 to 18, its
2048 rate 2.31% to 1.79%, and the share of drops that did **not** reach the column the policy asked
for — the one clocked number 4.4 calls pressure rather than theatre — went 2.36% to 4.49%. Full
numbers in `decisions.md` D26.

## 4. The engine

This is the whole game and it is the part that has to be right before anything is drawn.

### 4.1 Everything is a pure function of state and a seed

`:libraries:cascade` has **zero dependencies**, no coroutines, no clock, no logging, no Compose.
It is a value-in, value-out state machine:

```
GameState  x  Input  ->  Transition(newState, transcript, events)
```

`GameState` is a `@Serializable` immutable data class holding the grid, the falling block, score,
level, blocks dropped, draws made, and the RNG state. There is no next queue and no hold slot;
D11 cut both, and with them the reason to draw a block before it spawns. The RNG is a
splitmix64 carried *inside* the state, not injected. A `GameState` plus a sequence of `Input`s
determines the entire run, byte for byte, on every platform.

Six things fall out of that one decision, and they are why it is made:

- **Undo** is `states[n - 1]`. No inverse operations, no restoring a burst by hand.
- **Save and resume mid-run** is serializing one object.
- **The balance harness** (4.4) can play a hundred thousand runs headless in seconds.
- **The debug menu's "replay last run with the same seed"** is free.
- **A bug report** can attach a seed and an input log, and the bug reproduces exactly.

The drop timer, animation, audio and haptics all live *outside* the engine, in the ViewModel and
the UI. The engine has no idea time exists; it advances one tick when told to.

### 4.2 The transcript

`RESOLVE` does not return a board. It returns a **transcript**: an ordered list of resolution
steps, each one a merge, a burst, a bomb detonation or a gravity settle, tagged with its cascade
step number, the cells involved, and the points awarded.

The UI animates the transcript. The engine is already done by the time the first block moves on
screen. This is what makes "input during resolution is ignored" free rather than a special case,
makes the cascade-step audio pitch (see 9) a trivial `transcript.map { it.step }`, and makes the
whole of section 6's algorithm testable without a renderer.

**The transcript carries more step kinds than the four named above**: survival, level up and
board cleared are steps too, tagged with cascade step 0. That is deliberate.
It buys the invariant `next.score == previous.score + transcript.points` after every transition,
which is asserted over a whole run. The alternative was a second scoring channel that the floating
numbers on screen could drift away from. Anything that awards points goes down this one channel.

### 4.3 Merge rules

The priority order and the initiation rule are unchanged from the original spec. The merge
*position* rule was changed once, in the ruling recorded below, because the original contradicted
itself. **All of it is now fixed and not negotiable once shipped.**

**Priority order**, first match only, never up:

1. Down
2. Last input direction this drop (skipped if the player never moved it)
3. Left
4. Right

**Only a block that just moved or was just created by a merge may initiate.** Two blocks sitting
untouched never spontaneously combine. This is the rule that keeps the board legible: the player
is the cause of every change.

Resolution loop, per cascade step: merge phase (queue ordered bottom-to-top, then left-to-right),
then burst phase, then gravity, then the queue becomes the newly merged plus everything gravity
moved. Blocks that gravity moved use priority Down, Left, Right; there is no "last input
direction" for them. Terminate when the queue is empty. **Hard cap of 100 steps**, and hitting it
is an error the engine reports, not a silent break.

**New block position: the partner's cell.** One rule, both orientations.

The original spec had two rules ("the lower cell if vertical, the initiating block's cell if
horizontal") and then contradicted itself in its own worked example, which put the new 8 in the
left cell — the partner's. Only the worked example produces the cascade the design was pitched
on.

They unify. A vertical merge's "lower cell" *is* the partner's cell, because the initiator falls
onto the partner from above. Stating it as the partner's cell in both orientations is one rule
instead of two, matches both worked examples, and makes a horizontal merge pull the result toward
the match, which is what makes chains happen. Section 21 says chains are what the game is for.

Ruled 2026-09-09. This is a merge rule, so it is now fixed.

**Worked example.** A 4 lands between two 4s, with an 8 already sitting below the left one. `v` is
the block the player dropped.

```
        v
.  4    4    4   .          .  4    4    4   .          .  .    8    4   .
.  8    S    S   .          .  8    S    S   .          .  8    S    S   .
   before                      landed                      step 1: merged left
```

The landing 4's priority order is Down (a Stone, not eligible), then Left. The left 4 is the
partner, so the new 8 lands in **its** cell, directly above the existing 8.

```
.  .    8    4   .          .  .    .    4   .
.  8    S    S   .          .  16   S    S   .
   step 1                      step 2: cascades down
```

Step 2: the 8 that step 1 created is in the queue, its Down is the 8 below, and they make a 16 in
the lower cell. The right 4 is never touched — first match only. Two merges, and the chain the
design is pitched on.

Move the pre-existing 8 under the *landing* cell instead and the same drop produces one merge and
stops, because the new 8 goes to the partner's cell and is then diagonal to it. Both arrangements
are pinned as tests (`PriorityOrderTest`) so this rule cannot change quietly.

### 4.4 The balance harness

`tools/balance` (JVM only, ships nothing, build-time only, same shape as Sodogku's
`tools/level-generator`).

It plays runs headless with a set of scripted policies and prints distributions. The policies are
deliberately dumb, because the question is not "can a perfect player win", it is "does the board
clog":

- **Random**: uniform column. The floor. If this reaches level 6 the game is
  too easy.
- **Greedy**: takes the immediate merge if one exists, else the emptiest column.
- **Lookahead-1**: greedy, but plans one block ahead. **Since D11 this policy cheats**: the
  block it looks at is not shown to the player and is not even drawn until the current one lands.
  It is kept as the ceiling — SPEC 4.4 asks whether the board clogs against something better than
  anyone will play — and must not be quoted as a prediction of play.

It reports, per policy, over 10,000 runs: median and p90 level reached, the distribution of
**highest tier reached**, cause of death, cascade depth histogram, and the **clutter metric**
(count of number blocks on the board with no matching partner anywhere, sampled every 10 drops).
Section 19 of the original spec names clutter as the early warning for a mistuned spawn floor.
Here it is measured before a single frame is rendered.

**"Highest tier" always means reached during the run, never on the board at the end.** A 2048
bursts its own row, so it is never at rest when a run ends; the literal reading reports 0% for the
game's defining moment. Every place that asks this question uses the same reading: the harness
here, `run_record.highest_tier` (11), "BIGGEST" on the stacked-out sheet (8.4), and the weekly
distribution (17).

**Clutter counts number blocks only.** Stones and inert Wildcards are excluded on purpose. Clutter
exists to warn that the *spawn floor* is mistuned, and Stones arrive from the special rate rather
than the spawn table, so folding them in blurs two causes into one number that cannot diagnose
either. If board congestion needs measuring, that is a second count of permanent obstructions, not
a change to this one.

The harness and the live telemetry in 17 must compute clutter from **the same function in
`:libraries:cascade`**. The entire value of the metric is that offline and live numbers are
directly comparable.

It used to count the drops whose block exceeded the cap 5.3B would impose at *landing* time, which
was 0.02% of Greedy's drops while the cap was read two drops early. D11 moved the draw to spawn
time, so that count can now only ever be zero and the counter was removed with it. A metric that
cannot report anything but zero is worse than no metric.

The harness is how the spawn table in 5.3 gets its real numbers. **It has been run and the table
below is the one it measured** — see `BUILD-PLAN.md`'s C1a outcome for the full distributions and
the three alternatives that were rejected.

**The clock is optional and both halves are kept.** Clock-free, every policy places a block in the
column it wants at every level, and everything it reports is a ceiling for an unhurried player.
C1c added a `PlayerProfile` — a decision time and a tap rate — and a simulation of 5.5's drop
timer and 6's controls, so a policy that cannot reach its preferred column in the time it has
takes the best one it can reach. Running both is what says how big the ceiling was: three levels
of median for Greedy and Lookahead-1, and a third off the 2048 rate. Numbers in `BUILD-PLAN.md`
C1c.

**D11 moved less than expected, and not where expected.** C1e re-ran everything. Outcome
distributions are unchanged clocked and clock-free, to within about half a percentage point — and
that residual is the spawn draw moving to spawn time, not the drop control, because a drop control
decides *when* a block locks and never where. What moved is the wall clock: a level-1 drop is 0.96s
for a player who taps ▼ against 4.15s for one who never does and 0.54s under the hard drop that no
longer exists.

The clocked half also reports, per level, the share of drops the lock delay placed rather than a
drop input, the share where the policy did not get the column it asked for, and the **slack** —
how long the policy sat with nothing to do while the block kept falling. The last of those is the
only one that is not near zero in the opening, and it is what 5.5's early band was retuned on.

**`--specials-from` is the fourth dial and the only one that the engine can see.** Added by D26 to
answer whether 5.2's three specials arrive too late. `--decision-millis` and `--tap-millis` model
the player and cannot move the determinism digest; this one is `special.firstLevel` and travels
inside `EngineConfig`, so a run played under it is a run under a different config and its numbers
compare to a default one's only through this harness.

**Reading a level number off this harness after a `blocksPerLevel` change is a trap.** A cheaper
level is not a lower difficulty, so the median level rises when the game gets harder. D26's sweep
reads run length, tier ceiling and time-to-level instead, and it is the only honest way to read
that table.

**Every clocked number is conditional on `decisionMillis`, and that constant is unmeasured.** Swept
from 150ms to 500ms it moves Greedy's median level by five and its 1024 rate by a factor of three —
more than the clock itself and more than the spawn table. Until 17's telemetry answers it, no
clocked median should be quoted more precisely than "about twenty".

## 5. Blocks

### 5.1 Values

Powers of two, 2 through 2048. 2048 is terminal: it cannot exist at rest because creating it
bursts its row. 4096 is unreachable by design.

Every tier has a distinct color **and** the number printed on the face, always. Color is never
the only signal.

### 5.2 Specials

Special blocks arrive as the falling block, replacing a value block. They cost nothing and are
not powerups.

| Block | Behavior | From level | Rate |
|---|---|---|---|
| **Wildcard** | On landing, merges with the first neighbor found via the priority order and takes that neighbor's value doubled. Value blocks only: it skips Stones and other Wildcards. With no eligible neighbor it rests inert. **Wildcard merges are symmetric**: a value block landing beside a resting Wildcard merges with it too. | 5 | 3% |
| **Bomb** | Does not merge. Destroys itself and its four orthogonal neighbors, then gravity and normal cascade resolution continue. | 8 | 3% |
| **Stone** | No value, cannot merge, cannot be destroyed except by a Bomb or a row burst. | 12 | 5% |

Suppressed for the first three drops of a run, and never two specials back to back.

A Wildcard next to a 1024 makes a 2048 and bursts the row. That is intentional and it is the
moment people screenshot.

**Asked whether they arrive too late, measured, and kept where they are** (D26, 2026-09-20). The
sweep decomposes cleanly and the two halves point opposite ways:

- **Wildcard and Bomb are not a difficulty lever.** Moving them to 3 and 5 changes nothing outside
  noise, which is right for two blocks that are gifts.
- **The Stone is the whole effect, and it is aimed at the wrong end of the run.** 12 to 10 halves
  the 2048 rate (1.79% to 0.84%) and pushes the share of runs ending at 256 from 20% to 36%, while
  buying **zero** seconds off time to level 4. It makes the late game harder; the complaint was
  about the early game, which 3.3 and 5.5 answer instead.

`special.stone.firstLevel` is a live remote key (10), so this is a console push whenever it is
wanted, priced at roughly half the 2048 rate per two levels. Moving the compiled default would move
`EngineConfig.Default` and the digest with it — a permanent cost for a dial that already turns.

### 5.3 Spawn values

Two constraints stack, and together they are the most important numbers in the game.

**A: the level table.** Weighted draw.

| Level band | 2 | 4 | 8 | 16 | 32 | 64 |
|---|---|---|---|---|---|---|
| 1-3 | 65% | 35% | | | | |
| 4-6 | 35% | 45% | 20% | | | |
| 7-9 | 10% | 45% | 35% | 10% | | |
| 10-12 | | 30% | 40% | 25% | 5% | |
| 13-15 | | 15% | 35% | 35% | 15% | |
| 16-18 | | | 25% | 35% | 30% | 10% |
| 19+ | | | 15% | 30% | 35% | 20% |

**B: the board-aware cap.** The spawned value may not exceed `max(4, highestOnBoard / 16)`.
Clamp down to the highest allowed tier when the draw exceeds it.

A is what makes 2048 reachable inside one run instead of a thousand-merge grind. B is the safety
valve that stops a 64 landing on a board of 2s.

**The cap is evaluated when the block spawns**, against the board it will land on. The board only
changes at a lock, so those are the same board and the rule is exact.

It used to be evaluated two drops early, at the moment a block entered the next-block preview: a
preview that can still change is a lie, so the value had to be fixed before it could be shown.
That was the *only* reason, and D11 removed the preview. C1a measured the staleness it cost at
0.02-0.04% of drops (L20), so this simplification is expected to change nothing observable; what
it removes is a caveat, not a bug.

**Measured, not guessed.** Every number here predates the 4.3 merge-position ruling, so C1a
re-measured it against the shipped engine over 10,000 runs per policy and kept it. Greedy reaches
a median level of 22 with 34% of runs passing 1024 and 3.8% bursting; a softer ramp costs almost
the entire tail past 1024 and buys no survival, because the spawn table sets the tier ceiling and
the board geometry sets the level. Numbers in `BUILD-PLAN.md` C1a.

Those are the clock-free numbers and they are ceilings. With C1c's clock in the loop the same
table gives Greedy a median level of **19** with 26% of runs passing 1024 and 2.2% bursting, which
is still inside both of 17's failure modes. The table was re-read against the clocked numbers and
kept again.

**This whole table is a remote-config key** (see 10). It will be wrong on launch day and the fix
should not need a store release.

### 5.4 Next and hold — struck (D11)

The next-block preview and the hold slot are **cut**. The design handoff, which governs
interaction, says both "were tried and cut. Don't reintroduce them."

This section said the two-block preview was non-optional. It was the load-bearing claim behind
three other things, and all three moved with it: the spawn draw now happens at spawn time (5.3),
the HUD has no chips (8.1), and the engine's `Input` alphabet lost `Hold` and gained `Nudge` (6).
Section 18.11's "hold on the first drop" edge case went with it.

**D21 took `Nudge` back out again.** The preview and the hold stay cut; what returned is hard
drop, which is the same `Input.Lock` the engine has always had. See 6.

### 5.5 Level and speed

Level increases every **15 blocks dropped**. No cap. Blocks dropped is the clock, not score:
score scales superlinearly with skill and would punish good players with runaway speed.

**It was 20 until the owner's 2026-09-20 ruling** that the game does not get hard quickly enough
(D26). 15 takes a hard-dropping player to level 4 in 27.1s against 36.1s, shortens the median
greedy run from 355 drops to 317, and thins the 2048 rate from 1.79% to 1.29%. 12 was measured and
rejected: it takes the Random policy's median to level 6, which 4.4 reads as the game being too
easy. That reading would be wrong — a cheaper level is not a lower difficulty, and **every level
number in this document became 25% cheaper on that date** — but a tripwire that has to be explained
away every time it fires is one nobody reads.

C1c measured this exact change and left it alone. What changed is not the numbers, which
reproduced to the digit, but that the digest was moving for 3.3 anyway, so the cost C1c was
weighing against was already being paid.

| Level | ms per row |
|---|---|
| 1 | 400 |
| 2-4 | 370, 342, 316 |
| 5-8 | 292, 270, 250, 232 |
| 9-12 | 216, 201, 187, 175 |
| 13-16 | 164, 154, 145, 137 |
| 17-20 | 131, 126, 122, 118 |
| 21+ | 115, minus 2 per level, floor 90 |

**This table is D33's, cut after 0.4.0.** The owner played 0.4.0 and ruled that the blocks fall too
slowly. Level 1 went from 500 to 400, so a block crosses the eight rows in 3.2 seconds instead of 4,
and the middle levels arrive about two levels sooner. The floor and the tail step did not move. The
table through 0.4.0 was `500, 470, 440, 410, 380, 350, 325, 300, 270, 245, 220, 200, 185, 170, 158,
148, 140, 133, 127, 122, 118`. The history below is about that table and the one before it, and its
figures were measured on them.

**The floor is load-bearing.** Past roughly
level 20 speed stops being the pressure and the rising spawn floor carries the difficulty.
Without the floor this stops being a puzzle and becomes a reflex test, which is a different and
worse game.

**Levels 1-8 were re-cut in C1c and the rest of the curve was left alone until D33.** They were
`700, 620, 550, 490, 430, 380, 340, 300`. C3 played the shipped screen and reported the opening as
slack; the clocked harness in 4.4 then measured it, and the diagnosis and the fix came apart:

- The timer never took a block off the player in the opening. Over 200,000 level-1 drops, the
  share placed against the policy's choice was **0.00%**, at every level of the first sixty drops
  and for every policy.
- The experience behind the complaint is real and is **dead time**, not pressure. Having decided
  where the block goes, the policy then waited **4.8s** at level 1, 3.9s at level 2 and 3.3s at
  level 3 for it to arrive. A 500ms opening cuts that to 3.5 / 3.0 / 2.7s.
- Everything else was **identical to the digit** across the old curve, a 600ms one and this one:
  median and p90 level, drops, the whole tier distribution, cause of death, cascade depth and
  clutter. The early curve is a pacing dial, not a difficulty dial.

So this change is a feel change made on a measurement that says its risk is zero, and it is not
claimed to make the game harder. **The lever that would is `blocksPerLevel`**, which was measured
here, left alone here, and taken in D26 once the owner ruled and once the digest was moving anyway.

**Three layered pressures, as amended twice.** Space (L1-18) and obstacles (L19+, where Stones
appear and the burst becomes the only way to survive).

Time used to be explicitly not one of them, on the argument that "on five columns with a centre
spawn, a block is at most two columns from anywhere, which the measured player covers in 370ms
against a budget that never falls below about 780ms even at the speed floor". **3.3 made that
sentence false on purpose.** The worst case is now four columns, which is 730ms of tapping and
deciding against a budget that reaches 720ms at the floor, so time does bite late — and the
measured share of drops that miss their column doubled. It is still true that 6's drop control, not
the curve, sets how fast a run goes.

**The curve was kept at 500ms through C1e, D21 and 0.4.0, and the pacing column is hard drop's.**
A level-1 drop takes **0.54s** for a player who uses ▼ against **4.15s** for one who never does,
and time to level 4 is **33s** against **223s**. C1e measured the intermediate nudge at 0.96s and
88% of the gap; D21 returns the game to the fast end of that bracket, and no balance pass was
re-run for it because a drop control moves the wall clock and nothing else (L40).

Two things follow. The curve matters *less*, not more, because ▼ rather than gravity carries the
block for anyone who uses it. And a faster opening was measured
(`400, 385, 370, 355, 340, 325, 312, 300`) and rejected — it changes no outcome column and flattens
the first band's acceleration from 40% to 25%. What is left of the opening's dead time belongs to a
player who never presses ▼, which is a tutorial problem (13), not a curve problem. Full tables in
`BUILD-PLAN.md` C1e.

**D33 replaces that rejection.** It was made on measurements that found speed to be pacing and
nothing else, which is still what they say. The owner's objection after playing 0.4.0 was to the
pacing itself. D33's curve also opens at 400 but keeps accelerating, 42% across levels 1 to 8, where
the rejected one slowed its climb to rejoin the old curve at level 8. It has passed the harness tests
and has not been played. If the game also needs to get harder, `blocksPerLevel` is still the lever.

### 5.6 Undo

The engine keeps a bounded ring of the last 8 pre-drop `GameState`s. In v1 undo is **not a player
feature**; it is the debug menu's step-back and the crash-recovery path. When the powerup economy
lands, the Undo powerup is a call to an API that already exists and is already tested.

Undo is a full snapshot restore, so a burst is restored correctly by construction. Undo on the
drop that ended the run is refused: Continue exists for that.

## 6. Controls

**Drag is the default** (owner ruling, 2026-09-20). Touch anywhere on the board, slide
horizontally, the falling block tracks your finger's column. The handoff makes it absolute from
the grab point rather than incremental. A downward flick is the hard drop, measured from the
highest point the finger has reached rather than from the touch — otherwise sliding the block over
first, which is the gesture the game is built on, closes the window before the flick starts.

**Buttons shipped first** and were the default until that ruling, matching the mockups: fixed
left, right and drop controls along the bottom. They are the easiest scheme to drive from an
automated test, which is what they were the default for while the loop was being tuned. They are
one switch away — "Show arrow buttons" in Settings, which is `Drag` against `Both` and is worded
as what appears on screen rather than as the name of a scheme. Nothing should be built that
assumes the row is present.

The arrow row had a **left-handed mirror** until the owner ruling of 2026-09-20 removed it, along
with the setting it hung off. ◀ is on the left, always.

**Tap Column** is v2 unless it is cheap once Drag exists.

Universal, all schemes:

- **Ghost outline** showing the exact landing cell. On by default, toggleable.
- **Hard drop (▼, or a downward flick)** sends the block to the bottom of its column and locks it
  there, in one press. It pays `2 x rowsSkipped` (see 7). **D21**, from playing it: the expectation
  at that control is "send this tile down", D11's two-tick nudge was not that, and the hold that
  produced soft drop was where the bug was.
- **There is no soft drop.** It was a hold of ▼, and holding is a mode. D21 deleted it along with
  `EngineConfig.nudgeRows` and `speed.softDropMsPerRow`. One input, one meaning.
- **Lock delay** of 150ms at the resting cell before locking, allowing a last-instant column
  change. **One reset per drop**, so it cannot stall.
- **Input during resolution is ignored.** Cascades play out uninterrupted. **Amended in C3:** no
  input reaches the engine mid-cascade, but the *last sideways move* is held and applied to the
  block that spawns afterwards. Discarding it turned out to be a different rule and a bad one —
  on device, every move tapped in the beat after a block landed vanished and the new block went
  straight down the middle. The drop is deliberately not buffered: replaying it would commit a
  block to a board the player has not looked at yet.

A block locking in a full column lands in row 0, resolution runs, and if row 0 is still occupied
the run ends. No special case.

**System back does nothing while a block is falling or a cascade is playing.** Added in C3a on an
owner ruling: the game screen is the launch destination, so back closed the app mid-drop. It does
not pause either — a gesture made by accident should not stop the clock and raise a menu. Back on
the pause overlay closes it. The start overlay and the stacked-out sheet are not the board and are
left to the system.

## 7. Scoring

| Event | Points |
|---|---|
| Hard drop | `2 x rowsSkipped`, zero when the block was already resting |
| Merge producing V | `V x cascadeStep`, step capped at 10 |
| Row burst | `5000 + 250 x blocksCleared` |
| Bomb detonation | `50 x blocksDestroyed` |
| Level up | `100 x newLevel` |
| Survival | `10 x level` per block dropped |
| Board cleared | `1000`, plus a distinct sound |

Deep chains must dwarf flat play or nobody builds for them. A five-step cascade ending in a 512
is worth 2560 for that step alone, on top of everything under it.

The cascade multiplier **does not reset across a burst**. Merges caused by post-burst gravity keep
counting up.

**Exactly one row pays for an input, and it is the hard drop.** D11 struck the bonus when it cut
hard drop, and D13 declined to hand it to the ▼ nudge; **D21 reinstated both**, because the bonus
was always paying for *commitment* and a hard drop is the commitment it was paying for. A nudge
could be pressed again a moment later, so per-row would have rewarded the tap; a hard drop is one
press per block, so it rewards the decision.

It cannot become a strategy. On a 5x8 board the ceiling is seven skipped rows, so a drop is worth
at most **14 points** against merges worth hundreds and a burst worth 5,000 — a whole level of
maximal hard drops is worth less than one chained merge. And a lock the player did not hurry skips
no rows and emits no step at all, so the bonus can never pay for the lock delay expiring.

Every other row of this table pays for something that happened on the board, and
`noTouchOfTheBoardScoresAnything` pins it. (Original spec's open question 5 is resolved.)

**Survival on a drop that levels up pays the level the block was dropped at**, before advancement.
The drop was survived under the old level's speed, so that is the level it earned. The level-up
bonus for the new level is awarded on the same drop and is where the new level shows up.

**Bomb detonation counts neighbours only, not the bomb itself.** That is what makes 18.4's "a bomb
with no neighbours scores nothing" fall out of `50 x blocksDestroyed` instead of needing a special
case. Read the two together or they look like they disagree.

## 8. In-run presentation

### 8.1 HUD

The mockups show score and best top-left, level with a progress bar top-right, pause button, and
the board filling the rest. The conflict this section used to describe — nowhere to put the next
preview or the hold slot — **is gone rather than solved**: D11 cut both chips. The two rows stay:

- **Row one:** SCORE left, abbreviated and counting up; BEST right, smaller and secondary.
- **Row two:** `LEVEL n` with its thin bar taking the free width, then pause at the far right.

Two rows rather than one, which is the one place this departs from the recommendation. Score,
best and level are three numbers of unpredictable width; on one row a preview chip is pushed
sideways by a score rolling from 9,999 to 10,240, so the preview moves while the player is
reading it. The second row costs about 40dp of a screen where the board turned out to be
width-bound anyway (see 3), so it is height that had nothing else to do.

No powerup tray in v1, which is what buys the space.

Nothing else on screen. No banner ad. No timer bar. No clutter.

### 8.2 Cascade feedback

`CHAIN x2` floats over the board at the merge that caused it, per the mockups, scaling with the
step number. This is the visual half of the thing section 22 says to keep; 9 is the audio half.

### 8.3 Danger state

Triggered when any cell in row 1 is occupied after a resolution. Row 0 gains a pulsing red
border, the background desaturates slightly, music shifts to the tense variant, one light haptic
on entry. Cleared automatically when row 1 empties.

### 8.4 Pause and stacked out

Pause halts the drop timer and **blurs the board**, so the layout cannot be studied while paused,
exactly as the mockup draws it. Options: Resume, Restart, Settings, How to Play, Quit. Quit
**always** asks first (owner ruling, 2026-09-20): it ends the run, there is no undo, and it sits a
thumb-width from Restart. The setting that let a player skip the question is gone. Auto-pauses
on backgrounding, calls and notification interaction. A cascade in progress when the app
backgrounds is snapshotted and completes on resume before input is accepted.

Game over reads **"Stacked out"**, with score, biggest tier, and a single primary button that
says **"Drop again"**. Continue and any ad offer sit below it, never above.

## 9. Audio and haptics

**The merge sound is pitched up per cascade step.** This is the most important audio decision in
the game. A six-step cascade should be an ascending musical run that is a reward on its own. It
is one of the two things section 22 says to keep if everything else is cut.

Effects: spawn (subtle), move per column (very short click), hard drop (the press, heavier than a
move), lock
(soft), merge
(pitched by step), merge into 256+ (heavier, distinct), row burst (the longest sample in the
game), bomb, danger enter/exit, stacked out, level up, UI tap and back.

Music: one track, three intensity layers keyed to level bands, plus a filtered variant for the
danger state, ducking under the burst.

Haptics: light on move and lock, medium on merge, heavy on 256+ merges, bombs and level ups, a
sustained pattern on the burst, a sharp double on stacked out. All respect the Off / Light /
Strong setting and the OS setting.

**These five intensities need a platform haptics abstraction, not Compose's.** Compose
Multiplatform exposes two `HapticFeedbackType` values; Sodogku collapses four game events onto
them and it is the ceiling it hit. Drop 2048 needs expect/actual over Android `VibrationEffect`
composition and iOS `UIImpactFeedbackGenerator` plus Core Haptics for the sustained burst pattern.
The burst haptic is half of what section 21 says makes this game feel good, so it is not a corner
to cut.

Sound and haptic ship as **one `Cue`**, never as two calls that can drift apart. `Cue.Merge` at
cascade step 4 is a single call that knows its pitch offset and its buzz.

The burst is the release valve for the whole game. Do not undersell it.

**The playback path is built and the samples are not.** C3a put a real engine behind `SoundPlayer`
on both platforms — Android `SoundPool`, iOS pooled `AVAudioPlayer` — pitched per cascade step by
playback rate, wired to the effects switch, and covered by tests that pin which cue fires at which
transcript step. What is missing is a sample bank, which is the owner's and is the only remaining
step: one `.ogg` per `Sound`, named after its `key`, in a folder called `audio` —
`libraries/ui/src/androidMain/assets/audio/` on Android and the app bundle on iOS. A sample that is
absent is logged by name at launch and leaves that one effect silent; nothing else changes. See
`SoundBank`'s KDoc and `decisions.md`.

The music track and its intensity layers are not built either, and are not a sample bank. **There
is no music switch in Settings.** One was persisted and rendered from C11; nothing anywhere read
it, because there is no music system for it to switch off. The owner removed it on 2026-09-20. A
switch that changes nothing is worse than an absent feature, because the player believes they
turned something off. If the track is ever built, the switch comes back with it and not before.

## 10. Remote config

The server and admin console stay for exactly this reason. The rule from Sodogku applies: **the
binary must be fully playable with the server unreachable**, so every key has a compiled-in
fallback and remote values only ever override.

Keys for v1:

| Key | Why it is remote |
|---|---|
| `spawn.table` | The single highest-leverage number in the game and it will be wrong at launch. |
| `spawn.cap.divisor` | The safety valve's aggressiveness. |
| `speed.curve` and `speed.floorMs` | Where the game stops being a puzzle. |
| `special.rates` and `special.firstLevel` | Per type. |
| `board.rows` | Settles the 7-vs-8 question post-launch with data. |
| `level.blocksPerLevel` | The clock. |
| `ads.interstitial.*` | Every gate input in 12.3: session run count, cooldown, days-since-install suppression. |
| `ads.enabled`, `ads.rewarded.caps` | Kill switch and per-placement caps. |
| `ads.banner.enabled` | The banner under the board (D28), on its own key so killing it does not take the rewarded continue with it. Off gives the strip back to the board, which is also what a no-fill does. |
| `pro.upsell.enabled` | The Settings entry and the stacked-out card. **`pro.price.tier` was here and is gone** (D25): the product id is a store operation, and a remote one could revoke a paid entitlement. |
| `feature.leaderboards` | Kill switch for anything with a platform dependency. **`feature.dailyChallenge` was here and is gone** (D27), with the mode it switched. |

**Never remote:** the merge priority order, the resolution algorithm, the burst rule, scoring
formulas. Changing those mid-flight silently invalidates every high score on the board.

## 11. Persistence

Room, in `:libraries:storage:impl` which owns the `AppDatabase`, with DAOs contributed from the
owning library per the template's rules.

| Table | Holds |
|---|---|
| `run_record` | One row per completed run: score, level, blocks placed, duration, highest tier, cause of death, longest cascade, bursts, seed. This table is the stats page and the analytics backup. It carried a `mode` column until D27; schema 9 drops it, and the `'DAILY'` rows with it, in a hand-written migration. |
| `achievement_fact` / `achievement_unlock` | One row per finished run, and one per badge already announced. The engine shape is Sodogku's; the columns are this game's. The facts overlap `run_record` on purpose and are not a join onto it — a badge's evidence must not disappear with a row it never owned. |

In-progress run lives in `AppData` (the template's `AppCache`) as a serialized `GameState` plus
the transcript-in-flight flag, not in Room. It is one value, it is overwritten constantly, and it
is worthless once the run ends.

**`SAVE_FORMAT_VERSION` is bumped when the blob changes shape *or* when the engine changes what it
does with a blob of unchanged shape.** The second clause is D26's: the spawn column became random
and not one byte moved, so a stale blob would have decoded perfectly into a run that finished under
rules its first half never saw. A run restored into the wrong rules is worse than a run lost,
because nothing on screen says so. The cost is one in-flight run per release that lands an engine
change. Version 8 is D27's: `mode` and `dailyDate` left the blob, and a version 7 blob is refused
rather than resumed because it may be a Daily run on a board this build no longer has.

Best scores are derived from `run_record`, not stored separately. One source of truth.

## 12. Monetization

**Pro, one-time IAP.** Removes all interstitial advertising permanently, unlocks every palette,
and gives two continues per run instead of one. $2.99 at v1 scope (see 2). It was four things
until D27 removed the Daily's second attempt. Rewarded video stays available to Pro holders as an
opt-in, because removing it is taking something away.

Upsell surfaces: a small persistent entry in Settings, one non-modal card on the stacked-out screen
at most once per session, and a quiet line beside the rewarded continue. Never a full-screen popup
on launch.

The card is additionally gated on this player having **actually been shown an ad** (2026-09-20,
D28). Its copy is "Tired of the ads?", and 12.3's gates mean a new player reaches several
stacked-out screens before the first interstitial, so without the gate the card's first appearance
was reliably a lie. An interstitial that was shown or a banner that filled both count; a rewarded
ad does not, because the player asked for it and Pro does not remove it.

**Rewarded video**, all player-initiated:

| Placement | Reward | Cap |
|---|---|---|
| Continue after stacked out | Clears the top three rows, drops level by one, resets the drop timer to the start of its interval, preserves score. | 1 free per run, a 2nd at higher friction, hard cap 2 |

Double-coins and free-powerup placements are cut with the economy.

**Interstitials.** Every one of these must hold: stacked-out screen only and only after the
player dismisses the results; never during a live run, not once; not before the 4th run of a
session; 180s minimum since the last one; never within 45s of a rewarded ad in either direction;
suppressed entirely for the first 3 days after install; preloaded, and skipped silently if not
ready rather than showing a spinner.

**Banners: one, conditional.** This section said "Banners: none" until 2026-09-20, when the owner
overturned it deliberately. The reasoning behind the old rule is not discarded, it is answered, and
D28 has the full trade including the principle that was spent to buy it. The rule now:

- Below the board, and **only where the arrow row is not**. A player with `ControlScheme.Buttons`
  or `Both` never sees one, because the strip the banner uses is the strip the arrows use.
- **Remote-controlled** by `ads.banner.enabled` (SPEC 10), separately from `ads.enabled`, so it can
  be killed without taking the rewarded continue with it.
- **Removed by Pro**, consistent with Pro removing interstitials.
- **The board takes the strip whenever the banner is absent, for every reason it can be absent.**
  No fill, a network error, either key off, Pro, or a platform with no ad SDK. The slot occupies no
  layout space at all until an ad is really on screen, so there is one rule rather than a list, and
  no dead space is ever reserved for an ad that does not arrive. This reverses the old section's
  "its space is reserved from app launch so nothing moves": reserving is what makes the absence
  permanent.
- Whether one may appear is decided at a **run boundary**, never mid-run, which is what is left of
  the old rule's real objection: a banner that moves the board under a falling block reads as the
  game cheating.

**The governing principle:** the player never sees an ad they did not choose while a run is
alive. Everything else here is negotiable. That is not. The banner is the closest thing to an
exception the app has, and it is not one: it is chosen in the sense that matters, because it stands
in the space the player told the game they were not using, it is off for anybody who turned the
arrows on, and it never appears or disappears while a block is falling.

**Built in C10.** Six rulings the section did not make, all in `decisions.md`. The load-bearing
ones: there is now **one** `ProEntitlement` (`Entitlements` in `:libraries:billing`) because the
two that existed could never agree and the debug grant silently failed to reach one of them;
interstitials are their own type with one caller rather than a third placement, so the governing
principle has no expressible call site to violate; and SPEC 12's "2nd at higher friction" is
implemented as *not offered* — the sheet carries it and the player has to reach for it. A third
ruling, that a Daily run is never offered a continue, went with the mode in D27.

Every gate in 12.3 is a branch of one pure function (`InterstitialPolicy`), with a test per rule
against a positive baseline that does show. The 8-second countdown is a ViewModel rule rather than
an animation, which is also what lets the offer be screenshot-tested at all.

**Ads are visible in a debug build (C15).** A **house network** draws the ad
itself — a full-screen placeholder labelled NOT A REAL AD, naming the placement,
with a countdown and an early close — so every surface above can be looked at on
a device without a fill, a network, or waiting out the install grace. It is a
`debugImplementation` of `:apps:compose` and therefore absent from every release
artifact; `verifyNoHouseAdsInRelease` fails the build if that changes. The debug
menu can force either format, reports the gate's own inputs and the named reason
an interstitial was refused, and writes local overrides for every remote key —
which is what makes an interstitial reachable by hand at all.

**iOS serves no ads yet.** The Android network is real (AdMob + UMP); iOS falls through to a
binding that answers `NotShown` and **cannot** report a reward. Sodogku shipped an iOS stub that
paid out for free and every log read it as a watched ad; this one is honest, and the rewarded
call sites pay the player anyway because that is a deliberate rule applied to a real outcome.
`OWNER-TODO.md` carries what iOS needs.

## 13. Onboarding

First launch drops straight into a scripted run. No menus, no video, no wall of text. The timer
is frozen throughout.

**The frozen timer is what teaches the drop control, and that is the whole design.** With gravity
switched off, the player's own drop input is the only thing that moves a block downward, so they
cannot reach the end of six drops without using it and never once watch a block come down on its
own. C1c measured whether a player reaches for the drop control at 223 seconds against 33 to reach
level 4 (L29) — a bigger lever on the opening than the drop clock, the spawn table and every
speed-curve change combined. A tutorial that *mentions* the control teaches a fact; one that
cannot be finished without it teaches a habit, and the habit is what the number is about. Built in
C5.

**The mechanism is untouched by the control it names.** Since drag became the default (SPEC 6)
the drop is a downward flick and there are no arrows on screen, so no line of the script names
one. The three beats that name a control have a second version for a player who has switched the
arrow row back on: under `Buttons` the board refuses drags outright, so telling that player to
drag is telling them to do something the game ignores. The script itself — the drops, the boards,
the order — is the same either way, because the habit is what is being taught and the habit is not
a button. A beat's **focus** names a role rather than a widget for the same reason: "the drop
control" is the ▼ button when there is one and the board when the drop is a gesture over it.

**Amended by D21: one input per drop, not several.** The drop is a hard drop, so drop 1's two drop
beats collapsed into one — "do it again" is not something you can ask of a control that finishes
the drop the first time. The mechanism is untouched and the script is a beat shorter.

1. One 2 spawns at the far edge, one 2 is already placed, and **the cell the block has to reach is
   outlined on the board**. "Put it on the outline." They steer it there and merge it — and the
   same drop introduces the drop control, because it is the only way to land it.

   **The block spawns somewhere it is not being asked to be, and the drop is refused until it is
   there** (owner ruling, 2026-09-20). Until then the block spawned in the landing column and
   every allowed column resolved identically, so the first instruction the game gives could be
   satisfied by doing nothing — and the first thing the player learned was that the card can be
   ignored. This is the one drop pinned to a single cell rather than to a range of equivalent
   ones; the restriction belongs to the drop, not to the beat, so the beat that follows cannot
   undo it.
2. Drops 2-4 are the drop control again, until it is a habit. They build to 16. **Amended in
   C5**: this step used to introduce "the Next preview and hard drop", and D11 cut both. D21 put
   hard drop back, so the slot now teaches exactly what SPEC 13 originally wanted it to.
3. Drop 5 is pre-seeded so a single placement triggers a 3-step cascade. Zero explanation. Let
   them watch it.
4. Drop 6 is pre-seeded with a 1024 next to two 512s. They trigger a 2048 burst on their sixth
   ever drop. Full spectacle.
5. Timer unfreezes. "Now for real." Endless begins at level 1, at score zero. The scripted run is
   never recorded and never written to the saved-run store.

Skippable from drop 3. Replayable from `GameRoute(replayTutorial = true)`, which is Settings'
entry point when C11 builds Settings. Hold is struck with D11.

**Specials get no contextual tooltip** (owner ruling, 2026-09-16, against this section's original
"one contextual tooltip the first time they become relevant"): Wildcard, Bomb and Stone read for
themselves, and a first-seen tooltip system is a lot of machinery for three faces. If a beat for
them is ever cheap inside the script it can go there; it is not built as a separate mechanism.

Because the engine is seeded and pure, the tutorial is a list of forced `GameState`s and asserted
inputs, which makes it testable rather than a pile of UI flags. Each scripted drop also carries
the **columns the block may occupy**, chosen so that every allowed placement resolves to the same
board: without that, drop 5's showpiece cascade is one mis-steer away from never happening. Drop 1
is the exception and carries a **target cell** instead — the range there is the path the block may
travel, not a set of equivalent endings, because a lesson about aiming cannot be one you pass
without aiming.

There is no separate onboarding screen. C5 deleted `:features:onboarding` rather than renaming it
— the tutorial is this screen with the clock off, so a welcome screen with a Play button in front
of it was a second front door to one room.

## 14. Daily Challenge — struck (D27)

**Removed on 2026-09-20, by owner ruling.** One seed rotating at 00:00 UTC, one attempt a day, a
rewarded ad for a retry, Pro getting two, a streak with milestones at 3, 7, 14 and 30 days. It was
built in C6, shipped, and is gone.

Nothing of it survives: `:features:daily`, the `daily_result` table, `dailySeedFor` and its stride
and salt, `GameMode` itself, the `DailyRetry` rewarded placement, `feature.dailyChallenge`,
`ads.rewarded.dailyRetriesPerDay`, the two streak achievements and the second Pro attempt. The
sections it touched — 2, 10, 11, 12, 15, 17 — say so where it matters. `decisions.md` holds the
full removal under **D27**, including the schema 9 migration and why two achievements were deleted
rather than left unearnable.

**What stays worth knowing, because the reasoning outlived the feature:**

- **A shared seed does not make scores comparable.** D19 said a Daily score could not be ranked
  against an Endless one; D24 found the harder half — two players who both play a shared seed
  perfectly do not tie, they differ by spawn luck. That is why there was never a Daily board, and
  it is the argument to reach for the next time a "same board for everyone" mode is proposed.
- **A pinned `EngineConfig` is a permanent cost.** D18 pinned the Daily to `EngineConfig.Default`
  so two players on the same day got the same board, which put the whole of that record on the
  list of things a release cannot move. No Daily score was ever recorded, so the pin cost nothing
  in the end — but it was a live constraint on the balance work for four chunks. A mode that
  freezes the numbers is not cheap just because the engine is already seeded.
- **The mode discriminator is what spreads, not the screen.** See D27.

## 15. Meta

**Stats.** Runs played, high score, average, highest level reached, highest tier, total merges,
total blocks placed, longest cascade, most bursts in a run, lifetime bursts, total playtime — all
derived from `run_record`. C6 added a Daily streak section beside them, folded out of
`daily_result` rather than out of `run_record` and kept apart for that reason; D27 deleted both
the section and the table.

The high score is the page's headline. It was labelled "best endless run" to tell it from a Daily
score and the owner asked for it back as "high score" on 2026-09-20, the Daily having gone. The
**highest level reached** landed with it, and is a different quantity from the highest tier:
levels advance on blocks dropped, so a level is a survival record and a tier is an achievement
one, and a run can set either without setting the other.

**Achievements**, exactly 22, on the engine shape ported from Sodogku. First merge, reach 64,
first burst, two bursts in a run, 5-step cascade, 10-step cascade, clear the board, reach level 20,
500 blocks in one run, burst a row with three Stones, Wildcard into a 2048, survive 10 drops in the
danger state, plus five score and five playtime milestones.

It was 24. The 7-day and 30-day streak badges counted `daily_result`, so D27 deleted them with the
mode rather than leave two tiles nobody could ever move. Their Game Center ids were never created,
which is the only reason deleting an id was affordable here — see D27, and drop the two lines from
`OWNER-TODO.md`'s achievement list.

The coin payouts attached to achievements in the original spec are cut with the economy. They
unlock, they post to the platform, they do not pay. Posting to the platform is `AchievementPlatformSync`,
added by D24; the first release of this section had the badges and no reporting at all.

**The five score targets are derived, not written down.** Each is the score a run is guaranteed to
have banked by the time it reaches a given level — survival plus level-up bonuses out of 7's
table — so they move with the coefficients instead of going stale behind them. C9 ruled it in
`decisions.md`; Sodogku shipped the typed version and stranded three badges behind a rescale.

D26 is the first thing to exercise that and it cost no edit: `blocksPerLevel` went 20 to 15, which
feeds `floorScore`, so all five rungs re-priced themselves. The chosen **levels** — 5, 10, 15, 20,
25 — still stand against the re-measured greedy median of 22 and p90 of 27, so the top rung is
still a good run rather than a freak one.

**Every badge is checked against the engine.** `AchievementReachabilityTest` either measures what
the shipped engine produces over forty fixed-seed greedy runs or poses a board and locks a block
into it. A badge nobody can earn is worse than no badge, because it looks exactly like a working
one. Two of them were only provable the second way: a 10-step cascade turns up four times in
three-quarters of a million drops, and a row holding three Stones is not a board a random run
builds.

**It cannot catch a badge whose counter has no source**, and D27 is the proof: the two streak
badges were `Reach.OffTheBoard`, the arm that says a clock or a calendar decides this and the
engine has no opinion. Removing the thing that moved the counter left them permanently at zero and
this test green. That arm is now only `MinutesPlayed`, and a new stat put on it should be looked at
twice.

**Leaderboards.** Game Center and Play Games, plus the platform's own dashboard as the in-app view.
Two boards: weekly high score on the platform's own recurring window, which is the one the game
points players at (D34), and all-time high score. Sodogku shipped a Game Center implementation and then had zero
production call sites for `submit` for a while; do not repeat that. The submit call site is part of
the same chunk as the integration, and a test asserts it fires on run end.

**Two boards, and every finished run goes to both.** SPEC 15 asked for a third over the Daily and
D24 cut it: a board over one seed with a capped attempt count ranks the luck of the spawns rather
than the player. That left a routing rule at the `GameViewModel` call site — an exhaustive `when`
over `GameMode` with an empty `DAILY` arm, so the next mode could not fall onto a board by
default. D27 removed the mode, so there is one kind of score and nothing left to route.

**A recurring board is never deduplicated locally.** The platform resets the weekly window on its
own clock and the app cannot see the reset, so the "do not resend a value the platform already has"
rule is skipped for it. Modelling the week on this side would mean agreeing with a recurrence start
typed into a store console, and a disagreement is a silently skipped submission.

**`feature.leaderboards` is read in `RealLeaderboards`, not at the entry point**, so switching it
off stops submissions and achievement reports as well as hiding the row. It shipped once with no
reader at all, which is the failure mode every SPEC 10 kill switch is exposed to: nothing in the
build can tell a wired one from an unwired one.

**Achievements post to the platform too**, so a badge earned here shows up on the player's Game
Center profile. The reporting watches the stored unlock set rather than the end of a run, which is
what makes it survive a player who was signed out when they earned one.

**Android uses Google Play Games Services v2** (D34), through `PlayGamesServices`. One Play
leaderboard has daily, weekly and all-time views of the same scores, so Android has one board id and
sends each score once. Opening the weekly board opens that board's weekly view. The project id and
the board id live in `apps/compose/src/androidMain/res/values/play_games_ids.xml`. While either is
blank the SDK is not initialised and Android has no leaderboards at all, which is the state debug
builds ship in. Sign-in is the platform's
own and automatic. A player with no Play Games profile is not prompted at launch
(`SUPPRESS_GAME_PROFILE_CREATION`), only when they tap a leaderboard entry. Achievements are not
posted to Play Games.

**The weekly board is the main one** (D34). It is the board every entry point opens, on both
platforms. All-time stays available inside the platform's own dashboard.

**There are two entry points**, both drawn only while `Leaderboards.isOfferable` is true: the row on
the achievements screen, and a quiet "Weekly leaderboard" option on the stacked-out sheet beside
Share, Stats and Settings. The sheet shows it only for a run that could post a score, so never for
the tutorial, a debug run or a reel. The first sheet that offers it also carries one line, "Scores
reset every week, so everyone starts even.", shown once per install (`AppData.leaderboardExplained`).
The sheet that carries the Pro card has neither, because it is already as tall as a short phone.
The stacked-out sheet scrolls when large text or landscape leaves it too little room. Nothing on the sheet says the score was
posted, because a signed-out player's was not.

## 16. Accessibility

Not an afterthought and not a settings-screen checkbox exercise.

- Numbers are always on block faces. Color never carries meaning alone.
- Deuteranopia, protanopia and tritanopia palettes, designed rather than filtered.
- High contrast palette.
- All five palettes (default plus four) are **original work**. Sodogku ships one palette and a
  glyph watermark, so there is nothing to port. Each is authored against a property test that
  pins derived ink contrast, a minimum ΔE between adjacent tiers, and a luminance span, because
  11 tiers across 5 palettes is 55 chances to ship two colours nobody can tell apart.
- Larger block numbers toggle.
- **Reduce motion** disables screen shake, cuts particle density, and shortens cascade animation.
  The engine is unaffected: the transcript still plays, it plays faster. Nothing about the game
  changes, only its rendering. It is **the phone's setting and not the game's** since the owner
  ruling of 2026-09-20: `isOsReduceMotionEnabled` is read in `AppThemeProvider` and published on
  `LocalReduceMotion`. There was an in-app toggle ORed with it; a player who has told their phone
  once should not have to tell the game again, and a second switch is a second thing that can
  disagree.
- Screen reader labels on every menu element, and a spoken description of the falling block, its
  column, and its landing cell.
- Minimum touch targets on every control. The three bottom buttons are the primary interaction
  surface and should be generous.

## 17. Telemetry

Minimum set to actually tune the thing.

- **Run lifecycle.** `run_start` (mode, level), `run_end` (score, level, blocks placed, duration,
  highest tier, cause of death, cascades by depth, bursts, seed).
- **Per-drop sampling.** Every 10th drop: level, tick interval, board fill percentage, highest
  tier, and the **clutter count**. That last one is the early warning that the spawn floor is
  mistuned, and it is the same metric the balance harness prints, so offline and live numbers are
  directly comparable. Both read `GameState.clutter` on `GameState.isSampleDrop`, both in
  `:libraries:cascade`; `ClutterParityTest` pins the harness end and `RunSampleTest` the client
  end.
- **Ads.** Offered, started, completed, dismissed, failed, per placement.
- **Monetization.** Upsell shown, upsell tapped, purchase started, completed, restore attempted.
- **Funnel.** Tutorial step reached, completed, skipped; first run completed; day 1 / 3 / 7
  return.

**The two numbers watched weekly:** median level reached, and the distribution of highest tier
**reached** (see 4.4 — a 2048 bursts, so "at run end" would report zero of them). Nobody reaching
1024 means too hard. Most runs reaching 2048 means too easy.

Every event goes in `docs/practices/app-events.md` in the same change that adds it.

**Built in C8.** Four things the section did not say, each forced once the thing was real.

**The highest-value instrument is not in the list above.** L41 found that `decisionMillis` — the
beat between a block appearing and the player's first sideways input — moves the harness's median
level by five and its 1024 rate by a factor of three when swept across a plausible range. That is
more than the drop clock, the spawn table and every speed-curve change put together, and it is a
guess. So C8 ships **two measurements**: time from spawn to first column step, and the gap between
consecutive column steps. They are `steer_ms` / `tap_gap_ms` on the per-drop sample and
`steer_ms_p50` / `steer_ms_p90` / `tap_gap_ms_p50` on `run.end`. They count **accepted engine
column steps**, because that is exactly what `DropClock` charges the modelled player for; counting
gestures would measure a different quantity from the one the number is compared against.

**A drop the player never steered is censored data, not a zero.** The modelled player always
reaches its target so the case does not exist offline; live it is common. `drops_unsteered` ships
beside `drops_steered` and no time is recorded, so the median can be quoted with its censoring
rate rather than silently biased by it.

**Every `run.end` carries its seed.** It was withheld on a Daily run, because that seed was the
board everybody would play that day and the event shipped the moment the attempt ended. D27
removed the mode, so there is no shared board a seed could leak ahead of.

**`debug_session` is stamped by the export tree, not by the call sites.** L63's latch reaches every
record through `GrafanaLogTree`, so no event can be missing it. `run.end` carries a second,
narrower flag — `recorded` — saying whether the three writes that claim a player did something
actually happened, because "no row was written" and "no row reached us" are otherwise identical
downstream.

## 18. Edge cases

Decided now, because every one of them will come up.

1. **Spawn into an occupied cell.** Impossible if the stacked-out check is correct. If it happens,
   treat as game over and log it as an error.
2. **Wildcard beside a Wildcard.** They do not merge. Both stay inert.
3. **Wildcard beside a Stone.** Stone is not eligible. Skip it in the priority order.
4. **Bomb with no neighbors.** Destroys only itself, no score. Slightly disappointing, and fine.
   Section 7's `50 x blocksDestroyed` only agrees with that if the bomb's own cell is excluded from
   the count, so it is.
5. **Burst clears a Stone.** Yes. Without this, Stone-heavy late game is unwinnable.
6. **Two 2048s in one cascade step.** Both rows burst, both bonuses award. Same row, it bursts
   once and counts once.
7. **Undo after a burst.** Full snapshot restore, so it is already correct.
8. **Undo on the run-ending drop.** Refused.
9. **Backgrounded mid-cascade.** Snapshot, complete on resume before accepting input.
10. **Continue taken.** Clear the top three rows, drop level by one, reset the drop timer to the
    start of its interval, preserve score.
11. **The first input of a run.** Nothing is queued, drawn or cached ahead of the falling block,
    so there is no first-drop special case. (Was "hold on the first drop", struck with D11.)
12. **A lock in a full column.** Lands in row 0, resolution runs, stacked out if row 0 is still
    occupied.
13. **Board completely emptied.** Bonus, distinct sound, keep going.
14. **Infinite cascade.** Total block count strictly decreases per merge so it must terminate.
    Hard cap at 100 steps anyway, and report it as an error if hit.

## 19. Resolved open questions

The original spec's section 21, answered.

1. **Spawn floor: level-driven, with the board-aware cap as the only board input.** Board-driven
   floors are more elegant and self-correcting, and much harder to make feel fair or to reason
   about when a player says the game cheated. The cap in 5.3 already gives most of the benefit.
   Revisit only if the harness shows clutter that the cap does not absorb.
2. **A burst clears its row only.** Row-plus-neighbours is more spectacular and makes late game
   forgiving enough to blunt the difficulty curve the whole design is built around. It also
   muddies a rule players have to hold in their head. The burst chains through gravity anyway,
   which is where the spectacle actually comes from.
3. **Terminal value on Wide.** Moot: Wide is cut. Revisit with the variant.
4. **Stones removable by adjacent merges.** No. If late game proves unwinnable, lower
   `special.rates.stone` remotely first. Changing the rule is the last resort, not the first.
5. **Hard drop bonus.** Resolved: it stands at `2 x rowsSkipped`. D11 removed it with hard drop and
   D13 declined to give it to the nudge; D21 brought back the input and the bonus together, on the
   argument the bonus was always making — it pays for commitment. See 7.

## 20. Non-goals for v1

No accounts, no cloud save, no social features beyond platform leaderboards, no replays, no
tournaments, no seasonal events, no friend challenges, no user-generated boards, no web build.

The Supabase identity library is deleted rather than left dormant. Dead auth code in a game with
no accounts is a liability at App Store review and a permanent source of confusion.

## 21. The one thing

If everything else here is cut, keep the **rising spawn floor** and the **cascade-step audio
pitch**.

The first is what makes 2048 reachable inside a single run instead of a thousand-merge grind. The
second is what makes a long chain feel good enough that people build for it on purpose. Everything
else is packaging around those two.
