# Spike 16: Power upkeep

**Status:** GO (2026-12-15)
**Question (Spec 23, 6.2):** Can upkeep with priorities and restart thresholds be resolved lazily, without per-tick work, without flicker, and with the same result online and after a long logout?

## Approach

Between two power events every rate is constant, so a body is solved piecewise (`core/resource/PowerMath`). The next event is the earliest of:

1. a timed inactive reason ends,
2. a pool with a negative net rate reaches 0,
3. a pool with a positive net rate reaches `restart_above × max` of an unpowered implant.

At every event all pools are checkpointed at the old rates. Then the rules run until nothing changes: at an empty, losing pool draining toggles switch off, then implants lose power (lowest `priority` first, ties by instance ID); at a threshold implants start again (highest `priority` first).

Attachment does not depend on inactive reasons or toggles (an inactive implant keeps its slots), so one body evaluation per pass is enough.

## Evidence

- **Reference simulation:** `PowerMathTest.theLazySolutionMatchesANaiveTickByTickSimulation` applies every rule at every tick to random bodies (1–6 implants, two pools, max bonuses, regeneration, drains, upkeep, toggles, timed reasons) and compares pool values, unpowered sets and toggle states. It compares **every tick** of the event-driven run and the result of one pass over the whole span (the logout case). 400 bodies run in every build; one run with 6,000 bodies of up to 3,000 ticks had no mismatch.
- **Live server (`M8GameTests`):** power is lost in the tick the pool runs empty, not at the next 20-tick poll; a relog below the threshold does not restart an implant; Creative time is neither charged nor refunded; an empty pool starts the heart's grace timer and the threshold stops it.

## Findings

- **`unpowered` must be stored.** Pools run on `world_time` while the player is away, so the last span can only be integrated if it is known who was off. Without it, a relog would also restart implants below the threshold. Spec 8.4 changes from "recomputed" to "stored in the server-side body save".
- **Generators stay on.** An implant that gives a pool more than its upkeep takes is never shed: without it the pool would be worse off and nothing could restart.
- **A max bonus is spilled at once.** When a battery loses power, the stored value is clamped in that instant, even if another implant raises the max in the same tick. The random comparison found this case.
- **Long absences repeat.** A body that always runs empty and recharges alternates forever. Once pool values and unpowered implants repeat, whole cycles are skipped, so a year takes as many steps as two cycles. Two pools with unrelated periods may never repeat; `max_catch_up_steps` in `model/power.json` limits that case, and the rest of the span runs at the rates in effect then.
- **Attribute maxima are stored with the checkpoint.** At login, equipment modifiers are missing until the player's first tick. The stored value holds until then, so a relog does not clamp the pool.
- **A pool whose only max comes from the unpowered implant itself** has max 0 and can never restart it. The loader warns about such definitions.
