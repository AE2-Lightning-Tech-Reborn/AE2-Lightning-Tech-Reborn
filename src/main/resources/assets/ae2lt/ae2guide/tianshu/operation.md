---
navigation:
  title: Port, Jobs, and Planning Algorithms
  icon: ae2lt:tianshu_supercomputer_port
  parent: tianshu/tianshu-index.md
  position: 30
item_ids:
  - ae2lt:tianshu_supercomputer_controller
  - ae2lt:tianshu_supercomputer_port
---

# Port, Jobs, and Planning Algorithms

## Tianshu Supercomputer Port

After formation, the <ItemLink id="ae2lt:tianshu_supercomputer_port" /> publishes the multiblock to the ME network as a crafting CPU named “Tianshu Supercomputer.” ME cables can connect on all six sides only while the structure is formed; they cannot connect while it is unformed. The formed multiblock consumes **1 channel**. Port idle power depends on the installed Main Core: Baseline uses **256 AE/t**, Quantum uses **8,192 AE/t**, Overload uses **262,144 AE/t**, and Multidimensional uses **8 AE/t**. If the ME network cannot supply that power, the port is not active and terminals cannot bind to the array.

The supercomputer does not accept new jobs while its port is offline, its ME network is unpowered, or the structure is unformed. Saved job state persists across chunk unloads and can continue after the structure and network return.

The supercomputer does not force-load any chunk in its footprint. If any structure chunk is unloaded, the Port disconnects and jobs pause. It rescans and resumes automatically after the complete structure is loaded again. A cross-chunk build therefore needs a chunk loader covering the whole structure.

## Tianshu Pattern Encoding Terminal

The [Tianshu Pattern Encoding Terminal](../terminals/pattern-encoding-terminal.md) extends the normal Pattern Encoding Terminal with enhanced processing-pattern encoding, pattern upload, closed-loop pattern authoring, and inventory-maintenance configuration. It is the entry point for authoring and managing Tianshu-specific patterns; see its dedicated page.

## Shared Capacity and Concurrent Jobs

Unlike a conventional crafting CPU, the Tianshu Supercomputer can retain and execute multiple crafting jobs at once.

* Each new job reserves its plan's byte requirement from the total crafting storage
* Additional jobs can use the same supercomputer while sufficient unreserved storage remains
* Completing or cancelling a job releases its reservation
* All active jobs share the core configuration's successful-dispatch budget; each job receives its own full per-tick copy budget, but only batch-compatible patterns and targets can use more than one copy per dispatch

If the crafting confirmation screen reports insufficient CPU storage, wait for active jobs to release capacity, add Tianshu Supercomputer Storage Units, or install a higher-tier Main Core.

## Experimental Dispatch & Auto-Loop

* **Global Adaptive Doubling (experimental)**: Toggled on the Controller toolbar. Enables dynamic batch sizing for **ordinary pattern providers** dispatched by this Tianshu (Overloaded Pattern Providers keep their own toggle; blocking or crafting-lock modes fall back to single copies).
* **Auto-Loop (experimental)**: Toggled on the crafting confirmation screen to plan growing loops directly from ordinary patterns without pre-encoding closed-loop patterns. Startup seeds can be managed **smartly** or capped manually (`1–32767×`) and are returned upon completion. Cancelling a job preserves the seed-return step by default (cancel again to force-stop); storing seeds in a Tianshu Seed Storage and ensuring reliable output return is recommended.

## Controller Screen

Use the <ItemLink id="ae2lt:tianshu_supercomputer_controller" /> to view:

* Formation state and the first detected problem when unformed
* Current Tianshu Main Core tier
* Counts of Parallel, Amplifier, and Storage Units, plus Closed-Loop Pattern and Seed Storage counts
* The amplification factor `R` and the resulting dispatch gain `Gd` and storage gain `Gs` (the screen uses these symbols)
* The raw dispatch value and the effective successful-dispatch budget `D`, with an indicator when the Main Core cap is reached
* Internal capacity, amplified external capacity, and total crafting storage
* Each job's per-tick copy budget `T`; note that the parallelism shown in AE2's crafting confirmation counts successful dispatches only, not the copy budget
* Controls for shell auto-build and planning algorithm selection

Replacing a core-chamber unit, or removing closed-loop storage from a cooling-compatible position, temporarily unforms the structure while the position is empty. If the port retains active jobs, the new profile takes effect after all existing jobs end; restoring the structure and network allows retained jobs to continue. A Tianshu Supercomputer Cooling Unit is valid in the same cooling-compatible position but provides no corresponding closed-loop capacity.

## Planning Algorithm Selection

Click **CPU Algorithm Selection** on the controller's left toolbar to choose a planning engine and set its priority. Controllers default to the **Thunderbolt Planner** at priority `0`; the Port reads the saved selection.

With compatible NeoECOAE installed, **ECO Planner** is available for ordinary crafting orders. The Thunderbolt big-order entry is enabled when the Thunderbolt planner is selected first. Algorithm selection affects planning before submission; the Tianshu shared storage pool and dispatch budgets continue to govern execution.

Only an active Tianshu CPU contributes its configured algorithm to the network. Other providers retain their selections and priorities, including when the Tianshu CPU becomes unavailable.

## Troubleshooting

While the structure is unformed, the controller screen shows the first detected problem directly; address that hint first.

**Structure and building**

* **The structure will not form:** Check each point of the [manual construction rules](construction.md#manual-construction-rules) — complete casing and glass, exactly one port, all 17 non-port cooling-compatible positions filled with Tianshu Supercomputer Cooling Units or closed-loop storage, the Tianshu Main Core centered in the core chamber, and all 26 peripheral cells filled with units supported by that Main Core
* **Auto-build does not start:** Clear the coordinates reported by the controller and ensure all materials are in the player inventory

**Network and jobs**

* **The CPU is absent from crafting confirmation:** Check the port's cable connection, ME power, and structure formation state
* **The Port stays offline after a cross-chunk load:** Ensure the chunk loader covers the entire Tianshu structure and allow time for the automatic rescan
* **The CPU rejects a new job:** The remaining crafting storage may already be reserved by other active jobs; wait for jobs to finish or add Storage Units

**Performance below expectations**

* **A high dispatch budget does not improve throughput:** The bottleneck is usually on the execution side — check Pattern Provider and processing-machine counts, machine speed, material supply, and network transfer capacity
* **A high copy budget still sends ordinary processing patterns one at a time:** General AE2 processing machines accept one copy per call; batch copies require compatible patterns, providers, and targets — see [Batch Copies](computing-units.md#batch-copies)

## Order Priority (experimental)
Use **Order Priority** on the left toolbar of the crafting confirmation screen to enter a signed integer for this order. Manual requests default to `10`. Crafting cards and other automated requests inherit the requesting machine’s priority, or `0` if unavailable. Stock maintenance runs at `-10`.
When ordinary and multidimensional Tianshu orders on the same ME network need the same pattern provider, higher values go first. This includes intermediate crafting steps. Ties keep the existing scheduling order. Lower-priority orders can still use other providers.
Orders yield when they lack materials or power, are paused, only await outputs, or have used up their dispatch budget for this tick. If a provider rejects a recipe, other orders can still try to send their inputs. Materials already sent stay in the machine. For example, if a manual order for B needs A, stock maintenance can resume making A as soon as the last required batch of A has been dispatched, even while B is still in progress.
