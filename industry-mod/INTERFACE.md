# Realm Industry integration contract (0.1.1)

- Minecraft 1.21.1, NeoForge 21.1.262, Java 21.
- Required mod IDs: `create` 6.0.10, `minecolonies` 1.1.1420 plus their upstream required dependencies.
- No Java dependency on `realmcore`; no CCL runtime requirement.
- Item output: `realmindustry:stamped_blank`.
- Machine block/item/BE: `realmindustry:stamping_press`.
- MineColonies workshop block/item/BE/building: `realmindustry:operator_hut`.
- MineColonies job: `realmindustry:press_operator`.
- Recipe: one `minecraft:iron_ingot` produces one `realmindustry:stamped_blank` after 100 continuous qualified server ticks.
- Real Create rotation must be at least 16 RPM, not overstressed. Stress impact: 4 SU/RPM.
- Exactly one operation mode: an online authorized survival player explicitly attending the open station menu within 2.5 blocks and line of sight, OR a real assigned adult MineColonies worker active and physically at the station. Power, material and capacity checks apply to both modes.
- Player mode works without a colony or NPC. Outside colony territory the actual placer owns the station; inside territory use real MineColonies MANAGE_HUTS permission.
- Player attendance is transient and never restored from NBT. Starting fresh attendance is required after reconnect/restart. Switching modes or leaving clears partial progress but preserves raw materials and finished goods.
- Existing NPC job remains assigned but idle during player operation; returning to citizen mode resumes the same genuine job.
- Survival recipes exist for both stamping_press and operator_hut; obtaining an iron ingot unlocks them in the recipe book. Crafted hut -> rightclick -> Register -> select unemployed adult and nearby station -> Assign. No OP required for normal gameplay.
- Manual safe input/output only; no train, belt or hopper contract in this first slice.
- Explicit pause or redstone signal preserves a partial cycle while the operator remains valid. Losing the operator, input, power, or output space resets partial work without consuming iron.
- Pack may add a reversible downstream use for `realmindustry:stamped_blank` conditional on this mod being loaded. Do not add an alternative recipe that bypasses the active operator gate for this output.

This contract records implemented names. See `ACCEPTANCE.md` for actual validation status when available; these names alone are not proof of runtime acceptance.
