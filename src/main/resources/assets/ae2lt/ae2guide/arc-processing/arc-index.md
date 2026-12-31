---
navigation:
  parent: index.md
  title: World Arc Processing
  position: 25
  icon: ae2lt:arc_discharger
---

# World Arc Processing

<ItemGrid>
  <ItemIcon id="ae2lt:arc_discharger" />
  <ItemIcon id="ae2lt:arc_conductor" />
  <ItemIcon id="ae2lt:arc_positive_electrode" />
  <ItemIcon id="ae2lt:arc_negative_electrode" />
  <ItemIcon id="ae2lt:arc_prism" />
  <ItemIcon id="ae2lt:arc_sequencer" />
  <ItemIcon id="ae2lt:arc_analyzer" />
  <ItemIcon id="ae2lt:ionized_alloy_block" />
  <ItemIcon id="ae2lt:phase_crystal_block" />
  <ItemIcon id="ae2lt:phase_core_block" />
  <ItemIcon id="ae2lt:firmament_arc_core_block" />
  <ItemIcon id="ae2lt:celestial_singularity_core_block" />
</ItemGrid>

**World Arc Processing** operates directly in open 3D space without an enclosed multiblock casing or internal progress bar. High-voltage arcs propagate through world blocks and transform blank blocks strictly according to the discharge conditions they experience.

A defining feature of this system is **topological feedback**: once a blank transforms on an Arc Tick (default `0.5s` per tick), the resulting product immediately acts as a conductor, insulator, permanent ionizing catalyst, or phase prism on the next Arc Tick, altering subsequent circuit paths.

> **Recommended First Tool**: Craft an <ItemLink id="ae2lt:arc_analyzer" /> before building circuits. Holding it renders live holographic paths, arc length, total resistance, cold-air count, and exact missing formation conditions for inspected blanks.

## Chapters

<SubPages />

## Five-Tier Material Summary

| Tier | Product | Formation Condition | In-World Physical Behavior |
| :---: | --- | --- | --- |
| **T1** | <ItemLink id="ae2lt:ionized_alloy_block" /> | Arc length `L ≥ 4` (Warm Arc or longer); its blank counts as `0` cold air | **Conductor Bridge (`R = 1`)** — conducts 6-adjacent power and lowers path resistance |
| **T2** | <ItemLink id="ae2lt:phase_crystal_block" /> | **Surge Pulse (`1–4` ticks)** + High-Energy Long Arc (`L ≥ 12`) | **Absolute Insulator** — blocks arcs passing through its cell |
| **T3** | <ItemLink id="ae2lt:phase_core_block" /> | **2 orthogonal axes** simultaneous Long Arc (`L ≥ 12`) | **Permanent Ionizing Catalyst** — affects the core and ionizable neighbors on all six sides |
| **T4** | <ItemLink id="ae2lt:firmament_arc_core_block" /> | Single-axis Warm Arc (`4–8`) preheat `2` ticks → single-axis Long Arc (`L ≥ 12`) lock | **Phase Prism** — polarizes into a 90° prism (`X→/`, `Z→\`, `Y→X↗`) |
| **T5** | <ItemLink id="ae2lt:celestial_singularity_core_block" /> | Single-axis Warm Arc (`4–8`) preheat `2` ticks → **simultaneous X / Y / Z** Long Arc (`L ≥ 12`) lock | **Singularity Insulator** — apex phase-transformed material |
